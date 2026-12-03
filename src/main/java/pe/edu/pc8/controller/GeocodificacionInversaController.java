package pe.edu.pc8.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import pe.edu.pc8.service.GeocodificacionInversaService;

@RestController
public class GeocodificacionInversaController {
    private final GeocodificacionInversaService servicio;

    public GeocodificacionInversaController(GeocodificacionInversaService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/api/geocodificacion/inversa")
    public ResponseEntity<GeocodificacionInversaService.Direccion> buscar(
            @RequestParam double lat, @RequestParam double lon,
            HttpServletRequest solicitud) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(servicio.obtener(lat, lon, solicitud.getRemoteAddr()));
    }
}
