
package pe.edu.pc8;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;

import pe.edu.pc8.model.*;
import pe.edu.pc8.repository.*;
import pe.edu.pc8.service.*;
import pe.edu.pc8.web.ActualizacionForm;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.web.multipart.MultipartFile;

class ReporteServiceSeguridadTest {

    private ReporteRepository reportes;
    private HistorialRepository historial;
    private NotificacionRepository notificaciones;
    private UsuarioRepository usuarios;

    private ReporteService servicio;

    @BeforeEach
    void preparar() {

        reportes = mock(ReporteRepository.class);
        historial = mock(HistorialRepository.class);
        notificaciones = mock(NotificacionRepository.class);
        usuarios = mock(UsuarioRepository.class);

        FotoService fotos = mock(FotoService.class);
        ApplicationEventPublisher eventos =
                mock(ApplicationEventPublisher.class);

        CategoriaPersonalizadaService categorias =
                mock(CategoriaPersonalizadaService.class);

        ChorrillosService chorrillos =
                mock(ChorrillosService.class);

        servicio = new ReporteService(
                reportes,
                historial,
                notificaciones,
                usuarios,
                fotos,
                eventos,
                categorias,
                chorrillos,
                72
        );
    }

    private Usuario crearUsuario(Long id, Rol rol) {

        Usuario usuario = new Usuario();

        usuario.setId(id);
        usuario.setRol(rol);
        usuario.setActivo(true);
        usuario.setNombre("Usuario de prueba");

        return usuario;
    }

    private Reporte crearReporte(
            Estado estado,
            Usuario responsable) {

        Reporte reporte = new Reporte();

        reporte.setEstado(estado);
        reporte.setResponsable(responsable);
        reporte.setCodigo("PC8-TEST-001");
        reporte.setObservacion("Evidencia original");

        reporte.setArea(AreaMunicipal.values()[0]);

        reporte.setCiudadano(
                crearUsuario(30L, Rol.CIUDADANO)
        );

        return reporte;
    }

    private MultipartFile crearFotoValida() {

        MultipartFile foto = mock(MultipartFile.class);

        when(foto.isEmpty()).thenReturn(false);

        return foto;
    }

    private ActualizacionForm crearFormulario(
            Estado estado,
            String observacion) {

        ActualizacionForm form = new ActualizacionForm();

        form.setEstado(estado);
        form.setObservacion(observacion);

        return form;
    }

    // ==========================================
    // PRUEBA 1:
    // MANTENIMIENTO NO PUEDE RETOMAR
    // UNA INTERVENCION PENDIENTE
    // ==========================================

