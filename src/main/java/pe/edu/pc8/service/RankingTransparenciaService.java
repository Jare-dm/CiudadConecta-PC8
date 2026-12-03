
package pe.edu.pc8.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.pc8.model.Estado;
import pe.edu.pc8.model.HistorialReporte;
import pe.edu.pc8.model.Reporte;
import pe.edu.pc8.model.Rol;
import pe.edu.pc8.model.Usuario;
import pe.edu.pc8.repository.HistorialRepository;
import pe.edu.pc8.repository.ReporteRepository;
import pe.edu.pc8.repository.UsuarioRepository;

@Service
public class RankingTransparenciaService {

    private static final List<Rol> ROLES_OPERATIVOS =
            List.of(Rol.FUNCIONARIO, Rol.MANTENIMIENTO);

    private final UsuarioRepository usuarios;
    private final ReporteRepository reportes;
    private final HistorialRepository historial;

    public RankingTransparenciaService(
            UsuarioRepository usuarios,
            ReporteRepository reportes,
            HistorialRepository historial) {

        this.usuarios = usuarios;
        this.reportes = reportes;
        this.historial = historial;
    }

    // ==================================================
    // DTO PUBLICO
    // ==================================================

    public record PuestoPublico(
            int puesto,
            String nombre,
            long atenciones,
            int porcentaje) {
    }

    // ==================================================
    // DTO PERSONAL INTERNO
    // ==================================================

    public record Personal(
            Long id,
            String nombre,
            String rol,
            long atenciones30Dias,
            long noAtendidos30Dias,
            long pendientesAsignados,
            long vencidosAsignados,
            int porcentajeAtenciones,
            int porcentajeNoAtenciones) {
    }

    // ==================================================
    // ALERTAS GENERALES
    // ==================================================

    public record Alertas(
            long pendientes,
            long sinAsignar,
            long vencidos,
            long porVencer,
            long atendidosUltimos30Dias,
            String promedioHorasHastaAtencion) {
    }

    // ==================================================
    // CAPACIDAD OPERATIVA
    // ==================================================

    public record Capacidad(
            long funcionariosActivos,
            long capacidadDiariaTotal,
            long asignacionesHoy,
            long excesoAsignaciones,
            long reportesSinAsignar,
            long reportesVencidos,
            long demandaInsatisfecha,
            int porcentajeOcupacion) {
    }

    // ==================================================
    // CASOS PENDIENTES
    // ==================================================

    public record CasoPendiente(
            Long id,
            String codigo,
            String categoria,
            String estado,
            String responsable,
            long diasAbierto) {
    }

    // ==================================================
    // VISTA INTERNA
    // ==================================================

    public record VistaInterna(
            List<Personal> ranking,
            Alertas alertas,
            List<CasoPendiente> antiguos,
            Capacidad capacidad) {
    }

    private record Conteo(
            Usuario usuario,
            long atenciones,
            long noAtendidos,
            long atencionesPublicas,
            long pendientes,
            long vencidos) {
    }

    private record Atencion(
            Long reporteId,
            Long responsableUsuarioId,
            Long actorUsuarioId,
            String autor,
            LocalDateTime fecha) {
    }

    private record Datos(
            List<Conteo> filas,
            List<Reporte> reportes,
            LocalDateTime ahora,
            long maximoAtenciones,
            long maximoNoAtendidos,
            long maximoAtencionesPublicas,
            long atendidos30Dias,
            String promedioHoras) {
    }

    // ==================================================
    // PERSONAL OPERATIVO
    // ==================================================

    private boolean esPersonalOperativo(Usuario u) {

        return u.getRol() != null
                && ROLES_OPERATIVOS.contains(u.getRol());
    }

    // ==================================================
    // CALCULO GENERAL
    // ==================================================

    private Datos calcular() {

        return calcular(
                reportes.findAll(),
                historial.findByEstado(Estado.ATENDIDO),
                historial.findByEstado(Estado.NO_ATENDIDO));
    }

