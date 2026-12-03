
package pe.edu.pc8.service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.pc8.model.*;
import pe.edu.pc8.repository.*;
import pe.edu.pc8.web.*;

@Service
public class ReporteService {

    private final ReporteRepository reportes;
    private final HistorialRepository historial;
    private final NotificacionRepository notificaciones;
    private final UsuarioRepository usuarios;
    private final FotoService fotos;
    private final ApplicationEventPublisher eventos;
    private final CategoriaPersonalizadaService categoriasPersonalizadas;
    private final ChorrillosService chorrillos;
    private final int horasPlazo;

    public ReporteService(ReporteRepository reportes, HistorialRepository historial,
            NotificacionRepository notificaciones, UsuarioRepository usuarios, FotoService fotos,
            ApplicationEventPublisher eventos, CategoriaPersonalizadaService categoriasPersonalizadas,
            ChorrillosService chorrillos, @Value("${app.sla.horas-default:72}") int horasPlazo) {

        this.reportes = reportes;
        this.historial = historial;
        this.notificaciones = notificaciones;
        this.usuarios = usuarios;
        this.fotos = fotos;
        this.eventos = eventos;
        this.categoriasPersonalizadas = categoriasPersonalizadas;
        this.chorrillos = chorrillos;

        if (horasPlazo < 1 || horasPlazo > 8760) {
            throw new IllegalArgumentException("Plazo municipal fuera de rango");
        }

        this.horasPlazo = horasPlazo;
    }

    // ==========================================
    // VALIDACION GEOGRAFICA
    // ==========================================

    public void validarUbicacion(ReporteForm form) {

        if (!chorrillos.contiene(form.getLatitud(), form.getLongitud())) {

            throw new IllegalArgumentException("Selecciona una ubicación dentro del distrito de Chorrillos");
        }
    }

    // ==========================================
    // CONTROL DE FRECUENCIA
    // ==========================================

    public void verificarFrecuencia(Usuario ciudadano) {

        if (ciudadano == null || !ciudadano.isActivo() || ciudadano.getRol() != Rol.CIUDADANO) {

            throw new AccessDeniedException("No autorizado para registrar reportes");
        }

        LocalDateTime ahora = LocalDateTime.now();

        long ultimoMinuto = reportes.countByCiudadanoAndCreadoEnGreaterThanEqual(ciudadano, ahora.minusMinutes(1));

        if (ultimoMinuto >= 1) {
            throw new IllegalStateException(
                    "Ya registraste un reporte recientemente. " + "Espera al menos un minuto antes de enviar otro.");
        }

        long ultimaHora = reportes.countByCiudadanoAndCreadoEnGreaterThanEqual(ciudadano, ahora.minusHours(1));

        if (ultimaHora >= 5) {
            throw new IllegalStateException("Alcanzaste el límite de 5 reportes en una hora.");
        }

        long ultimas24Horas = reportes.countByCiudadanoAndCreadoEnGreaterThanEqual(ciudadano, ahora.minusHours(24));

        if (ultimas24Horas >= 15) {
            throw new IllegalStateException("Alcanzaste el límite de 15 reportes en 24 horas.");
        }
    }

    // ==========================================
    // VALIDAR CATEGORIA
    // ==========================================

    public void validarCategoriaDisponible(ReporteForm form) {

        if (form == null) {
            throw new IllegalArgumentException("Formulario de reporte no válido");
        }

        String opcion = form.getCategoriaOpcion();

        if (opcion == null || opcion.isBlank()) {
            throw new IllegalArgumentException("Selecciona una categoría");
        }

        if (opcion.startsWith("BASE:")) {

            try {
                Categoria.valueOf(opcion.substring(5));
                return;

            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Categoría no válida");
            }
        }

        if (opcion.startsWith("P:")) {

            final long id;

            try {
                id = Long.parseLong(opcion.substring(2));

            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Categoría personalizada no válida");
            }

            CategoriaPersonalizada personalizada = categoriasPersonalizadas.obtener(id);

            if (personalizada.getEstado() != EstadoCategoriaPersonalizada.APROBADA) {

                throw new IllegalArgumentException(
                        "Esta categoría todavía no está aprobada " + "para registrar reportes.");
            }

            return;
        }

        throw new IllegalArgumentException("Selecciona una categoría válida");
    }