    @Test
    void mantenimientoNoPuedeModificarPendienteSupervision() {

        Usuario mantenimiento = crearUsuario(
                20L,
                Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        ActualizacionForm form = crearFormulario(
                Estado.PENDIENTE_SUPERVISION,
                "Intento modificar la evidencia original"
        );

        assertThrows(
                AccessDeniedException.class,
                () -> servicio.actualizar(
                        reporte,
                        form,
                        mantenimiento
                )
        );

        assertEquals(
                "Evidencia original",
                reporte.getObservacion()
        );

        verify(reportes, never()).save(any(Reporte.class));
        verify(historial, never()).save(any(HistorialReporte.class));
    }

    // ==========================================
    // PRUEBA 2:
    // FUNCIONARIO NO PUEDE MODIFICAR
    // UNA INTERVENCION PENDIENTE
    // ==========================================

    @Test
    void funcionarioNoPuedeModificarPendienteSupervision() {

        Usuario funcionario = crearUsuario(
                10L,
                Rol.FUNCIONARIO
        );

        Usuario mantenimiento = crearUsuario(
                20L,
                Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        ActualizacionForm form = crearFormulario(
                Estado.PENDIENTE_SUPERVISION,
                "Intento modificar la intervención"
        );

        assertThrows(
                AccessDeniedException.class,
                () -> servicio.actualizar(
                        reporte,
                        form,
                        funcionario
                )
        );

        verify(reportes, never()).save(any(Reporte.class));
        verify(historial, never()).save(any(HistorialReporte.class));
    }

    // ==========================================
    // PRUEBA 3:
    // ADMIN NO PUEDE MODIFICAR
    // UNA INTERVENCION SIN TRANSICION
    // ==========================================

    @Test
    void administradorNoPuedeModificarPendienteSinTransicion() {

        Usuario admin = crearUsuario(
                1L,
                Rol.ADMIN
        );

        Usuario mantenimiento = crearUsuario(
                20L,
                Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        ActualizacionForm form = crearFormulario(
                Estado.PENDIENTE_SUPERVISION,
                "Intento alterar evidencia"
        );

        assertThrows(
                AccessDeniedException.class,
                () -> servicio.actualizar(
                        reporte,
                        form,
                        admin
                )
        );

        verify(reportes, never()).save(any(Reporte.class));
        verify(historial, never()).save(any(HistorialReporte.class));
    }

    // ==========================================
    // PRUEBA 4:
    // MANTENIMIENTO NO PUEDE MODIFICAR
    // UN REPORTE YA ATENDIDO
    // ==========================================

    @Test
    void mantenimientoNoPuedeModificarReporteAtendido() {

        Usuario mantenimiento = crearUsuario(
                20L,
                Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.ATENDIDO,
                mantenimiento
        );

        ActualizacionForm form = crearFormulario(
                Estado.ATENDIDO,
                "Intento cambiar el resultado final"
        );

        assertThrows(
                AccessDeniedException.class,
                () -> servicio.actualizar(
                        reporte,
                        form,
                        mantenimiento
                )
        );

        assertEquals(
                "Evidencia original",
                reporte.getObservacion()
        );

        verify(reportes, never()).save(any(Reporte.class));
        verify(historial, never()).save(any(HistorialReporte.class));
    }

    @Test
    void mantenimientoEnviaSupervisionYPausaSla() throws Exception {

        Usuario mantenimiento = crearUsuario(
                20L, Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.EN_ATENCION,
                mantenimiento
        );

        LocalDateTime fechaLimite =
                LocalDateTime.now().plusHours(8);

        reporte.setFechaLimite(fechaLimite);

        ActualizacionForm form = crearFormulario(
                Estado.PENDIENTE_SUPERVISION,
                "Trabajo realizado y listo para supervisión"
        );

        form.setFotoAtencion(crearFotoValida());

        LocalDateTime antes = LocalDateTime.now();

        servicio.actualizar(reporte, form, mantenimiento);

        LocalDateTime despues = LocalDateTime.now();

        assertEquals(
                Estado.PENDIENTE_SUPERVISION,
                reporte.getEstado()
        );

        assertNotNull(reporte.getFechaPausaSla());

        assertFalse(
                reporte.getFechaPausaSla().isBefore(antes)
        );

        assertFalse(
                reporte.getFechaPausaSla().isAfter(despues)
        );

        assertEquals(
                fechaLimite,
                reporte.getFechaLimite()
        );

        verify(reportes).save(reporte);
        verify(historial).save(any(HistorialReporte.class));
    }

    @Test
    void supervisorDevuelveReporteYReanudaSla() throws Exception {

        Usuario mantenimiento = crearUsuario(
                20L, Rol.MANTENIMIENTO
        );

        Usuario supervisor = crearUsuario(
                40L, Rol.SUPERVISOR
        );

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        LocalDateTime inicioPausa =
                LocalDateTime.now().minusHours(2);

        LocalDateTime fechaLimite =
                LocalDateTime.now().plusHours(5);

        reporte.setFechaPausaSla(inicioPausa);
        reporte.setActualizadoEn(inicioPausa);
        reporte.setFechaLimite(fechaLimite);

        ActualizacionForm form = crearFormulario(
                Estado.EN_ATENCION,
                "Corregir acabado y completar revisión final"
        );

        servicio.actualizar(reporte, form, supervisor);

        assertEquals(
                Estado.EN_ATENCION,
                reporte.getEstado()
        );

        assertNull(reporte.getFechaPausaSla());

        assertTrue(
                reporte.getFechaLimite()
                        .isAfter(fechaLimite.plusHours(1))
        );

        assertTrue(
                reporte.getFechaLimite()
                        .isBefore(fechaLimite.plusHours(3))
        );

        verify(reportes).save(reporte);
    }
    @Test
    void supervisorApruebaIntervencionYLimpiaPausaSla() throws Exception {

        Usuario mantenimiento = crearUsuario(
                20L, Rol.MANTENIMIENTO
        );

        Usuario supervisor = crearUsuario(
                40L, Rol.SUPERVISOR
        );

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        LocalDateTime fechaLimite =
                LocalDateTime.now().plusHours(5);

        reporte.setFechaLimite(fechaLimite);

        reporte.setFechaPausaSla(
                LocalDateTime.now().minusHours(2)
        );

        ActualizacionForm form = crearFormulario(
                Estado.ATENDIDO,
                "Intervención revisada y aprobada"
        );

        servicio.actualizar(reporte, form, supervisor);

        assertEquals(
                Estado.ATENDIDO,
                reporte.getEstado()
        );

        assertNull(reporte.getFechaPausaSla());

        assertEquals(
                fechaLimite,
                reporte.getFechaLimite()
        );

        verify(reportes).save(reporte);
    }

    @Test
    void funcionarioApruebaIntervencionYLimpiaPausaSla() throws Exception {

        Usuario mantenimiento = crearUsuario(20L, Rol.MANTENIMIENTO);
        Usuario funcionario = crearUsuario(10L, Rol.FUNCIONARIO);

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        LocalDateTime fechaLimite =
                LocalDateTime.now().plusHours(5);

        LocalDateTime inicioPausa =
                LocalDateTime.now().minusHours(2);

        reporte.setFechaLimite(fechaLimite);
        reporte.setFechaPausaSla(inicioPausa);
        reporte.setActualizadoEn(inicioPausa);

        ActualizacionForm form = crearFormulario(
                Estado.ATENDIDO,
                "Intervención revisada y aprobada por el Funcionario"
        );

        // Simular los datos que carga el formulario.
        form.setResponsableId(mantenimiento.getId());
        form.setArea(reporte.getArea());

        when(usuarios.findById(mantenimiento.getId()))
                .thenReturn(java.util.Optional.of(mantenimiento));

        servicio.actualizar(reporte, form, funcionario);

        assertEquals(
                Estado.ATENDIDO,
                reporte.getEstado()
        );

        assertNull(reporte.getFechaPausaSla());

        assertEquals(
                fechaLimite,
                reporte.getFechaLimite()
        );

        assertEquals(
                mantenimiento.getId(),
                reporte.getResponsable().getId()
        );

        verify(reportes).save(reporte);
        verify(historial).save(any(HistorialReporte.class));
    }


    @Test
    void funcionarioNoPuedeCambiarResponsableAlAprobarIntervencion() {

        Usuario funcionario = crearUsuario(10L, Rol.FUNCIONARIO);

        Usuario mantenimiento = crearUsuario(20L, Rol.MANTENIMIENTO);

        Usuario otroMantenimiento = crearUsuario(21L, Rol.MANTENIMIENTO);

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        ActualizacionForm form = crearFormulario(
                Estado.ATENDIDO,
                "Intervención revisada y aprobada"
        );

        form.setResponsableId(otroMantenimiento.getId());
        form.setArea(reporte.getArea());

        assertThrows(
                AccessDeniedException.class,
                () -> servicio.actualizar(
                        reporte,
                        form,
                        funcionario
                )
        );

        assertEquals(
                Estado.PENDIENTE_SUPERVISION,
                reporte.getEstado()
        );

        assertEquals(
                mantenimiento.getId(),
                reporte.getResponsable().getId()
        );

        verify(reportes, never()).save(any(Reporte.class));
        verify(historial, never()).save(any(HistorialReporte.class));
    }

    @Test
    void mantenimientoNoPuedeAprobarSuPropiaIntervencion() {

        Usuario mantenimiento = crearUsuario(
                20L,
                Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        ActualizacionForm form = crearFormulario(
                Estado.ATENDIDO,
                "Intento aprobar mi propia intervención"
        );

        assertThrows(
                AccessDeniedException.class,
                () -> servicio.actualizar(
                        reporte,
                        form,
                        mantenimiento
                )
        );

        assertEquals(
                Estado.PENDIENTE_SUPERVISION,
                reporte.getEstado()
        );

        verify(reportes, never()).save(any(Reporte.class));
        verify(historial, never()).save(any(HistorialReporte.class));
    }


    @Test
    void reportePendienteSupervisionNoVenceAutomaticamente() {

        Usuario mantenimiento = crearUsuario(
                20L, Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.PENDIENTE_SUPERVISION,
                mantenimiento
        );

        reporte.setFechaLimite(
                LocalDateTime.now().minusHours(3)
        );

        reporte.setFechaPausaSla(
                LocalDateTime.now().minusHours(4)
        );

        when(reportes.findReportesConPlazoIncumplido(
                any(LocalDateTime.class),
                anyList()
        )).thenReturn(List.of(reporte));

        servicio.verificarReportesVencidos();

        assertEquals(
                Estado.PENDIENTE_SUPERVISION,
                reporte.getEstado()
        );

        verify(reportes, never()).save(any(Reporte.class));

        verify(historial, never())
                .save(any(HistorialReporte.class));

        verify(reportes).findReportesConPlazoIncumplido(
                any(LocalDateTime.class),
                eq(List.of(
                        Estado.ASIGNADO,
                        Estado.EN_ATENCION
                ))
        );
    }
    @Test
    void mantenimientoNoPuedeEnviarSupervisionConSlaVencido() {

        Usuario mantenimiento = crearUsuario(
                20L, Rol.MANTENIMIENTO
        );

        Reporte reporte = crearReporte(
                Estado.EN_ATENCION,
                mantenimiento
        );

        reporte.setFechaLimite(
                LocalDateTime.now().minusMinutes(5)
        );

        ActualizacionForm form = crearFormulario(
                Estado.PENDIENTE_SUPERVISION,
                "Trabajo realizado y listo para supervisión"
        );

        form.setFotoAtencion(crearFotoValida());

        assertThrows(
                IllegalStateException.class,
                () -> servicio.actualizar(
                        reporte,
                        form,
                        mantenimiento
                )
        );

        assertEquals(
                Estado.EN_ATENCION,
                reporte.getEstado()
        );

        assertNull(reporte.getFechaPausaSla());

        verify(reportes, never()).save(any(Reporte.class));
    }

}