    private Datos calcular(
            List<Reporte> todos,
            List<HistorialReporte> eventosAtendidos,
            List<HistorialReporte> eventosNoAtendidos) {

        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime desde = ahora.minusDays(30);

        List<Usuario> personal = usuarios.findAll()
                .stream()
                .filter(u -> u.getId() != null)
                .filter(this::esPersonalOperativo)
                .toList();

        Map<Long, Usuario> personalPorId = new HashMap<>();
        Map<String, Usuario> personalPorCorreo = new HashMap<>();

        for (Usuario persona : personal) {

            personalPorId.put(persona.getId(), persona);

            if (persona.getCorreo() != null) {
                personalPorCorreo.put(
                        persona.getCorreo().trim()
                                .toLowerCase(Locale.ROOT),
                        persona);
            }
        }

        Map<Long, Reporte> porId = new HashMap<>();

        Map<Long, Long> pendientesPorPersona = new HashMap<>();
        Map<Long, Long> vencidosPorPersona = new HashMap<>();

        for (Reporte r : todos) {

            if (r.getId() != null) {
                porId.put(r.getId(), r);
            }

            if (r.enProceso()
                    && r.getResponsable() != null
                    && r.getResponsable().getId() != null) {

                Long id = r.getResponsable().getId();

                pendientesPorPersona.merge(
                        id, 1L, Long::sum);

                if (r.isVencido()) {
                    vencidosPorPersona.merge(
                            id, 1L, Long::sum);
                }
            }
        }

        // ==================================================
        // PRIMERA ATENCION POR REPORTE
        // ==================================================

        Map<Long, Atencion> primeraPorReporte = new HashMap<>();

        for (HistorialReporte h : eventosAtendidos) {

            if (h.getFecha() == null
                    || h.getReporte() == null
                    || h.getReporte().getId() == null) {
                continue;
            }

            Long reporteId = h.getReporte().getId();

            Atencion nuevo = new Atencion(
                    reporteId,
                    h.getResponsableUsuarioId(),
                    h.getActorUsuarioId(),
                    h.getAutor(),
                    h.getFecha());

            primeraPorReporte.merge(
                    reporteId,
                    nuevo,
                    (anterior, siguiente) ->
                            siguiente.fecha().isBefore(anterior.fecha())
                                    ? siguiente : anterior);
        }

        Map<Long, Set<Long>> atendidosPorTrabajador = new HashMap<>();
        Map<Long, Set<Long>> noAtendidosPorTrabajador = new HashMap<>();
        Map<Long, Set<Long>> atencionesPublicasPorTrabajador = new HashMap<>();

        double sumaHoras = 0;
        long atencionesConTiempo = 0;
        long atendidas30Dias = 0;

        for (Atencion a : primeraPorReporte.values()) {

            if (a.fecha().isBefore(desde)
                    || a.fecha().isAfter(ahora)) {
                continue;
            }

            atendidas30Dias++;

            Reporte r = porId.get(a.reporteId());

            if (r != null
                    && r.getCreadoEn() != null
                    && !a.fecha().isBefore(r.getCreadoEn())) {

                sumaHoras += Duration.between(
                        r.getCreadoEn(),
                        a.fecha()).toSeconds() / 3600.0;

                atencionesConTiempo++;
            }

            Long responsableId = resolverPersonalId(
                    a.responsableUsuarioId(),
                    a.actorUsuarioId(),
                    a.autor(),
                    personalPorId,
                    personalPorCorreo);

            if (responsableId != null) {

                atendidosPorTrabajador
                        .computeIfAbsent(
                                responsableId,
                                k -> new HashSet<>())
                        .add(a.reporteId());
            }
        }

        // ==================================================
        // RANKING PUBLICO
        // SOLO ATENDIDOS Y CERRADOS
        // ==================================================

        Map<Long, Atencion> ultimaAtencionPublicaPorReporte =
                new HashMap<>();

        for (HistorialReporte h : eventosAtendidos) {

            if (h.getFecha() == null
                    || h.getFecha().isBefore(desde)
                    || h.getFecha().isAfter(ahora)
                    || h.getReporte() == null
                    || h.getReporte().getId() == null) {
                continue;
            }

            Reporte actual = porId.get(h.getReporte().getId());

            if (actual == null
                    || (actual.getEstado() != Estado.ATENDIDO
                    && actual.getEstado() != Estado.CERRADO)) {
                continue;
            }

            Long reporteId = h.getReporte().getId();

            Atencion nuevo = new Atencion(
                    reporteId,
                    h.getResponsableUsuarioId(),
                    h.getActorUsuarioId(),
                    h.getAutor(),
                    h.getFecha());

            ultimaAtencionPublicaPorReporte.merge(
                    reporteId,
                    nuevo,
                    (anterior, siguiente) ->
                            siguiente.fecha().isAfter(anterior.fecha())
                                    ? siguiente : anterior);
        }

        for (Atencion a : ultimaAtencionPublicaPorReporte.values()) {

            Long responsableId = resolverPersonalId(
                    a.responsableUsuarioId(),
                    a.actorUsuarioId(),
                    a.autor(),
                    personalPorId,
                    personalPorCorreo);

            if (responsableId != null) {

                atencionesPublicasPorTrabajador
                        .computeIfAbsent(
                                responsableId,
                                k -> new HashSet<>())
                        .add(a.reporteId());
            }
        }

        // ==================================================
        // RANKING DE NO ATENDIDOS
        // ATRIBUCION AL RESPONSABLE HISTORICO
        // ==================================================

        for (HistorialReporte h : eventosNoAtendidos) {

            if (h.getFecha() == null
                    || h.getFecha().isBefore(desde)
                    || h.getFecha().isAfter(ahora)
                    || h.getReporte() == null
                    || h.getReporte().getId() == null) {
                continue;
            }

            Long responsableId = h.getResponsableUsuarioId();

            // Compatibilidad con registros antiguos.
            if (responsableId == null) {

                Reporte actual = porId.get(
                        h.getReporte().getId());

                if (actual != null
                        && actual.getEstado() == Estado.NO_ATENDIDO
                        && actual.getResponsable() != null) {

                    responsableId =
                            actual.getResponsable().getId();
                }
            }

            // No se atribuye automáticamente al actor:
            // el actor puede ser el ciudadano que confirmó el problema.
            if (responsableId != null
                    && personalPorId.containsKey(responsableId)) {

                noAtendidosPorTrabajador
                        .computeIfAbsent(
                                responsableId,
                                k -> new HashSet<>())
                        .add(h.getReporte().getId());
            }
        }

        // ==================================================
        // COMPATIBILIDAD CON REPORTES ANTIGUOS
        // ==================================================

        for (Reporte r : todos) {

            if (r.getEstado() == Estado.NO_ATENDIDO
                    && r.getId() != null
                    && r.getActualizadoEn() != null
                    && !r.getActualizadoEn().isBefore(desde)
                    && r.getActualizadoEn().isBefore(ahora)
                    && r.getResponsable() != null
                    && r.getResponsable().getId() != null
                    && personalPorId.containsKey(
                            r.getResponsable().getId())) {

                noAtendidosPorTrabajador
                        .computeIfAbsent(
                                r.getResponsable().getId(),
                                k -> new HashSet<>())
                        .add(r.getId());
            }
        }

        // ==================================================
        // CONSTRUIR CONTEOS
        // ==================================================

        List<Conteo> filas = new ArrayList<>();

        for (Usuario u : personal) {

            filas.add(new Conteo(
                    u,
                    atendidosPorTrabajador
                            .getOrDefault(u.getId(), Set.of()).size(),

                    noAtendidosPorTrabajador
                            .getOrDefault(u.getId(), Set.of()).size(),

                    atencionesPublicasPorTrabajador
                            .getOrDefault(u.getId(), Set.of()).size(),

                    pendientesPorPersona
                            .getOrDefault(u.getId(), 0L),

                    vencidosPorPersona
                            .getOrDefault(u.getId(), 0L)));
        }

        filas.sort(
                Comparator.comparingLong(Conteo::atenciones)
                        .reversed()
                        .thenComparing(
                                c -> nombreOrden(c.usuario()),
                                String.CASE_INSENSITIVE_ORDER));

        long maxAtenciones = filas.stream()
                .mapToLong(Conteo::atenciones)
                .max().orElse(0L);

        long maxNoAtendidos = filas.stream()
                .mapToLong(Conteo::noAtendidos)
                .max().orElse(0L);

        long maxAtencionesPublicas = filas.stream()
                .mapToLong(Conteo::atencionesPublicas)
                .max().orElse(0L);

        String promedioHoras = atencionesConTiempo == 0
                ? "Sin datos"
                : String.format(
                        Locale.forLanguageTag("es-PE"),
                        "%.1f horas",
                        sumaHoras / atencionesConTiempo);

        return new Datos(
                filas,
                todos,
                ahora,
                maxAtenciones,
                maxNoAtendidos,
                maxAtencionesPublicas,
                atendidas30Dias,
                promedioHoras);
    }