    // ==========================================
    // VALIDAR SUBCATEGORIA
    // ==========================================

    public Subcategoria validarSubcategoria(ReporteForm form) {

        String opcion = form.getSubcategoriaOpcion();

        if (opcion == null || opcion.isBlank()) {
            return null;
        }

        String categoriaOpcion = form.getCategoriaOpcion();

        if (categoriaOpcion == null || !categoriaOpcion.startsWith("BASE:")) {

            throw new IllegalArgumentException(
                    "La subcategoría seleccionada no corresponde " + "a la categoría principal");
        }

        final Categoria categoriaPrincipal;
        final Subcategoria subcategoria;

        try {

            categoriaPrincipal = Categoria.valueOf(categoriaOpcion.substring(5));

            subcategoria = Subcategoria.valueOf(opcion.trim());

        } catch (IllegalArgumentException ex) {

            throw new IllegalArgumentException("La subcategoría seleccionada no es válida");
        }

        if (subcategoria.getCategoria() != categoriaPrincipal) {

            throw new IllegalArgumentException("La subcategoría no pertenece " + "a la categoría seleccionada");
        }

        return subcategoria;
    }

    // ==========================================
    // REGISTRAR REPORTE
    // ==========================================

    @Transactional
    public Reporte crear(ReporteForm form, Usuario ciudadano, String foto) {

        if (ciudadano == null || !ciudadano.isActivo() || ciudadano.getRol() != Rol.CIUDADANO) {

            throw new IllegalArgumentException("Solo un ciudadano activo puede registrar reportes");
        }

        verificarFrecuencia(ciudadano);
        validarUbicacion(form);
        validarDatosPersonales(form.getDescripcion());
        validarDatosPersonales(form.getReferencia());
        validarCategoriaDisponible(form);

        Reporte r = new Reporte();

        r.setCiudadano(ciudadano);

        String opcion = form.getCategoriaOpcion();

        if (opcion.startsWith("BASE:")) {

            try {
                r.setCategoria(Categoria.valueOf(opcion.substring(5)));

            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Categoría no válida");
            }

        } else if (opcion.startsWith("P:")) {

            try {

                long id = Long.parseLong(opcion.substring(2));

                r.setCategoriaPersonalizada(categoriasPersonalizadas.obtener(id));

            } catch (NumberFormatException ex) {

                throw new IllegalArgumentException("Categoría no válida");
            }

            r.setCategoria(Categoria.OTRO);

        } else {

            throw new IllegalArgumentException("Selecciona una categoría existente");
        }

        r.setSubcategoria(validarSubcategoria(form));

        r.setDescripcion(form.getDescripcion().trim());
        r.setUbicacion(form.getUbicacion().trim());

        r.setReferencia(
                form.getReferencia() == null || form.getReferencia().isBlank() ? null : form.getReferencia().trim());

        r.setLatitud(form.getLatitud());
        r.setLongitud(form.getLongitud());
        r.setArchivoImagen(foto);

        r.setIdentidadReservada(form.isIdentidadReservada());

        r.setCodigo("PC8-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());

        reportes.save(r);

        anotar(r, Estado.REGISTRADO, ciudadano, "Reporte registrado");

        return r;
    }

    // ==========================================
    // TRANSICIONES SEGUN ROL
    // ==========================================

    private void verificarTransicionPorRol(Estado antes, Estado nuevo, Rol rol) {

        if (antes == nuevo) {

            boolean reasignacionPermitida = antes == Estado.ASIGNADO && (rol == Rol.FUNCIONARIO || rol == Rol.ADMIN);

            if (reasignacionPermitida) {
                return;
            }

            throw new AccessDeniedException(
                    "No se permiten modificaciones sin " + "una transición de estado autorizada");
        }

        if (!transicionPermitida(antes, nuevo)) {

            throw new IllegalArgumentException(
                    "Transición no permitida desde " + antes.getEtiqueta() + " hacia " + nuevo.getEtiqueta());
        }

        // MANTENIMIENTO: ejecuta las intervenciones.

        if (rol == Rol.MANTENIMIENTO) {

            boolean permitido = (antes == Estado.ASIGNADO && nuevo == Estado.EN_ATENCION)
                    || (antes == Estado.EN_ATENCION && nuevo == Estado.PENDIENTE_SUPERVISION);

            if (!permitido) {

                throw new AccessDeniedException(
                        "Mantenimiento solo puede iniciar " + "la atención o enviarla a supervisión");
            }

            return;
        }

        // SUPERVISOR: aprueba o devuelve.

        if (rol == Rol.SUPERVISOR) {

            boolean permitido = antes == Estado.PENDIENTE_SUPERVISION
                    && (nuevo == Estado.ATENDIDO || nuevo == Estado.EN_ATENCION);

            if (!permitido) {

                throw new AccessDeniedException(
                        "El Supervisor solo puede aprobar " + "o devolver reportes pendientes de supervisión");
            }

            return;
        }

        // FUNCIONARIO: clasifica y distribuye.

        // FUNCIONARIO: clasifica, distribuye y aprueba intervenciones.

        if (rol == Rol.FUNCIONARIO) {

            boolean permitido =
                    (antes == Estado.REGISTRADO
                            && (nuevo == Estado.EN_REVISION
                            || nuevo == Estado.RECHAZADO))

                    || (antes == Estado.EN_REVISION
                            && (nuevo == Estado.ASIGNADO
                            || nuevo == Estado.RECHAZADO))

                    || (antes == Estado.NO_ATENDIDO
                            && nuevo == Estado.ASIGNADO)

                    || (antes == Estado.ASIGNADO
                            && nuevo == Estado.ASIGNADO)

                    // NUEVO: puede aprobar una intervención.
                    || (antes == Estado.PENDIENTE_SUPERVISION
                            && nuevo == Estado.ATENDIDO);

            if (!permitido) {

                throw new AccessDeniedException(
                        "El Funcionario no está autorizado "
                        + "para realizar esta transición");

            }

            return;
        }
        // ADMIN: respaldo administrativo.
        // Puede realizar tareas de gestión y supervisión.

        if (rol == Rol.ADMIN) {

            boolean gestion = (antes == Estado.REGISTRADO && (nuevo == Estado.EN_REVISION || nuevo == Estado.RECHAZADO))
                    || (antes == Estado.EN_REVISION && (nuevo == Estado.ASIGNADO || nuevo == Estado.RECHAZADO))
                    || (antes == Estado.NO_ATENDIDO && nuevo == Estado.ASIGNADO)
                    || (antes == Estado.ASIGNADO && nuevo == Estado.ASIGNADO);

            boolean supervision = antes == Estado.PENDIENTE_SUPERVISION
                    && (nuevo == Estado.ATENDIDO || nuevo == Estado.EN_ATENCION);

            if (!gestion && !supervision) {

                throw new AccessDeniedException("Transición no autorizada para administrador");
            }

            return;
        }

        throw new AccessDeniedException("Tu rol no puede modificar reportes");
    }

    // ==========================================
    // ACTUALIZACION MUNICIPAL
    // ==========================================

    @Transactional
    public void actualizar(Reporte r, ActualizacionForm form, Usuario actor) throws IOException {

        if (r == null || form == null || actor == null || !actor.isActivo() || actor.getRol() == null) {

            throw new AccessDeniedException("Usuario o reporte no válido");
        }

        Rol rol = actor.getRol();

        boolean funcionario = rol == Rol.FUNCIONARIO;
        boolean supervisor = rol == Rol.SUPERVISOR;
        boolean mantenimiento = rol == Rol.MANTENIMIENTO;
        boolean admin = rol == Rol.ADMIN;

        if (!funcionario && !supervisor && !mantenimiento && !admin) {

            throw new AccessDeniedException("No autorizado a gestionar incidencias");
        }

        // ======================================
        // VERIFICAR RESPONSABLE DE MANTENIMIENTO
        // ======================================

        if (mantenimiento
                && (r.getResponsable() == null || !Objects.equals(r.getResponsable().getId(), actor.getId()))) {

            throw new AccessDeniedException("Este reporte no está asignado a tu cuenta");
        }

        Estado antes = r.getEstado();
        Estado nuevo = form.getEstado();

        if (nuevo == null) {

            throw new IllegalArgumentException("Selecciona un estado");
        }

        if (antes == Estado.CERRADO || antes == Estado.RECHAZADO) {

            throw new IllegalArgumentException("Un reporte cerrado o rechazado no puede modificarse");
        }

        if (nuevo == Estado.NO_ATENDIDO) {

            throw new IllegalArgumentException(
                    "La no atención se registra por confirmación " + "ciudadana o vencimiento automático");
        }

        if (antes == Estado.NO_ATENDIDO && nuevo != Estado.ASIGNADO) {

            throw new IllegalArgumentException("Debes reasignar el reporte no atendido");
        }

        verificarTransicionPorRol(antes, nuevo, rol);

        // ======================================
        // RESPONSABLE Y AREA ANTERIORES
        // ======================================

        Usuario responsableAnterior = r.getResponsable();
        Usuario responsable = responsableAnterior;

        AreaMunicipal areaAnterior = r.getArea();
        AreaMunicipal area = areaAnterior;


        // ======================================
        // RESTRICCIONES DEL SUPERVISOR
        // ======================================

        if (supervisor) {

            if (antes != Estado.PENDIENTE_SUPERVISION) {
                throw new AccessDeniedException(
                        "Solo puedes revisar intervenciones pendientes de supervisión");
            }

            if (form.getResponsableId() != null
                    && (responsableAnterior == null
                    || !Objects.equals(
                            form.getResponsableId(),
                            responsableAnterior.getId()))) {

                throw new AccessDeniedException(
                        "El Supervisor no puede asignar ni cambiar responsables");
            }

            if (form.getArea() != null && form.getArea() != areaAnterior) {
                throw new AccessDeniedException(
                        "El Supervisor no puede cambiar el área municipal");
            }

            if (form.getFotoAtencion() != null
                    && !form.getFotoAtencion().isEmpty()) {

                throw new AccessDeniedException(
                        "El Supervisor no puede modificar la evidencia de Mantenimiento");
            }
        }

        // ======================================
        // RESTRICCIONES DEL FUNCIONARIO
        // AL APROBAR UNA INTERVENCIÓN
        // ======================================

        if (funcionario
                && antes == Estado.PENDIENTE_SUPERVISION
                && nuevo == Estado.ATENDIDO) {

            if (form.getResponsableId() != null
                    && (responsableAnterior == null
                    || !Objects.equals(
                            form.getResponsableId(),
                            responsableAnterior.getId()))) {

                throw new AccessDeniedException(
                        "El Funcionario no puede cambiar el responsable al aprobar una intervención");
            }

            if (form.getArea() != null && form.getArea() != areaAnterior) {
                throw new AccessDeniedException(
                        "El Funcionario no puede cambiar el área al aprobar una intervención");
            }

            if (form.getFotoAtencion() != null
                    && !form.getFotoAtencion().isEmpty()) {

                throw new AccessDeniedException(
                        "El Funcionario no puede modificar la evidencia de Mantenimiento");
            }
        }

        // ======================================
        // RESTRICCIONES DE MANTENIMIENTO
        // ======================================

        if (mantenimiento) {

            if (form.getArea() != null && form.getArea() != areaAnterior) {
                throw new AccessDeniedException(
                        "Mantenimiento no puede cambiar el área");
            }

            if (form.getResponsableId() != null
                    && !Objects.equals(form.getResponsableId(), actor.getId())) {

                throw new AccessDeniedException(
                        "Mantenimiento no puede cambiar el responsable");
            }
        }

        // ======================================
        // COMENTARIOS
        // ======================================

        String comentario = form.getObservacion() == null ? "" : form.getObservacion().trim();

        validarDatosPersonales(comentario);

        if (nuevo == Estado.RECHAZADO && comentario.isBlank()) {

            throw new IllegalArgumentException("Debes registrar una justificación para rechazar");
        }

        if (nuevo == Estado.CERRADO && comentario.isBlank()) {

            throw new IllegalArgumentException("El cierre excepcional debe incluir una justificación");
        }

        // ======================================
        // ASIGNACION: FUNCIONARIO Y ADMIN
        // ======================================

        if (funcionario || admin) {

            if (form.getResponsableId() != null) {

                responsable = usuarios.findById(form.getResponsableId())
                        .orElseThrow(() -> new IllegalArgumentException("Responsable no encontrado"));

                if (!responsable.isActivo() || responsable.getRol() != Rol.MANTENIMIENTO) {

                    throw new IllegalArgumentException(
                            "El responsable ejecutor debe ser " + "un trabajador activo de Mantenimiento");
                }
            }

            if (form.getArea() != null) {
                area = form.getArea();
            }
        }

        // ======================================
        // REASIGNACION DE NO ATENDIDOS
        // ======================================

        boolean reasignacion = antes == Estado.NO_ATENDIDO && nuevo == Estado.ASIGNADO;

        if (nuevo == Estado.ASIGNADO && responsable == null) {

            throw new IllegalArgumentException("Debes seleccionar un responsable de Mantenimiento");
        }

        if (reasignacion && form.getResponsableId() == null) {

            throw new IllegalArgumentException("Selecciona un responsable para iniciar " + "la nueva atención");
        }

        // ======================================
        // PROTEGER RESPONSABLE DE ATENCIONES
        // FINALIZADAS
        // ======================================

        if (antes == Estado.ATENDIDO && responsableAnterior != null
                && !Objects.equals(responsableAnterior.getId(), responsable == null ? null : responsable.getId())) {

            throw new IllegalArgumentException("No puedes cambiar el responsable " + "de una atención finalizada");
        }

        // ======================================
        // VALIDAR AREA Y RESPONSABLE
        // ======================================

        if ((nuevo == Estado.ASIGNADO || nuevo == Estado.EN_ATENCION || nuevo == Estado.PENDIENTE_SUPERVISION
                || nuevo == Estado.ATENDIDO) && (area == null || responsable == null)) {

            throw new IllegalArgumentException("El reporte debe tener un área " + "y un responsable asignado");
        }

        // ======================================
        // EVIDENCIA OBLIGATORIA
        // PARA ENVIAR A SUPERVISION
        // ======================================

        if (nuevo == Estado.PENDIENTE_SUPERVISION) {

            if (!mantenimiento) {

                throw new AccessDeniedException("Solo Mantenimiento puede enviar " + "una intervención a supervisión");
            }

            if (comentario.isBlank()) {

                throw new IllegalArgumentException(
                        "Describe el trabajo realizado antes " + "de enviarlo a supervisión");
            }

            if (form.getFotoAtencion() == null || form.getFotoAtencion().isEmpty()) {

                throw new IllegalArgumentException("Adjunta una fotografía nueva " + "como evidencia de la atención");
            }
        }

        // ======================================
        // DEVOLUCION DEL SUPERVISOR
        // ======================================

        if (supervisor && nuevo == Estado.EN_ATENCION && comentario.length() < 10) {

            throw new IllegalArgumentException("Explica qué debe corregir Mantenimiento " + "(mínimo 10 caracteres)");
        }

        // ======================================
        // CONTROL DEL RELOJ SLA
        // ======================================

        LocalDateTime ahora = LocalDateTime.now();

        boolean iniciarPausaSla =
                antes == Estado.EN_ATENCION
                && nuevo == Estado.PENDIENTE_SUPERVISION;

        boolean reanudarSla =
                antes == Estado.PENDIENTE_SUPERVISION
                && nuevo == Estado.EN_ATENCION;

        // Validar antes de guardar la fotografía.

        if (iniciarPausaSla) {

            if (r.getFechaLimite() == null
                    || !r.getFechaLimite().isAfter(ahora)) {

                throw new IllegalStateException(
                        "El plazo de atención ya venció. "
                        + "No se puede enviar a supervisión.");
            }

            if (r.getFechaPausaSla() != null) {

                throw new IllegalStateException(
                        "El plazo ya se encuentra pausado");
            }
        }

        if (reanudarSla) {

            LocalDateTime inicioPausa =
                    r.getFechaPausaSla() != null
                            ? r.getFechaPausaSla()
                            : r.getActualizadoEn();

            if (r.getFechaLimite() == null
                    || inicioPausa == null
                    || inicioPausa.isAfter(ahora)) {

                throw new IllegalStateException(
                        "No se puede recuperar el tiempo restante del SLA");
            }
        }

        // ======================================
        // GUARDAR FOTOGRAFIA
        // ======================================

        String fotoAtencion = null;

        if (mantenimiento && form.getFotoAtencion() != null && !form.getFotoAtencion().isEmpty()) {

            fotoAtencion = fotos.guardar(form.getFotoAtencion());
        }

        if (reasignacion) {

            r.setArchivoAtencion(null);

        } else if (fotoAtencion != null) {

            r.setArchivoAtencion(fotoAtencion);
        }

        // ======================================
        // ACTUALIZAR REPORTE
        // ======================================

        boolean nuevoResponsable = responsable != null
                && (responsableAnterior == null || !Objects.equals(responsableAnterior.getId(), responsable.getId()));

        r.setArea(area);
        r.setResponsable(responsable);

        // ======================================
        // CONTROL DE PAUSA Y REANUDACION DEL SLA
        // ======================================

        // 1. Si el supervisor devuelve el reporte,
        // recuperar el tiempo restante.

        if (reanudarSla) {

            r.reanudarSla(ahora);

        }

        // 2. Asignación inicial o reasignación.
        // Se inicia un nuevo plazo de 72 horas.

        else if (responsable != null
                && (r.getFechaLimite() == null
                || nuevoResponsable
                || reasignacion)) {

            r.setFechaLimite(
                    ahora.plusHours(horasPlazo));

            r.setFechaPausaSla(null);
        }

        // 3. Mantenimiento envía a supervisión.
        // Se detiene el reloj.

        if (iniciarPausaSla) {

            r.pausarSla(ahora);
        }

        // 4. Si el supervisor aprueba,
        // ya no existe una pausa pendiente.

        if (nuevo == Estado.ATENDIDO
                || nuevo == Estado.CERRADO
                || nuevo == Estado.RECHAZADO
                || nuevo == Estado.NO_ATENDIDO) {

            r.setFechaPausaSla(null);
        }
        r.setEstado(nuevo);

        if (!comentario.isBlank()) {
            r.setObservacion(comentario);
        }

        r.setActualizadoEn(ahora);

        reportes.save(r);

        // ======================================
        // HISTORIAL
        // ======================================

        String detalle = (nuevoResponsable ? "Responsable asignado: " + responsable.getNombre() + ". " : "")
                + (supervisor && nuevo == Estado.ATENDIDO ? "Intervención aprobada por el Supervisor. " : "")
                + (supervisor && nuevo == Estado.EN_ATENCION
                        ? "Intervención devuelta a Mantenimiento " + "para corrección. "
                        : "")
                + (funcionario
                        && antes == Estado.PENDIENTE_SUPERVISION
                        && nuevo == Estado.ATENDIDO
                        ? "Intervención aprobada por el Funcionario. " : "")
                + comentario;

        anotar(r, nuevo, actor, detalle);

        // ======================================
        // NOTIFICAR AL CIUDADANO
        // ======================================

        if (antes != nuevo) {

            notificarCiudadano(r, "Tu reporte " + r.getCodigo() + " cambió a «" + nuevo.getEtiqueta() + "».");
        }

        // ======================================
        // NOTIFICAR A SUPERVISORES
        // ======================================

        if (antes != Estado.PENDIENTE_SUPERVISION && nuevo == Estado.PENDIENTE_SUPERVISION) {

            for (Usuario usuarioSupervisor : usuarios.findAll()) {

                if (usuarioSupervisor.isActivo() && usuarioSupervisor.getRol() == Rol.SUPERVISOR) {

                    notificarInternamente(usuarioSupervisor, r,
                            "El reporte " + r.getCodigo() + " está pendiente de tu supervisión.");
                }
            }
        }
        // ======================================
        // NOTIFICAR DEVOLUCION
        // ======================================

        if (supervisor && antes == Estado.PENDIENTE_SUPERVISION && nuevo == Estado.EN_ATENCION && responsable != null) {

            notificarInternamente(responsable, r, "El Supervisor devolvió el reporte " + r.getCodigo()
                    + " para corregir la intervención. " + "Revisa la observación.");
        }

        // ======================================
        // NOTIFICAR NUEVA ASIGNACION
        // ======================================

        boolean acabaDeAsignarse = antes != Estado.ASIGNADO && nuevo == Estado.ASIGNADO;

        if (responsable != null && responsable.getRol() == Rol.MANTENIMIENTO
                && (nuevoResponsable || acabaDeAsignarse)) {

            notificarInternamente(responsable, r, "Se te asignó el reporte " + r.getCodigo()
                    + ". Revisa la incidencia en tu panel de mantenimiento.");
        }
    }

    // ==========================================
    // CONFIRMACION CIUDADANA
    // ==========================================

    @Transactional
    public void confirmarAtencion(Reporte r, Usuario ciudadano, boolean acepta, String motivo) {

        if (ciudadano == null || !ciudadano.isActivo() || ciudadano.getRol() != Rol.CIUDADANO
                || r.getCiudadano() == null || !Objects.equals(r.getCiudadano().getId(), ciudadano.getId())) {

            throw new AccessDeniedException("Este reporte no te pertenece");
        }

        if (r.getEstado() != Estado.ATENDIDO) {

            throw new IllegalArgumentException("Solo puedes responder a reportes que figuren como atendidos");
        }

        String texto = motivo == null ? "" : motivo.trim();

        validarDatosPersonales(texto);

        if (!acepta && (texto.length() < 10 || texto.length() > 700)) {

            throw new IllegalArgumentException("Explica por qué el problema continúa " + "(10 a 700 caracteres)");
        }

        LocalDateTime ahora = LocalDateTime.now();

        r.setEstado(acepta ? Estado.CERRADO : Estado.NO_ATENDIDO);

        r.setActualizadoEn(ahora);

        r.setObservacion(acepta ? "Solución confirmada por el ciudadano" : texto);

        reportes.save(r);

        anotar(r, r.getEstado(), ciudadano, acepta ? "Atención confirmada por el ciudadano"
                : "El ciudadano confirma que no se solucionó: " + texto);

        notificarCiudadano(r, acepta ? "Confirmaste la solución de " + r.getCodigo()
                : "Registraste que el reporte " + r.getCodigo() + " no fue atendido.");

        if (!acepta && r.getResponsable() != null) {

            notificarInternamente(r.getResponsable(), r, "El ciudadano indicó que el problema del reporte "
                    + r.getCodigo() + " continúa. El reporte quedó como No atendido.");
        }
    }

    // ==========================================
    // VENCIMIENTO AUTOMATICO DE REPORTES
    // ==========================================

    @Transactional
    public void verificarReportesVencidos() {

        LocalDateTime ahora = LocalDateTime.now();

        // Solo se vigilan tareas asignadas
        // que están en proceso de atención.
        // La espera de supervisión no se atribuye
        // como incumplimiento a Mantenimiento.

        List<Estado> estadosVigilados = List.of(Estado.ASIGNADO, Estado.EN_ATENCION);

        List<Reporte> vencidos = reportes.findReportesConPlazoIncumplido(ahora, estadosVigilados);

        int cantidad = 0;

        for (Reporte r : vencidos) {

            if (!estadosVigilados.contains(r.getEstado())) {
                continue;
            }

            if (r.getResponsable() == null) {
                continue;
            }

            if (r.getFechaLimite() == null || r.getFechaLimite().isAfter(ahora)) {
                continue;
            }

            Usuario responsableAnterior = r.getResponsable();

            r.setEstado(Estado.NO_ATENDIDO);
            r.setActualizadoEn(ahora);

            String detalle = "NO ATENDIDO POR VENCIMIENTO AUTOMÁTICO. " + "El responsable no completó la atención "
                    + "dentro del plazo establecido. " + "Responsable: " + responsableAnterior.getNombre()
                    + ". Fecha límite: " + r.getFechaLimite();

            r.setObservacion(detalle);

            reportes.save(r);

            anotar(r, Estado.NO_ATENDIDO, null, detalle);

            notificarCiudadano(r, "Tu reporte " + r.getCodigo() + " superó el plazo de atención "
                    + "y fue registrado como NO ATENDIDO.");

            notificarInternamente(responsableAnterior, r,
                    "El reporte " + r.getCodigo() + " fue marcado como NO ATENDIDO " + "por incumplimiento del plazo.");

            for (Usuario supervisor : usuarios.findAll()) {

                if (supervisor.isActivo() && supervisor.getRol() == Rol.SUPERVISOR) {

                    notificarInternamente(supervisor, r, "ALERTA DE INCUMPLIMIENTO: El reporte " + r.getCodigo()
                            + " venció sin atención. Responsable: " + responsableAnterior.getNombre());
                }
            }

            cantidad++;
        }

        if (cantidad > 0) {

            System.out.println(
                    "CiudadConecta: se registraron " + cantidad + " reportes como NO ATENDIDOS por vencimiento.");
        }
    }

    // ==========================================
    // NOTIFICACIONES INTERNAS
    // ==========================================

    private void notificarInternamente(Usuario destinatario, Reporte reporte, String mensaje) {

        if (destinatario == null || !destinatario.isActivo()) {
            return;
        }

        Notificacion n = new Notificacion();

        n.setDestinatario(destinatario);
        n.setReporte(reporte);
        n.setMensaje(mensaje);

        notificaciones.save(n);
    }

    // ==========================================
    // NOTIFICACIONES DEL CIUDADANO Y CORREO
    // ==========================================

    private void notificarCiudadano(Reporte r, String mensaje) {

        notificarInternamente(r.getCiudadano(), r, mensaje);

        eventos.publishEvent(
                new EventoEstadoReporte(r.getCiudadano().getId(), r.getCodigo(), r.getEstado().getEtiqueta()));
    }

    // ==========================================
    // TRANSICIONES GENERALES
    // ==========================================

    public static boolean transicionPermitida(Estado desde, Estado hacia) {

        if (desde == hacia) {
            return true;
        }

        if (hacia == Estado.RECHAZADO) {
            return desde == Estado.REGISTRADO || desde == Estado.EN_REVISION;
        }

        return switch (desde) {

        case REGISTRADO -> hacia == Estado.EN_REVISION;

        case EN_REVISION -> hacia == Estado.ASIGNADO;

        case ASIGNADO -> hacia == Estado.EN_ATENCION;

        case EN_ATENCION -> hacia == Estado.PENDIENTE_SUPERVISION;

        case PENDIENTE_SUPERVISION -> hacia == Estado.ATENDIDO || hacia == Estado.EN_ATENCION;

        case ATENDIDO -> hacia == Estado.CERRADO;

        case NO_ATENDIDO -> hacia == Estado.ASIGNADO;



        default -> false;
        };
    }

    // ==========================================
    // HISTORIAL COMPLETO
    // ==========================================

    private void anotar(Reporte r, Estado estado, Usuario actor, String detalle) {

        HistorialReporte h = new HistorialReporte();

        h.setReporte(r);
        h.setEstado(estado);

        h.setAutor(actor != null ? actor.getCorreo() : "SISTEMA");

        h.setActorUsuarioId(actor != null ? actor.getId() : null);

        h.setResponsableUsuarioId(r.getResponsable() != null ? r.getResponsable().getId() : null);

        h.setDetalle(detalle);
        h.setFecha(LocalDateTime.now());

        historial.save(h);
    }

    // ==========================================
    // PROTECCION DE DATOS PERSONALES
    // ==========================================

    private static final Pattern CORREO_PATTERN = Pattern.compile("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}");

    private static final Pattern TELEFONO_PERU_PATTERN = Pattern
            .compile("(?<!\\d)(?:\\+?51[\\s.-]?)?9(?:[\\s.-]?\\d){8}(?!\\d)");

    private static final Pattern DNI_PATTERN = Pattern
            .compile("(?i)\\b(?:DNI|documento(?:\\s+de\\s+identidad)?)" + "\\s*(?:n[°º.]?\\s*)?[:#-]?\\s*\\d{8}\\b");

    private void validarDatosPersonales(String texto) {

        if (texto == null || texto.isBlank()) {
            return;
        }

        if (CORREO_PATTERN.matcher(texto).find() || TELEFONO_PERU_PATTERN.matcher(texto).find()
                || DNI_PATTERN.matcher(texto).find()) {

            throw new IllegalArgumentException("Por privacidad, no incluyas correos electrónicos, "
                    + "teléfonos ni números de DNI en la descripción "
                    + "u observación. Elimina esos datos e inténtalo nuevamente.");
        }
    }
}
