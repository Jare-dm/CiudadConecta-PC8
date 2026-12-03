package pe.edu.pc8.controller;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import pe.edu.pc8.model.Estado;
import pe.edu.pc8.model.HistorialReporte;
import pe.edu.pc8.model.Reporte;
import pe.edu.pc8.model.Rol;
import pe.edu.pc8.model.Usuario;
import pe.edu.pc8.repository.HistorialRepository;
import pe.edu.pc8.repository.ReporteRepository;
import pe.edu.pc8.repository.UsuarioRepository;

@Controller
@RequestMapping("/admin/dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPERVISOR','FUNCIONARIO')")
public class AdminDashboardController {

    private static final List<Rol> ROLES_OPERATIVOS =
            List.of(Rol.FUNCIONARIO, Rol.MANTENIMIENTO);

    private static final List<Estado> ESTADOS_CON_CARGA =
            List.of(Estado.ASIGNADO, Estado.EN_ATENCION);

    private final UsuarioRepository usuarios;
    private final ReporteRepository reportes;
    private final HistorialRepository historiales;

    public AdminDashboardController(
            UsuarioRepository usuarios,
            ReporteRepository reportes,
            HistorialRepository historiales) {

        this.usuarios = usuarios;
        this.reportes = reportes;
        this.historiales = historiales;
    }

    public record Kpis(
            long total,
            long enProceso,
            long resueltos,
            long rechazados,
            long noAtendidos,
            long sinAsignar,
            long vencidos,
            long porVencer,
            long nuevosEnSemana,
            long resueltosConRetraso,
            double tasaResolucion,
            Double horasPrimeraAtencion) {
    }

    public record Personal(
            Long id,
            String nombre,
            String rol,
            long noAtendidosPeriodo,
            long atendidosPeriodo,
            long asignadosActualmente,
            int porcentajeNoAtendidos,
            int porcentajeAtendidos,
            int capacidadDiaria,
            long excesoSobreCapacidad,
            int porcentajeOcupacion,
            boolean activo) {
    }
    public record CategoriaTop(
            String nombre,
            long cantidad,
            int porcentaje) {
    }

    public record Pendiente(
            Long id,
            String codigo,
            String categoria,
            String estado,
            String responsable,
            long diasEspera) {
    }

    public record Operacion(
            long enBandeja,
            long noAtendidosPorReasignar,
            long noAtendidosPorCiudadano,
            long vencidosPorPlazo,
            long demandaInsatisfecha,
            long capacidadDiariaEquipo,
            long cargaAsignadaPendiente,
            long desbordeEquipo) {
    }

    public record CargaPersonal(
            Long id,
            String nombre,
            String rol,
            boolean activo,
            int capacidadDiaria,
            long asignadosActivos,
            long excesoSobreCapacidad) {
    }

    public record GestionAuditoria(
            Long reporteId,
            String codigo,
            String categoria,
            String resultado,
            LocalDateTime fechaResultado,
            LocalDateTime fechaInicio,
            String tiempoGestion,
            String referenciaTiempo,
            String detalle) {
    }

    // =====================================================
    // DASHBOARD PRINCIPAL
    // =====================================================