    // ==================================================
    // RESOLVER RESPONSABLE
    // ==================================================

    private Long resolverPersonalId(
            Long responsableId,
            Long actorId,
            String autor,
            Map<Long, Usuario> personalPorId,
            Map<String, Usuario> personalPorCorreo) {

        if (responsableId != null
                && personalPorId.containsKey(responsableId)) {
            return responsableId;
        }

        if (actorId != null
                && personalPorId.containsKey(actorId)) {
            return actorId;
        }

        if (autor != null) {

            Usuario usuario = personalPorCorreo.get(
                    autor.trim().toLowerCase(Locale.ROOT));

            if (usuario != null) {
                return usuario.getId();
            }
        }

        return null;
    }

    // ==================================================
    // NOMBRE Y PRIMER APELLIDO
    // ==================================================

    private String nombreOrden(Usuario usuario) {

        return usuario.getNombre() == null
                ? ""
                : usuario.getNombre();
    }

    private String nombreVisible(String nombreCompleto) {

        if (nombreCompleto == null
                || nombreCompleto.isBlank()) {
            return "Personal municipal";
        }

        String[] partes = nombreCompleto.strip()
                .replaceAll("\\s+", " ")
                .split(" ");

        if (partes.length == 1) {
            return partes[0];
        }

        return partes[0] + " " + partes[1];
    }

