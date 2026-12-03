package pe.edu.pc8.controller;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.edu.pc8.repository.ReporteRepository;

/**
 * Mapa público de transparencia.
 * Publica SOLO zonas agregadas y nunca coordenadas individuales.
 */
@RestController
public class MapaPublicoTransparenciaController {

    /**
     * Ajuste visual:
     * antes era muy grande y por eso salían muy pocas zonas.
     * Estos pasos generan agrupaciones más naturales.
     *
     * Aproximadamente:
     *  - PASO_LAT 0.012  ~ 1.3 km
     *  - PASO_LON 0.016  ~ 1.7 km
     */
    private static final double PASO_LAT = 0.012;
    private static final double PASO_LON = 0.016;

    /**
     * Rango aproximado de Chorrillos y alrededores cercanos
     * para evitar puntos fuera de zona.
     */
    private static final double LAT_MIN = -12.28;
    private static final double LAT_MAX = -12.10;
    private static final double LON_MIN = -77.08;
    private static final double LON_MAX = -76.97;

    /**
     * Mínimo por zona para proteger privacidad.
     * Si luego quieres que aparezcan más zonas públicas,
     * puedes probar con 3.
     */
    private static final long MINIMO_POR_ZONA = 4L;

    private final ReporteRepository reportes;

    public MapaPublicoTransparenciaController(ReporteRepository reportes) {
        this.reportes = reportes;
    }

    public record Zona(double latitud, double longitud, long cantidad) { }

    private record Cuadricula(int fila, int columna) { }

    @GetMapping(
            value = "/transparencia/mapa-publico",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public List<Zona> consultarZonas() {

        Map<Cuadricula, Long> agrupadas = new HashMap<>();

        // Se consultan SOLO latitud y longitud, no entidades completas.
        for (Object[] coordenadas : reportes.findCoordenadasMapaPublico()) {
            if (!(coordenadas[0] instanceof Number) ||
                !(coordenadas[1] instanceof Number)) continue;

            double lat = ((Number) coordenadas[0]).doubleValue();
            double lon = ((Number) coordenadas[1]).doubleValue();
            if (!Double.isFinite(lat) || !Double.isFinite(lon)) continue;
            if (lat < LAT_MIN || lat > LAT_MAX || lon < LON_MIN || lon > LON_MAX) {
                continue;
            }

            int fila = (int) Math.floor((lat - LAT_MIN) / PASO_LAT);
            int columna = (int) Math.floor((lon - LON_MIN) / PASO_LON);
            agrupadas.merge(new Cuadricula(fila, columna), 1L, Long::sum);
        }

        // El centro es FIJO por celda: nunca es la media de ubicaciones reales.
        return agrupadas.entrySet().stream()
                .filter(e -> e.getValue() >= MINIMO_POR_ZONA)
                .map(e -> {
                    Cuadricula c = e.getKey();
                    double lat = LAT_MIN + (c.fila() + 0.5) * PASO_LAT;
                    double lon = LON_MIN + (c.columna() + 0.5) * PASO_LON;
                    return new Zona(redondear(lat), redondear(lon), e.getValue());
                })
                .sorted(Comparator.comparingLong(Zona::cantidad).reversed()
                        .thenComparingDouble(Zona::latitud)
                        .thenComparingDouble(Zona::longitud))
                .toList();
    }

    private static double redondear(double valor) {
        return Math.round(valor * 1000.0) / 1000.0;
    }
}