    @GetMapping
    public String dashboard(
            @RequestParam(defaultValue = "30") String periodo,
            Authentication autenticacion,
            Model m) {

        Usuario gestor = comprobarAcceso(autenticacion);

        String periodoValido =
                Set.of("30", "90", "365", "todo").contains(periodo)
                        ? periodo : "30";

        LocalDateTime ahora = LocalDateTime.now();

        LocalDateTime desde = switch (periodoValido) {
            case "30" -> ahora.minusDays(30);
            case "90" -> ahora.minusDays(90);
            case "365" -> ahora.minusDays(365);
            default -> null;
        };

        List<Reporte> todos = reportes.findAll();

        List<Reporte> cohorte = todos.stream()
                .filter(r -> r.getCreadoEn() != null &&
                        (desde == null ||
                                !r.getCreadoEn().isBefore(desde)))
                .toList();

        long total = cohorte.size();

        long enProceso = cohorte.stream()
                .filter(Reporte::enProceso)
                .count();

        long resueltos = cohorte.stream()
                .filter(r ->
                        r.getEstado() == Estado.ATENDIDO ||
                        r.getEstado() == Estado.CERRADO)
                .count();

        long rechazados = cohorte.stream()
                .filter(r -> r.getEstado() == Estado.RECHAZADO)
                .count();

        long noAtendidos = cohorte.stream()
                .filter(r -> r.getEstado() == Estado.NO_ATENDIDO)
                .count();

        long sinAsignarPeriodo = cohorte.stream()
                .filter(Reporte::isPendienteDeAsignacion)
                .count();

        long vencidosPeriodo = cohorte.stream()
                .filter(r ->
                        r.isVencido() ||
                        r.isIncumplimientoPlazo())
                .count();

        long porVencer = cohorte.stream()
                .filter(Reporte::isPorVencer)
                .count();

        long nuevosEnSemana = todos.stream()
                .filter(r -> r.getCreadoEn() != null &&
                        !r.getCreadoEn().isBefore(ahora.minusDays(7)))
                .count();

        long resueltosConRetraso = cohorte.stream()
                .filter(r ->
                        (r.getEstado() == Estado.ATENDIDO ||
                                r.getEstado() == Estado.CERRADO) &&
                        r.getFechaLimite() != null &&
                        r.getActualizadoEn() != null &&
                        r.getActualizadoEn().isAfter(r.getFechaLimite()))
                .count();

        double tasa = total == 0
                ? 0
                : Math.round(1000.0 * resueltos / total) / 10.0;

        // =====================================================
        // USUARIOS Y FUNCIONARIOS
        // =====================================================

        List<Usuario> todosUsuarios = usuarios.findAll();

        List<Usuario> trabajadores = todosUsuarios.stream()
                .filter(u -> ROLES_OPERATIVOS.contains(u.getRol()))
                .toList();

        Map<Long, Usuario> usuarioPorId = new HashMap<>();
        Map<String, Usuario> usuarioPorCorreo = new HashMap<>();

        for (Usuario u : todosUsuarios) {

            if (u.getId() != null) {
                usuarioPorId.put(u.getId(), u);
            }

            if (u.getCorreo() != null) {
                usuarioPorCorreo.put(
                        u.getCorreo().trim().toLowerCase(Locale.ROOT), u);
            }
        }

        Map<Long, Usuario> trabajadorPorId = new HashMap<>();
        Map<String, Usuario> trabajadorPorCorreo = new HashMap<>();

        for (Usuario u : trabajadores) {

            trabajadorPorId.put(u.getId(), u);

            if (u.getCorreo() != null) {
                trabajadorPorCorreo.put(
                        u.getCorreo().toLowerCase(Locale.ROOT), u);
            }
        }

        // =====================================================
        // REGISTRO DE ATENDIDOS Y NO ATENDIDOS
        // =====================================================

        Map<Long, Set<Long>> atencionesPorPersona = new HashMap<>();
        Map<Long, Set<Long>> noAtendidosPorPersona = new HashMap<>();

        Map<Long, LocalDateTime> primerasAtenciones = new HashMap<>();
        Map<Long, Reporte> reportePorId = new HashMap<>();
        Map<Long, Long> cargaActualPorPersona = new HashMap<>();

        for (Reporte r : todos) {

            if (r.getId() != null) {
                reportePorId.put(r.getId(), r);
            }

            if (r.getResponsable() != null &&
                    r.getResponsable().getId() != null &&
                    ESTADOS_CON_CARGA.contains(r.getEstado())) {

                cargaActualPorPersona.merge(
                        r.getResponsable().getId(),
                        1L,
                        Long::sum);
            }
        }

        List<HistorialReporte> eventos =
                historiales.findAllByOrderByFechaAsc();

        // Identificar confirmaciones negativas realizadas por ciudadanos.

        Set<Long> noAtendidosCiudadanoIds = new HashSet<>();

        for (HistorialReporte evento : eventos) {

            if (evento.getEstado() != Estado.NO_ATENDIDO ||
                    evento.getReporte() == null ||
                    evento.getReporte().getId() == null) {
                continue;
            }

            Usuario actor = usuarioActor(
                    evento,
                    usuarioPorCorreo,
                    usuarioPorId);

            if (actor != null && actor.getRol() == Rol.CIUDADANO) {

                noAtendidosCiudadanoIds.add(
                        evento.getReporte().getId());
            }
        }

        // Procesar historial de atención.

        for (HistorialReporte evento : eventos) {

            if (evento.getReporte() == null ||
                    evento.getReporte().getId() == null ||
                    evento.getFecha() == null) {
                continue;
            }

            long reporteId = evento.getReporte().getId();

            if (evento.getEstado() == Estado.ATENDIDO) {

                primerasAtenciones.merge(
                        reporteId,
                        evento.getFecha(),
                        (a, b) -> a.isBefore(b) ? a : b);

                if (desde == null ||
                        !evento.getFecha().isBefore(desde)) {

                    Long trabajadorId = responsableDelResultado(
                            evento,
                            trabajadorPorCorreo,
                            reportePorId);

                    if (trabajadorId != null &&
                            trabajadorPorId.containsKey(trabajadorId)) {

                        atencionesPorPersona
                                .computeIfAbsent(
                                        trabajadorId,
                                        k -> new HashSet<>())
                                .add(reporteId);
                    }
                }
            }

            if (evento.getEstado() == Estado.NO_ATENDIDO &&
                    (desde == null ||
                            !evento.getFecha().isBefore(desde))) {

                Long trabajadorId = responsableDelResultado(
                        evento,
                        trabajadorPorCorreo,
                        reportePorId);

                if (trabajadorId != null &&
                        trabajadorPorId.containsKey(trabajadorId)) {

                    noAtendidosPorPersona
                            .computeIfAbsent(
                                    trabajadorId,
                                    k -> new HashSet<>())
                            .add(reporteId);
                }
            }
        }

        // Compatibilidad con reportes históricos.

        for (Reporte r : todos) {

            if (r.getEstado() == Estado.NO_ATENDIDO &&
                    r.getResponsable() != null &&
                    r.getId() != null &&
                    r.getActualizadoEn() != null &&
                    (desde == null ||
                            !r.getActualizadoEn().isBefore(desde))) {

                Long id = r.getResponsable().getId();

                if (trabajadorPorId.containsKey(id)) {

                    noAtendidosPorPersona
                            .computeIfAbsent(
                                    id,
                                    k -> new HashSet<>())
                            .add(r.getId());
                }
            }
        }

        // =====================================================
        // RANKING DE FUNCIONARIOS
        // =====================================================

        List<Personal> rankingBase = new ArrayList<>();

        for (Usuario u : trabajadores) {

            long noAtendidosFuncionario = noAtendidosPorPersona
                    .getOrDefault(u.getId(), Set.of()).size();

            long atendidosFuncionario = atencionesPorPersona
                    .getOrDefault(u.getId(), Set.of()).size();

            long asignados = cargaActualPorPersona
                    .getOrDefault(u.getId(), 0L);

            int capacidad = u.getCapacidadOperativaEfectiva();

            int ocupacion = capacidad <= 0
                    ? (asignados > 0 ? 100 : 0)
                    : (int) Math.round(
                            100.0 * asignados / capacidad
                    );

            long exceso = Math.max(0L, asignados - capacidad);

            rankingBase.add(new Personal(
                    u.getId(),
                    u.getNombre(),
                    u.getRol().name(),
                    noAtendidosFuncionario,
                    atendidosFuncionario,
                    asignados,
                    0,
                    0,
                    capacidad,
                    exceso,
                    ocupacion,
                    u.isActivo()
            ));
        }

        long maxNoAtendidosRanking = rankingBase.stream()
                .mapToLong(Personal::noAtendidosPeriodo)
                .max()
                .orElse(0L);

        long maxAtendidosRanking = rankingBase.stream()
                .mapToLong(Personal::atendidosPeriodo)
                .max()
                .orElse(0L);

        List<Personal> ranking = rankingBase.stream()
                .map(p -> new Personal(
                        p.id(),
                        p.nombre(),
                        p.rol(),
                        p.noAtendidosPeriodo(),
                        p.atendidosPeriodo(),
                        p.asignadosActualmente(),
                        maxNoAtendidosRanking == 0
                                ? 0
                                : (int) Math.round(
                                        100.0 * p.noAtendidosPeriodo()
                                                / maxNoAtendidosRanking
                                ),
                        maxAtendidosRanking == 0
                                ? 0
                                : (int) Math.round(
                                        100.0 * p.atendidosPeriodo()
                                                / maxAtendidosRanking
                                ),
                        p.capacidadDiaria(),
                        p.excesoSobreCapacidad(),
                        p.porcentajeOcupacion(),
                        p.activo()
                ))
                .sorted(
                        Comparator.comparingLong(
                                Personal::noAtendidosPeriodo
                        ).reversed()
                        .thenComparing(
                                Personal::nombre,
                                String.CASE_INSENSITIVE_ORDER
                        )
                )
                .toList();

        // =====================================================
        // CAPACIDAD OPERATIVA Y DESBORDE
        // =====================================================

        List<Usuario> personalActivo = trabajadores.stream()
                .filter(Usuario::isActivo)
                .toList();

        long capacidadEquipo = personalActivo.stream()
                .mapToLong(Usuario::getCapacidadOperativaEfectiva)
                .sum();

        long cargaEquipo = cargaActualPorPersona.values()
                .stream()
                .mapToLong(Long::longValue)
                .sum();

        long desbordeEquipo = Math.max(
                0L,
                cargaEquipo - capacidadEquipo);

        List<CargaPersonal> cargaPersonal = trabajadores.stream()

                .map(u -> {

                    long carga = cargaActualPorPersona
                            .getOrDefault(u.getId(), 0L);

                    int capacidad =
                            u.getCapacidadOperativaEfectiva();

                    return new CargaPersonal(
                            u.getId(),
                            u.getNombre(),
                            u.getRol().name(),
                            u.isActivo(),
                            capacidad,
                            carga,
                            Math.max(0L, carga - capacidad)
                    );
                })

                .sorted(
                        Comparator.comparingLong(
                                CargaPersonal::excesoSobreCapacidad)
                                .reversed()
                                .thenComparing(
                                        Comparator.comparingLong(
                                                CargaPersonal::asignadosActivos)
                                                .reversed())
                                .thenComparing(
                                        CargaPersonal::nombre,
                                        String.CASE_INSENSITIVE_ORDER)
                )
                .toList();

        // =====================================================
        // DEMANDA INSATISFECHA
        // =====================================================

        long enBandeja = todos.stream()
                .filter(Reporte::isPendienteDeAsignacion)
                .count();

        long noAtendidosReasignar = todos.stream()
                .filter(r -> r.getEstado() == Estado.NO_ATENDIDO)
                .count();

        long noAtendidosCiudadano =
                noAtendidosCiudadanoIds.size();

        long vencidosActivos = todos.stream()
                .filter(r ->
                        ESTADOS_CON_CARGA.contains(r.getEstado()) &&
                                r.isVencido())
                .count();

        long vencidosPlazo = todos.stream()
                .filter(r ->
                        r.isVencido() ||
                                r.isIncumplimientoPlazo())
                .count();

        Operacion operacion = new Operacion(
                enBandeja,
                noAtendidosReasignar,
                noAtendidosCiudadano,
                vencidosPlazo,
                enBandeja + noAtendidosReasignar + vencidosActivos,
                capacidadEquipo,
                cargaEquipo,
                desbordeEquipo
        );

        // =====================================================
        // TIEMPO PROMEDIO DE ATENCIÓN
        // =====================================================

        double sumaHoras = 0;
        int cantidadTiempos = 0;

        for (var entrada : primerasAtenciones.entrySet()) {

            LocalDateTime atencion = entrada.getValue();

            if (desde != null && atencion.isBefore(desde)) {
                continue;
            }

            Reporte r = reportePorId.get(entrada.getKey());

            if (r == null ||
                    r.getCreadoEn() == null ||
                    atencion.isBefore(r.getCreadoEn())) {
                continue;
            }

            sumaHoras += Duration.between(
                    r.getCreadoEn(),
                    atencion)
                    .toMinutes() / 60.0;

            cantidadTiempos++;
        }

        Double promedioHoras = cantidadTiempos == 0
                ? null
                : Math.round(
                        10.0 * sumaHoras / cantidadTiempos) / 10.0;

        // =====================================================
        // CATEGORÍAS
        // =====================================================

        Map<String, Long> conteoCategorias = new TreeMap<>();

        for (Reporte r : cohorte) {

            conteoCategorias.merge(
                    r.getCategoriaEtiqueta(),
                    1L,
                    Long::sum);
        }

        List<CategoriaTop> topCategorias =
                conteoCategorias.entrySet().stream()

                        .sorted(
                                Map.Entry.<String, Long>
                                        comparingByValue()
                                        .reversed())

                        .limit(6)

                        .map(e -> new CategoriaTop(
                                e.getKey(),
                                e.getValue(),
                                total == 0
                                        ? 0
                                        : (int) Math.round(
                                                100.0 * e.getValue()
                                                        / total)))
                        .toList();

        // =====================================================
        // REPORTES MÁS ANTIGUOS
        // =====================================================

        List<Pendiente> antiguos = todos.stream()

                .filter(r ->
                        r.enProceso() ||
                                r.getEstado() == Estado.NO_ATENDIDO)

                .filter(r -> r.getCreadoEn() != null)

                .sorted(
                        Comparator.comparing(
                                Reporte::getCreadoEn))

                .limit(8)

                .map(r -> new Pendiente(
                        r.getId(),
                        r.getCodigo(),
                        r.getCategoriaEtiqueta(),
                        r.getEstado().getEtiqueta(),

                        r.getResponsable() == null
                                ? "Sin asignar"
                                : r.getResponsable().getNombre(),

                        Math.max(
                                0,
                                Duration.between(
                                        r.getCreadoEn(),
                                        ahora).toDays())
                ))

                .toList();

        // =====================================================
        // ENVIAR DATOS AL DASHBOARD
        // =====================================================

        m.addAttribute("periodoSeleccionado", periodoValido);

        m.addAttribute(
                "kpis",
                new Kpis(
                        total,
                        enProceso,
                        resueltos,
                        rechazados,
                        noAtendidos,
                        sinAsignarPeriodo,
                        vencidosPeriodo,
                        porVencer,
                        nuevosEnSemana,
                        resueltosConRetraso,
                        tasa,
                        promedioHoras
                ));

        m.addAttribute("ranking", ranking);
        m.addAttribute("operacion", operacion);
        m.addAttribute("cargaPersonal", cargaPersonal);
        m.addAttribute("topCategorias", topCategorias);
        m.addAttribute("antiguos", antiguos);
        m.addAttribute("gestorNombre", gestor.getNombre());

        return "admin-dashboard";
    }

