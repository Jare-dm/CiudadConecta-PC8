package pe.edu.pc8.model;

import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import pe.edu.pc8.repository.*;
import pe.edu.pc8.service.*;
import pe.edu.pc8.web.ActualizacionForm;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(ReporteSlaPersistenciaTest.Config.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReporteSlaPersistenciaTest {

    // Contexto aislado: no carga application.properties ni inicia Spring Boot.
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = ReporteRepository.class)
    static class Config {

        @Bean(destroyMethod = "shutdown")
        EmbeddedDatabase dataSource() {
            return new EmbeddedDatabaseBuilder()
                    .generateUniqueName(true)
                    .setType(EmbeddedDatabaseType.H2)
                    .build();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(ds);
            factory.setPackagesToScan("pe.edu.pc8.model");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of(
                    "hibernate.hbm2ddl.auto", "create-drop",
                    "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                    "hibernate.physical_naming_strategy",
                    "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"
            ));
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory emf) {
            return new JpaTransactionManager(emf);
        }

        @Bean
        FotoService fotoService() {
            return mock(FotoService.class);
        }

        @Bean
        ReporteService reporteService(ReporteRepository reportes,
                HistorialRepository historial, NotificacionRepository notificaciones,
                UsuarioRepository usuarios, FotoService fotos) {
            return new ReporteService(reportes, historial, notificaciones, usuarios,
                    fotos, mock(ApplicationEventPublisher.class),
                    mock(CategoriaPersonalizadaService.class),
                    mock(ChorrillosService.class), 72);
        }
    }

    @Autowired ReporteRepository reportes;
    @Autowired UsuarioRepository usuarios;
    @Autowired HistorialRepository historial;
    @Autowired ReporteService servicio;
    @Autowired FotoService fotos;
    @Autowired PlatformTransactionManager transactionManager;

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    private Usuario usuario(String dni, Rol rol) {
        Usuario u = new Usuario();
        u.setNombre("Usuario de prueba " + rol.name());
        u.setDni(dni);
        u.setCorreo("test-" + dni + "@example.invalid");
        u.setClaveHash("solo-pruebas-sin-autenticacion");
        u.setRol(rol);
        u.setActivo(true);
        return usuarios.save(u);
    }

    private Reporte reporte(String codigo, Estado estado, Usuario ciudadano,
            Usuario mantenimiento, LocalDateTime limite) {
        Reporte r = new Reporte();
        r.setCodigo(codigo);
        r.setCategoria(Categoria.BACHE);
        r.setDescripcion("Incidencia ficticia para prueba de persistencia");
        r.setUbicacion("Ubicacion ficticia");
        r.setArea(AreaMunicipal.OBRAS);
        r.setCiudadano(ciudadano);
        r.setResponsable(mantenimiento);
        r.setEstado(estado);
        r.setFechaLimite(limite);
        return reportes.saveAndFlush(r);
    }

    @Test
    void pausaYReanudacionPersistenEnTransaccionesSeparadas() throws Exception {
        LocalDateTime limiteOriginal = LocalDateTime.now().plusHours(42).withNano(0);
        MockMultipartFile foto = new MockMultipartFile("fotoAtencion", "prueba.jpg",
                "image/jpeg", new byte[] {1, 2, 3});
        when(fotos.guardar(foto)).thenReturn("evidencia-prueba.jpg");

        // Transaccion 1: guardar la pausa mediante el servicio real.
        Long id = tx().execute(status -> {
            Usuario ciudadano = usuario("10000001", Rol.CIUDADANO);
            Usuario mantenimiento = usuario("10000002", Rol.MANTENIMIENTO);
            usuario("10000003", Rol.SUPERVISOR);
            Reporte r = reporte("PC8-SLA-01", Estado.EN_ATENCION,
                    ciudadano, mantenimiento, limiteOriginal);
            ActualizacionForm form = new ActualizacionForm();
            form.setEstado(Estado.PENDIENTE_SUPERVISION);
            form.setObservacion("Trabajo realizado y listo para revision");
            form.setFotoAtencion(foto);
            assertDoesNotThrow(() -> servicio.actualizar(r, form, mantenimiento));
            return r.getId();
        });
        assertNotNull(id);

        // Transaccion 2: nueva sesion JPA, leer datos ya confirmados y devolver.
        Duration restante = tx().execute(status -> {
            Reporte r = reportes.findById(id).orElseThrow();
            assertEquals(Estado.PENDIENTE_SUPERVISION, r.getEstado());
            assertNotNull(r.getFechaPausaSla());
            assertEquals(limiteOriginal, r.getFechaLimite());
            assertEquals("evidencia-prueba.jpg", r.getArchivoAtencion());
            assertFalse(r.isVencido());
            Duration tiempoRestante = Duration.between(r.getFechaPausaSla(), r.getFechaLimite());
            assertFalse(tiempoRestante.isNegative());
            Usuario supervisor = usuarios.findByCorreoIgnoreCase("test-10000003@example.invalid").orElseThrow();
            ActualizacionForm form = new ActualizacionForm();
            form.setEstado(Estado.EN_ATENCION);
            form.setObservacion("Corregir acabado de la intervencion");
            assertDoesNotThrow(() -> servicio.actualizar(r, form, supervisor));
            return tiempoRestante;
        });
        assertNotNull(restante);

        // Transaccion 3: comprobar la reanudacion persistida y el historial.
        tx().executeWithoutResult(status -> {
            Reporte r = reportes.findById(id).orElseThrow();
            assertEquals(Estado.EN_ATENCION, r.getEstado());
            assertNull(r.getFechaPausaSla());
            assertEquals("evidencia-prueba.jpg", r.getArchivoAtencion());
            Duration recuperado = Duration.between(r.getActualizadoEn(), r.getFechaLimite());
            // Tolerancia de 1 ms por precision temporal de la base de datos.
            assertTrue(recuperado.minus(restante).abs().compareTo(Duration.ofMillis(1)) <= 0,
                    "La devolucion debe conservar el tiempo restante");
            var estados = historial.findByReporteOrderByFechaDesc(r).stream()
                    .map(HistorialReporte::getEstado).toList();
            assertEquals(2, estados.size());
            assertTrue(estados.contains(Estado.PENDIENTE_SUPERVISION));
            assertTrue(estados.contains(Estado.EN_ATENCION));
        });
    }

    @Test
    void vencimientoAutomaticoRespetaLaPausaYDetectaPlazosAgotados() {
        LocalDateTime ahora = LocalDateTime.now().withNano(0);
        List<Long> ids = tx().execute(status -> {
            Usuario ciudadano = usuario("10000011", Rol.CIUDADANO);
            Usuario mantenimiento = usuario("10000012", Rol.MANTENIMIENTO);
            Reporte pausado = reporte("PC8-SLA-02", Estado.PENDIENTE_SUPERVISION,
                    ciudadano, mantenimiento, ahora.minusHours(1));
            pausado.setFechaPausaSla(ahora.minusHours(2));
            reportes.saveAndFlush(pausado);
            Reporte vencido = reporte("PC8-SLA-03", Estado.EN_ATENCION,
                    ciudadano, mantenimiento, ahora.minusHours(1));
            Reporte vigente = reporte("PC8-SLA-04", Estado.ASIGNADO,
                    ciudadano, mantenimiento, ahora.plusHours(10));
            return List.of(pausado.getId(), vencido.getId(), vigente.getId());
        });
        assertNotNull(ids);

        // Servicio real y consulta JPQL real, en una transaccion nueva.
        servicio.verificarReportesVencidos();

        tx().executeWithoutResult(status -> {
            Reporte pausado = reportes.findById(ids.get(0)).orElseThrow();
            Reporte vencido = reportes.findById(ids.get(1)).orElseThrow();
            Reporte vigente = reportes.findById(ids.get(2)).orElseThrow();
            assertEquals(Estado.PENDIENTE_SUPERVISION, pausado.getEstado());
            assertEquals(ahora.minusHours(2), pausado.getFechaPausaSla());
            assertEquals(Estado.NO_ATENDIDO, vencido.getEstado());
            assertEquals(Estado.ASIGNADO, vigente.getEstado());
            assertTrue(historial.findByReporteOrderByFechaDesc(pausado).isEmpty());
            assertEquals(1, historial.findByReporteOrderByFechaDesc(vencido).size());
            assertEquals(Estado.NO_ATENDIDO,
                    historial.findByReporteOrderByFechaDesc(vencido).get(0).getEstado());
            assertTrue(historial.findByReporteOrderByFechaDesc(vigente).isEmpty());
        });
    }
}