    private int porcentaje(long valor, long maximo) {

        return maximo <= 0
                ? 0
                : (int) Math.round(
                        100.0 * valor / maximo);
    }

    // ==================================================
    // RANKING PUBLICO
    // ==================================================

    @Transactional(readOnly = true)
    public List<PuestoPublico> rankingPublico() {

        return construirPuestos(calcular());
    }

    @Transactional(readOnly = true)
    public List<PuestoPublico> rankingPublico(
            boolean ignoradoMostrarNombresCompletos) {

        return construirPuestos(calcular());
    }

    public record VistaDashboard(
            List<PuestoPublico> puestos,
            VistaInterna interna) {
    }

    @Transactional(readOnly = true)
    public VistaDashboard vistaDashboard(
            boolean vistaSupervision,
            List<Reporte> reportesCargados,
            List<HistorialReporte> atencionesCargadas,
            List<HistorialReporte> noAtendidosCargados) {

        Datos d = calcular(
                reportesCargados,
                atencionesCargadas,
                noAtendidosCargados);

        return new VistaDashboard(
                construirPuestos(d),
                vistaSupervision
                        ? construirInterna(d)
                        : null);
    }

    private List<PuestoPublico> construirPuestos(Datos d) {

        List<PuestoPublico> posiciones = new ArrayList<>();

        List<Conteo> ordenPublico = d.filas().stream()
                .sorted(
                        Comparator.comparingLong(
                                Conteo::atencionesPublicas)
                                .reversed()
                                .thenComparing(
                                        c -> nombreOrden(c.usuario()),
                                        String.CASE_INSENSITIVE_ORDER))
                .toList();

        int puesto = 1;

        for (Conteo c : ordenPublico) {

            posiciones.add(new PuestoPublico(
                    puesto++,
                    nombreVisible(c.usuario().getNombre()),
                    c.atencionesPublicas(),
                    porcentaje(
                            c.atencionesPublicas(),
                            d.maximoAtencionesPublicas())));
        }

        return posiciones;
    }

    // ==================================================
    // CONSTRUIR VISTA INTERNA
    // ==================================================