    // =====================================================
    // HISTORIAL INDIVIDUAL DEL FUNCIONARIO
    // =====================================================

    @GetMapping("/funcionarios/{id}")
    public String historialFuncionario(
            @PathVariable Long id,
            Authentication autenticacion,
            Model m) {

        comprobarAcceso(autenticacion);

        Usuario trabajador = usuarios.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Funcionario no encontrado"));

        if (!ROLES_OPERATIVOS.contains(trabajador.getRol())) {

            throw new IllegalArgumentException(
                    "La cuenta seleccionada no pertenece al personal operativo");
        }

        List<Reporte> todos = reportes.findAll();

        Map<Long, Reporte> reportePorId = new HashMap<>();

        for (Reporte r : todos) {
            if (r.getId() != null) {
                reportePorId.put(r.getId(), r);
            }
        }

        Map<String, Usuario> porCorreo = new HashMap<>();
        Map<Long, Usuario> usuariosPorId = new HashMap<>();

        for (Usuario u : usuarios.findAll()) {

            if (u.getCorreo() != null) {
                porCorreo.put(
                        u.getCorreo().toLowerCase(Locale.ROOT), u);
            }

            if (u.getId() != null) {
                usuariosPorId.put(u.getId(), u);
            }
        }

        List<HistorialReporte> eventos =
                historiales.findAllByOrderByFechaAsc();

        Map<Long, List<HistorialReporte>> eventosPorReporte =
                new HashMap<>();

        for (HistorialReporte e : eventos) {

            if (e.getReporte() != null &&
                    e.getReporte().getId() != null) {

                eventosPorReporte
                        .computeIfAbsent(
                                e.getReporte().getId(),
                                k -> new ArrayList<>())
                        .add(e);
            }
        }

        List<GestionAuditoria> filas = new ArrayList<>();

        for (HistorialReporte evento : eventos) {

            if (evento.getFecha() == null ||
                    evento.getReporte() == null ||
                    evento.getReporte().getId() == null) {
                continue;
            }

            if (evento.getEstado() != Estado.ATENDIDO &&
                    evento.getEstado() != Estado.NO_ATENDIDO &&
                    evento.getEstado() != Estado.RECHAZADO) {
                continue;
            }

            Reporte reporte =
                    reportePorId.get(evento.getReporte().getId());

            if (reporte == null) {
                continue;
            }

            Long atribuido = responsableDelResultado(
                    evento,
                    porCorreo,
                    reportePorId);

            if (atribuido == null ||
                    !atribuido.equals(trabajador.getId())) {
                continue;
            }

            List<HistorialReporte> eventosDelReporte =
                    eventosPorReporte.getOrDefault(
                            reporte.getId(),
                            List.of());

            LocalDateTime inicio = inicioGestion(
                    evento,
                    trabajador.getId(),
                    eventosDelReporte,
                    porCorreo);

            boolean desdeRegistro = inicio == null;

            if (desdeRegistro) {
                inicio = reporte.getCreadoEn();
            }

            Usuario actorEvento = usuarioActor(
                    evento,
                    porCorreo,
                    usuariosPorId);

            boolean noAtendidoPorCiudadano =
                    evento.getEstado() == Estado.NO_ATENDIDO &&
                            actorEvento != null &&
                            actorEvento.getRol() == Rol.CIUDADANO;

            LocalDateTime finGestion = noAtendidoPorCiudadano
                    ? ultimaAtencionRegistrada(
                            evento,
                            trabajador.getId(),
                            eventosDelReporte,
                            porCorreo)
                    : evento.getFecha();

            if (finGestion == null) {
                finGestion = evento.getFecha();
            }

            String tiempo = inicio == null
                    ? "Sin datos"
                    : formatearDuracion(
                            Duration.between(inicio, finGestion));

            String referenciaTiempo = desdeRegistro
                    ? "Desde el registro"
                    : (evento.getEstado() == Estado.RECHAZADO
                            ? "Desde la revisión"
                            : (noAtendidoPorCiudadano
                                    ? "Hasta la atención registrada"
                                    : "Desde la asignación"));

            String detalle =
                    evento.getDetalle() == null ||
                            evento.getDetalle().isBlank()
                                    ? "Sin detalle registrado."
                                    : evento.getDetalle();

            filas.add(new GestionAuditoria(
                    reporte.getId(),
                    reporte.getCodigo(),
                    reporte.getCategoriaEtiqueta(),
                    evento.getEstado().getEtiqueta(),
                    evento.getFecha(),
                    inicio,
                    tiempo,
                    referenciaTiempo,
                    detalle
            ));
        }

        filas.sort(
                Comparator.comparing(
                        GestionAuditoria::fechaResultado)
                        .reversed());

        long atendidos = filas.stream()
                .filter(f -> "Atendido".equals(f.resultado()))
                .count();

        long noAtendidos = filas.stream()
                .filter(f -> "No atendido".equals(f.resultado()))
                .count();

        long rechazados = filas.stream()
                .filter(f -> "Rechazado".equals(f.resultado()))
                .count();

        m.addAttribute("trabajador", trabajador);
        m.addAttribute("historialFuncionario", filas);
        m.addAttribute("totalAtendidos", atendidos);
        m.addAttribute("totalNoAtendidos", noAtendidos);
        m.addAttribute("totalRechazados", rechazados);

        return "admin-funcionario-historial";
    }

