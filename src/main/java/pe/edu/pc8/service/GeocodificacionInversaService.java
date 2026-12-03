package pe.edu.pc8.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Proxy limitado de geocodificación inversa. No usa la IP ni datos privados para consultar Nominatim. */
@Service
public class GeocodificacionInversaService {

    public record Direccion(String direccion, String fuente, boolean aproximada) { }
    private record CacheEntrada(Direccion direccion, Instant vence) { }

    private final ChorrillosService chorrillos;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final String contacto;
    private final String endpoint;
    private final Map<String, CacheEntrada> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> ultimaPeticionPorIp = new ConcurrentHashMap<>();
    private final Object limiteGlobal = new Object();
    private long ultimaPeticionGlobal = 0;

    public GeocodificacionInversaService(ChorrillosService chorrillos,
                                        ObjectMapper mapper,
                                        @Value("${GEO_CONTACT:}") String contacto,
                                        @Value("${GEOCODING_ENDPOINT:https://nominatim.openstreetmap.org}") String endpoint) {
        this.chorrillos = chorrillos;
        this.mapper = mapper;
        this.contacto = contacto == null ? "" : contacto.trim();
        this.endpoint = endpoint.replaceAll("/+$", "");
    }

    public Direccion obtener(double lat, double lon, String ip) {
        if (!Double.isFinite(lat) || !Double.isFinite(lon) ||
                lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Coordenadas no válidas");
        }
        try {
            if (!chorrillos.contiene(lat, lon)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Selecciona un punto dentro de Chorrillos");
            }
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No fue posible validar el límite de Chorrillos");
        }
        if (contacto.isBlank() || !contacto.contains("@") || contacto.contains(" ")) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Configura GEO_CONTACT con un correo de contacto técnico");
        }
        String clave = String.format(java.util.Locale.ROOT, "%.5f,%.5f", lat, lon);
        CacheEntrada anterior = cache.get(clave);
        if (anterior != null && anterior.vence().isAfter(Instant.now())) {
            return anterior.direccion();
        }
        long ahora = System.currentTimeMillis();
        // Límite por IP: no retener identificadores más de lo necesario.
        String origen = ip == null ? "desconocido" : ip;
        synchronized (ultimaPeticionPorIp) {
            ultimaPeticionPorIp.entrySet().removeIf(e -> e.getValue() < ahora - 60_000);
            long ultima = ultimaPeticionPorIp.getOrDefault(origen, 0L);
            if (ahora - ultima < 5000) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Espera unos segundos antes de consultar otra dirección");
            }
            ultimaPeticionPorIp.put(origen, ahora);
        }
        synchronized (limiteGlobal) {
            long instante = System.currentTimeMillis();
            if (instante - ultimaPeticionGlobal < 1200) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Servicio ocupado. Intenta nuevamente en unos segundos");
            }
            ultimaPeticionGlobal = instante;
        }
        try {
            // Endpoint configurable por variable de entorno para cambiar de proveedor.
            // Solo configuración del servidor: no se acepta una URL desde la petición.

String url = endpoint + "/reverse?format=jsonv2&addressdetails=1&zoom=17&layer=address" +
                    "&accept-language=es&lat=" + URLEncoder.encode(Double.toString(lat), StandardCharsets.UTF_8) +
                    "&lon=" + URLEncoder.encode(Double.toString(lon), StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(9))
                    .header("User-Agent", "CiudadConectaPC8/1.0 (contacto: " + contacto + ")")
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 429) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Proveedor de direcciones temporalmente saturado");
            }
            if (resp.statusCode() != 200) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "La dirección no está disponible. Escríbela manualmente");
            }
            JsonNode json = mapper.readTree(resp.body());
            String direccion = convertirDireccion(json);
            if (direccion.isBlank()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No se encontró una dirección cercana. Usa una referencia manual");
            }
            Direccion resultado = new Direccion(direccion, "© OpenStreetMap contributors / Nominatim", true);
            cache.put(clave, new CacheEntrada(resultado, Instant.now().plus(Duration.ofDays(1))));
            if (cache.size() > 800) {
                cache.entrySet().removeIf(e -> e.getValue().vence().isBefore(Instant.now()));
                if (cache.size() > 800) cache.clear();
            }
            return resultado;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Consulta interrumpida");
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo consultar la dirección. Escríbela manualmente");
        }
    }

    private static String texto(JsonNode obj, String campo) {
        if (!obj.path(campo).isTextual()) return "";
        return obj.path(campo).asText().trim();
    }

    private static String convertirDireccion(JsonNode json) {
        JsonNode a = json.path("address");
        String via = "";
        for (String k : new String[] {"road", "pedestrian", "residential", "footway", "path"}) {
            via = texto(a, k);
            if (!via.isBlank()) break;
        }
        String numero = texto(a, "house_number");
        String barrio = "";
        for (String k : new String[] {"suburb", "neighbourhood", "city_district"}) {
            barrio = texto(a, k);
            if (!barrio.isBlank()) break;
        }
        StringBuilder sb = new StringBuilder();
        if (!via.isBlank()) sb.append(via);
        if (!numero.isBlank()) sb.append(sb.length() == 0 ? "" : " ").append(numero);
        if (!barrio.isBlank()) sb.append(sb.length() == 0 ? "" : ", ").append(barrio);
        if (sb.length() == 0) {
            sb.append(texto(json, "display_name"));
        } else {
            sb.append(", Chorrillos, Lima");
        }
        String s = sb.toString().replaceAll("[\\p{Cntrl}]", " ").trim();
        return s.length() > 250 ? s.substring(0, 250) : s;
    }
}