    private VistaInterna construirInterna(Datos d) {

        List<Conteo> ordenados = d.filas().stream()
                .sorted(
                        Comparator.comparingLong(
                                Conteo::noAtendidos)
                                .reversed()
                                .thenComparing(
                                        Comparator.comparingLong(
                                                Conteo::atenciones)
                                                .reversed())
                                .thenComparing(
                                        c -> nombreOrden(c.usuario()),
                                        String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<Personal> ranking = ordenados.stream()
                .map(c -> new Personal(
                        c.usuario().getId(),
                        nombreVisible(c.usuario().getNombre()),
                        c.usuario().getRol().name(),
                        c.atenciones(),
                        c.noAtendidos(),
                        c.pendientes(),
                        c.vencidos(),
                        porcentaje(
                                c.atenciones(),
                                d.maximoAtenciones()),
                        porcentaje(
                                c.noAtendidos(),
                                d.maximoNoAtendidos())))
                .toList();

        long pendientes = d.reportes().stream()
                .filter(Reporte::enProceso)
                .count();

        long sinAsignar = d.reportes().stream()
                .filter(Reporte::isPendienteDeAsignacion)
                .count();

        long vencidos = d.reportes().stream()
                .filter(Reporte::isVencido)
                .count();

        long porVencer = d.reportes().stream()
                .filter(Reporte::isPorVencer)
                .count();

        Alertas alertas = new Alertas(
                pendientes,
                sinAsignar,
                vencidos,
                porVencer,
                d.atendidos30Dias(),
                d.promedioHoras());

        List<CasoPendiente> antiguos = d.reportes().stream()
                .filter(Reporte::enProceso)
                .filter(r -> r.getCreadoEn() != null
                        && r.getId() != null)
                .sorted(Comparator.comparing(
                        Reporte::getCreadoEn))
                .limit(8)
                .map(r -> new CasoPendiente(
                        r.getId(),
                        r.getCodigo(),
                        r.getCategoriaEtiqueta(),
                        r.getEstado() == null
                                ? "Sin estado"
                                : r.getEstado().getEtiqueta(),
                        r.getResponsable() == null
                                ? "Sin asignar"
                                : nombreVisible(
                                        r.getResponsable().getNombre()),
                        Math.max(
                                0L,
                                Duration.between(
                                        r.getCreadoEn(),
                                        d.ahora()).toDays())))
                .toList();

        Capacidad capacidad = calcularCapacidad(d);

        return new VistaInterna(
                ranking,
                alertas,
                antiguos,
                capacidad);
    }

    // ==================================================
    // CALCULAR CAPACIDAD OPERATIVA
    // ==================================================

    private Capacidad calcularCapacidad(Datos d) {

        LocalDate hoy = LocalDate.now();

        LocalDateTime inicioDia = hoy.atStartOfDay();
        LocalDateTime finDia = hoy.plusDays(1).atStartOfDay();

        List<Usuario> personalActivo = usuarios.findAll()
                .stream()
                .filter(this::esPersonalOperativo)
                .filter(Usuario::isActivo)
                .toList();

        long capacidadTotal = personalActivo.stream()
                .mapToLong(Usuario::getCapacidadDiaria)
                .sum();

        long asignacionesHoy = historial
                .findByEstado(Estado.ASIGNADO)
                .stream()
                .filter(h -> h.getFecha() != null)
                .filter(h -> !h.getFecha().isBefore(inicioDia))
                .filter(h -> h.getFecha().isBefore(finDia))
                .filter(h -> h.getReporte() != null)
                .filter(h -> h.getReporte().getId() != null)
                .filter(h -> h.getResponsableUsuarioId() != null)
                .filter(h -> personalActivo.stream().anyMatch(
                        u -> u.getId().equals(
                                h.getResponsableUsuarioId())))
                .map(h -> h.getResponsableUsuarioId()
                        + ":" + h.getReporte().getId())
                .distinct()
                .count();

        long exceso = Math.max(
                0L,
                asignacionesHoy - capacidadTotal);

        long sinAsignar = d.reportes().stream()
                .filter(Reporte::isPendienteDeAsignacion)
                .count();

        long vencidos = d.reportes().stream()
                .filter(Reporte::isVencido)
                .count();

        // La demanda insatisfecha considera reportes
        // sin responsable y exceso de asignaciones.
        long demandaInsatisfecha = sinAsignar + exceso;

        int ocupacion = capacidadTotal == 0
                ? 0
                : (int) Math.min(
                        100,
                        Math.round(
                                100.0 * asignacionesHoy
                                        / capacidadTotal));

        return new Capacidad(
                personalActivo.size(),
                capacidadTotal,
                asignacionesHoy,
                exceso,
                sinAsignar,
                vencidos,
                demandaInsatisfecha,
                ocupacion);
    }
}