    // =====================================================
    // VALIDAR ACCESO
    // =====================================================

    private Usuario comprobarAcceso(Authentication autenticacion) {

        if (autenticacion == null ||
                !autenticacion.isAuthenticated()) {

            throw new AccessDeniedException(
                    "Debes iniciar sesión para consultar el dashboard");
        }

        Usuario gestor = usuarios
                .findByCorreoIgnoreCase(autenticacion.getName())
                .orElseThrow(() ->
                        new AccessDeniedException(
                                "Cuenta no encontrada"));

        if (!gestor.isActivo() ||
                (gestor.getRol() != Rol.ADMIN &&
                 gestor.getRol() != Rol.SUPERVISOR &&
                 gestor.getRol() != Rol.FUNCIONARIO)) {

            throw new AccessDeniedException(
                    "No tienes permisos para consultar el dashboard interno");
        }

        return gestor;
    }
    // =====================================================
    // IDENTIFICAR RESPONSABLE DEL RESULTADO
    // =====================================================

    private Long responsableDelResultado(
            HistorialReporte evento,
            Map<String, Usuario> porCorreo,
            Map<Long, Reporte> reportePorId) {

        if (evento.getEstado() == Estado.NO_ATENDIDO) {

            if (evento.getResponsableUsuarioId() != null) {
                return evento.getResponsableUsuarioId();
            }

            Reporte r = evento.getReporte() == null
                    ? null
                    : reportePorId.get(evento.getReporte().getId());

            return r != null &&
                    r.getEstado() == Estado.NO_ATENDIDO &&
                    r.getResponsable() != null
                            ? r.getResponsable().getId()
                            : null;
        }

        if (evento.getEstado() == Estado.ATENDIDO &&
                evento.getResponsableUsuarioId() != null) {

            return evento.getResponsableUsuarioId();
        }

        if (evento.getActorUsuarioId() != null) {
            return evento.getActorUsuarioId();
        }

        if (evento.getAutor() != null) {

            Usuario autor = porCorreo.get(
                    evento.getAutor().toLowerCase(Locale.ROOT));

            if (autor != null) {
                return autor.getId();
            }
        }

        if (evento.getEstado() == Estado.ATENDIDO) {

            Reporte r = evento.getReporte() == null
                    ? null
                    : reportePorId.get(evento.getReporte().getId());

            if (r != null && r.getResponsable() != null) {
                return r.getResponsable().getId();
            }
        }

        return null;
    }

