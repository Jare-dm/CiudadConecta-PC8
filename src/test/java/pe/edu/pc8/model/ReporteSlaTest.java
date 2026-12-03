package pe.edu.pc8.model;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class ReporteSlaTest {

    // ==========================================
    // PRUEBA 1: PAUSAR EL RELOJ
    // ==========================================

    @Test
    void pausarSlaDebeGuardarFechaDePausa() {

        Reporte reporte = new Reporte();

        LocalDateTime ahora = LocalDateTime.now();

        reporte.setEstado(Estado.EN_ATENCION);
        reporte.setFechaLimite(ahora.plusHours(42));

        reporte.pausarSla(ahora);

        assertEquals(
                ahora,
                reporte.getFechaPausaSla()
        );
    }

    // ==========================================
    // PRUEBA 2: REANUDAR Y RECUPERAR
    // EL TIEMPO QUE ESTUVO PAUSADO
    // ==========================================

    @Test
    void reanudarSlaDebeRecuperarTiempoRestante() {

        Reporte reporte = new Reporte();

        LocalDateTime inicio =
                LocalDateTime.of(2026, 11, 30, 8, 0);

        LocalDateTime fechaLimite =
                inicio.plusHours(72);

        LocalDateTime inicioPausa =
                inicio.plusHours(30);

        LocalDateTime reanudacion =
                inicioPausa.plusHours(5);

        reporte.setEstado(Estado.PENDIENTE_SUPERVISION);
        reporte.setFechaLimite(fechaLimite);
        reporte.setFechaPausaSla(inicioPausa);

        reporte.reanudarSla(reanudacion);

        // Las 5 horas de supervisión
        // se agregan a la fecha límite.

        assertEquals(
                fechaLimite.plusHours(5),
                reporte.getFechaLimite()
        );

        // Deben quedar exactamente 42 horas.

        assertEquals(
                42,
                java.time.Duration.between(
                        reanudacion,
                        reporte.getFechaLimite()
                ).toHours()
        );

        // El reloj debe quedar activo.

        assertNull(reporte.getFechaPausaSla());
    }

    // ==========================================
    // PRUEBA 3: PENDIENTE DE SUPERVISION
    // NO DEBE APARECER COMO VENCIDO
    // ==========================================

    @Test
    void pendienteSupervisionNoDebeAparecerVencido() {

        Reporte reporte = new Reporte();

        reporte.setEstado(
                Estado.PENDIENTE_SUPERVISION
        );

        reporte.setFechaLimite(
                LocalDateTime.now().minusHours(10)
        );

        assertFalse(reporte.isVencido());
    }

    // ==========================================
    // PRUEBA 4: PENDIENTE DE SUPERVISION
    // NO DEBE APARECER POR VENCER
    // ==========================================

    @Test
    void pendienteSupervisionNoDebeAparecerPorVencer() {

        Reporte reporte = new Reporte();

        reporte.setEstado(
                Estado.PENDIENTE_SUPERVISION
        );

        reporte.setFechaLimite(
                LocalDateTime.now().plusMinutes(30)
        );

        assertFalse(reporte.isPorVencer());
    }

    // ==========================================
    // PRUEBA 5: NO PAUSAR UN REPORTE
    // QUE NO ESTA EN ATENCION
    // ==========================================

    @Test
    void noDebePausarReporteEnOtroEstado() {

        Reporte reporte = new Reporte();

        LocalDateTime ahora = LocalDateTime.now();

        reporte.setEstado(Estado.ASIGNADO);
        reporte.setFechaLimite(ahora.plusHours(72));

        assertThrows(
                IllegalStateException.class,
                () -> reporte.pausarSla(ahora)
        );
    }

    // ==========================================
    // PRUEBA 6: NO REANUDAR UN REPORTE
    // QUE NO ESTA PENDIENTE DE SUPERVISION
    // ==========================================

    @Test
    void noDebeReanudarReporteEnOtroEstado() {

        Reporte reporte = new Reporte();

        LocalDateTime ahora = LocalDateTime.now();

        reporte.setEstado(Estado.EN_ATENCION);
        reporte.setFechaLimite(ahora.plusHours(42));
        reporte.setFechaPausaSla(ahora.minusHours(5));

        assertThrows(
                IllegalStateException.class,
                () -> reporte.reanudarSla(ahora)
        );
    }
}