    // =====================================================
    // CALCULAR INICIO DE GESTIÓN
    // =====================================================

    private LocalDateTime inicioGestion(
            HistorialReporte resultado,
            Long trabajadorId,
            List<HistorialReporte> eventos,
            Map<String, Usuario> porCorreo) {

        LocalDateTime inicio = null;

        for (HistorialReporte e : eventos) {

            if (e.getFecha() == null ||
                    e.getFecha().isAfter(resultado.getFecha())) {
                continue;
            }

            boolean corresponde;

            if (resultado.getEstado() == Estado.RECHAZADO) {

                corresponde =
                        e.getEstado() == Estado.EN_REVISION &&
                                actorId(e, porCorreo) != null &&
                                actorId(e, porCorreo).equals(trabajadorId);

            } else {

                corresponde =
                        e.getEstado() == Estado.ASIGNADO &&
                                trabajadorId.equals(
                                        e.getResponsableUsuarioId());
            }

            if (corresponde &&
                    (inicio == null || e.getFecha().isAfter(inicio))) {

                inicio = e.getFecha();
            }
        }

        return inicio;
    }

    // =====================================================
    // IDENTIFICAR USUARIO QUE REALIZÓ LA ACCIÓN
    // =====================================================

    private Usuario usuarioActor(
            HistorialReporte evento,
            Map<String, Usuario> porCorreo,
            Map<Long, Usuario> usuariosPorId) {

        if (evento.getActorUsuarioId() != null) {
            return usuariosPorId.get(evento.getActorUsuarioId());
        }

        if (evento.getAutor() == null) {
            return null;
        }

        return porCorreo.get(
                evento.getAutor().toLowerCase(Locale.ROOT));
    }

    // =====================================================
    // ÚLTIMA ATENCIÓN REGISTRADA
    // =====================================================

    private LocalDateTime ultimaAtencionRegistrada(
            HistorialReporte noAtendido,
            Long trabajadorId,
            List<HistorialReporte> eventos,
            Map<String, Usuario> porCorreo) {

        LocalDateTime ultima = null;

        for (HistorialReporte e : eventos) {

            if (e.getEstado() != Estado.ATENDIDO ||
                    e.getFecha() == null ||
                    e.getFecha().isAfter(noAtendido.getFecha())) {
                continue;
            }

            Long responsable = e.getResponsableUsuarioId();

            if (responsable == null) {
                responsable = actorId(e, porCorreo);
            }

            if (trabajadorId.equals(responsable) &&
                    (ultima == null ||
                            e.getFecha().isAfter(ultima))) {

                ultima = e.getFecha();
            }
        }

        return ultima;
    }

    // =====================================================
    // OBTENER ID DEL ACTOR
    // =====================================================

    private Long actorId(
            HistorialReporte evento,
            Map<String, Usuario> porCorreo) {

        if (evento.getActorUsuarioId() != null) {
            return evento.getActorUsuarioId();
        }

        if (evento.getAutor() == null) {
            return null;
        }

        Usuario autor = porCorreo.get(
                evento.getAutor().toLowerCase(Locale.ROOT));

        return autor == null ? null : autor.getId();
    }

    // =====================================================
    // FORMATEAR TIEMPO DE GESTIÓN
    // =====================================================

    private String formatearDuracion(Duration duracion) {

        if (duracion == null || duracion.isNegative()) {
            return "Sin datos";
        }

        long dias = duracion.toDays();
        long horas = duracion.toHoursPart();
        long minutos = duracion.toMinutesPart();

        if (dias > 0) {
            return dias + " d " + horas + " h";
        }

        if (horas > 0) {
            return horas + " h " + minutos + " min";
        }

        return minutos + " min";
    }
}