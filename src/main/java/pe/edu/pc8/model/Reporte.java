
package pe.edu.pc8.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "reportes")
public class Reporte {

    private static final long HORAS_ALERTA_ASIGNACION = 24;
    private static final long HORAS_MAXIMAS_SIN_ASIGNAR = 48;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 25)
    private String codigo;

    // ========================================
    // CATEGORÍA PRINCIPAL
    // ========================================

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Categoria categoria;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "categoria_personalizada_id")
    private CategoriaPersonalizada categoriaPersonalizada;

    // ========================================
    // SUBCATEGORÍA
    // ========================================

    @Enumerated(EnumType.STRING)
    @Column(name = "subcategoria", length = 60)
    private Subcategoria subcategoria;

    // ========================================
    // INFORMACIÓN DE LA INCIDENCIA
    // ========================================

    @Column(nullable = false, length = 1000)
    private String descripcion;

    @Column(nullable = false, length = 260)
    private String ubicacion;

    @Column(name = "referencia", length = 260)
    private String referencia;

    private Double latitud;
    private Double longitud;

    @Column(length = 50)
    private String archivoImagen;

    @Column(length = 50)
    private String archivoAtencion;

    // ========================================
    // ESTADO Y GESTIÓN MUNICIPAL
    // ========================================

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Estado estado = Estado.REGISTRADO;

    @Enumerated(EnumType.STRING)
    private AreaMunicipal area;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "responsable_id")
    private Usuario responsable;

    private LocalDateTime fechaLimite;

    @Column(length = 700)
    private String observacion;

    // ========================================
    // CIUDADANO Y FECHAS
    // ========================================

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    private Usuario ciudadano;

    @Column(nullable = false)
    private LocalDateTime creadoEn = LocalDateTime.now();

    private LocalDateTime actualizadoEn = LocalDateTime.now();


    @Column(name = "fecha_pausa_sla")
    private LocalDateTime fechaPausaSla;

    // ========================================
    // IDENTIDAD RESERVADA
    // ========================================

    @Column(name = "identidad_reservada", nullable = false)
    private boolean identidadReservada = true;

    // ========================================
    // GETTERS Y SETTERS
    // ========================================

    public Long getId() {
        return id;
    }

    public void setId(Long v) {
        id = v;
    }

    public String getCodigo() {
        return codigo;
    }

    public void setCodigo(String v) {
        codigo = v;
    }

    public Categoria getCategoria() {
        return categoria;
    }

    public void setCategoria(Categoria v) {
        categoria = v;
    }

    public CategoriaPersonalizada getCategoriaPersonalizada() {
        return categoriaPersonalizada;
    }

    public void setCategoriaPersonalizada(
            CategoriaPersonalizada v) {

        categoriaPersonalizada = v;
    }

    public String getCategoriaEtiqueta() {

        return categoriaPersonalizada == null
            ? categoria.getEtiqueta()
            : categoriaPersonalizada.getNombre();
    }

    public LocalDateTime getFechaPausaSla() {
        return fechaPausaSla;
    }

    public void setFechaPausaSla(LocalDateTime v) {
        fechaPausaSla = v;
    }

 // ========================================
 // PAUSAR SLA
 // ========================================

 public void pausarSla(LocalDateTime ahora) {

     if (estado != Estado.EN_ATENCION) {
         throw new IllegalStateException(
                 "El reporte no está en atención");
     }

     if (fechaLimite == null) {
         throw new IllegalStateException(
                 "El reporte no tiene fecha límite");
     }

     if (!fechaLimite.isAfter(ahora)) {
         throw new IllegalStateException(
                 "El plazo de atención ya venció");
     }

     if (fechaPausaSla != null) {
         throw new IllegalStateException(
                 "El plazo ya está pausado");
     }

     fechaPausaSla = ahora;
 }

 // ========================================
 // REANUDAR SLA
 // ========================================

 public void reanudarSla(LocalDateTime ahora) {

     if (estado != Estado.PENDIENTE_SUPERVISION) {
         throw new IllegalStateException(
                 "El reporte no está pendiente de supervisión");
     }

     if (fechaLimite == null) {
         throw new IllegalStateException(
                 "El reporte no tiene fecha límite");
     }

     // Compatibilidad con reportes pendientes
     // creados antes de incorporar fechaPausaSla.
     LocalDateTime inicioPausa =
             fechaPausaSla != null
                     ? fechaPausaSla
                     : actualizadoEn;

     if (inicioPausa == null || inicioPausa.isAfter(ahora)) {
         throw new IllegalStateException(
                 "No se puede determinar el inicio de la pausa");
     }

     Duration tiempoPausado =
             Duration.between(inicioPausa, ahora);

     fechaLimite = fechaLimite.plus(tiempoPausado);

     fechaPausaSla = null;
 }

 private boolean slaEnEjecucion() {

        return estado == Estado.ASIGNADO
                || estado == Estado.EN_ATENCION;
    }

    // ========================================
    // MÉTODOS DE SUBCATEGORÍA
    // ========================================

    public Subcategoria getSubcategoria() {
        return subcategoria;
    }

    public void setSubcategoria(Subcategoria v) {
        subcategoria = v;
    }

    @Transient
    public String getSubcategoriaEtiqueta() {

        return subcategoria == null
            ? "Sin especificar"
            : subcategoria.getEtiqueta();
    }

    // ========================================
    // DATOS DE LA INCIDENCIA
    // ========================================

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String v) {
        descripcion = v;
    }

    public String getUbicacion() {
        return ubicacion;
    }

    public void setUbicacion(String v) {
        ubicacion = v;
    }

    public String getReferencia() {
        return referencia;
    }

    public void setReferencia(String v) {
        referencia = v;
    }

    public Double getLatitud() {
        return latitud;
    }

    public void setLatitud(Double v) {
        latitud = v;
    }

    public Double getLongitud() {
        return longitud;
    }

    public void setLongitud(Double v) {
        longitud = v;
    }

    public String getArchivoAtencion() {
        return archivoAtencion;
    }

    public void setArchivoAtencion(String v) {
        archivoAtencion = v;
    }

    public String getArchivoImagen() {
        return archivoImagen;
    }

    public void setArchivoImagen(String v) {
        archivoImagen = v;
    }

    // ========================================
    // ESTADO Y RESPONSABLE
    // ========================================

    public Estado getEstado() {
        return estado;
    }

    public void setEstado(Estado v) {
        estado = v;
    }

    public AreaMunicipal getArea() {
        return area;
    }

    public void setArea(AreaMunicipal v) {
        area = v;
    }

    public Usuario getResponsable() {
        return responsable;
    }

    public void setResponsable(Usuario v) {
        responsable = v;
    }

    public LocalDateTime getFechaLimite() {
        return fechaLimite;
    }

    public void setFechaLimite(LocalDateTime v) {
        fechaLimite = v;
    }

    public String getObservacion() {
        return observacion;
    }

    public void setObservacion(String v) {
        observacion = v;
    }

    // ========================================
    // CIUDADANO Y FECHAS
    // ========================================

    public Usuario getCiudadano() {
        return ciudadano;
    }

    public void setCiudadano(Usuario v) {
        ciudadano = v;
    }

    public LocalDateTime getCreadoEn() {
        return creadoEn;
    }

    public void setCreadoEn(LocalDateTime v) {
        creadoEn = v;
    }

    public LocalDateTime getActualizadoEn() {
        return actualizadoEn;
    }

    public void setActualizadoEn(LocalDateTime v) {
        actualizadoEn = v;
    }

    // ========================================
    // PRIVACIDAD DEL CIUDADANO
    // ========================================

    public boolean isIdentidadReservada() {
        return identidadReservada;
    }

    public void setIdentidadReservada(
            boolean identidadReservada) {

        this.identidadReservada = identidadReservada;
    }

    // ========================================
    // ESTADOS DE ATENCIÓN
    // ========================================

    public boolean enProceso() {

        return estado != Estado.ATENDIDO
            && estado != Estado.CERRADO
            && estado != Estado.RECHAZADO
            && estado != Estado.NO_ATENDIDO;
    }

    // ========================================
    // NUEVO: REPORTE NO ATENDIDO
    // ========================================

    @Transient
    public boolean isNoAtendido() {

        return estado == Estado.NO_ATENDIDO;
    }

    // ========================================
    // REPORTE VENCIDO
    // ========================================

    @Transient
    public boolean isVencido() {

        return slaEnEjecucion()
                && fechaPausaSla == null
                && fechaLimite != null
                && !LocalDateTime.now().isBefore(fechaLimite);
    }
    // ========================================
    // REPORTE PRÓXIMO A VENCER
    // ========================================

    @Transient
    public boolean isPorVencer() {

        if (!slaEnEjecucion()
                || fechaPausaSla != null
                || fechaLimite == null) {

            return false;
        }

        LocalDateTime ahora = LocalDateTime.now();

        return !isVencido()
                && !ahora.plusHours(24).isBefore(fechaLimite);
    }
    // ========================================
    // NUEVO: INCUMPLIMIENTO DEL PLAZO
    // ========================================

    @Transient
    public boolean isIncumplimientoPlazo() {

        return slaEnEjecucion()
                && responsable != null
                && fechaPausaSla == null
                && fechaLimite != null
                && !LocalDateTime.now().isBefore(fechaLimite);
    }

    // ========================================
    // NUEVO: REPORTE REASIGNABLE
    // ========================================

    @Transient
    public boolean isReasignable() {

        return estado == Estado.NO_ATENDIDO;
    }

    // ========================================
    // REPORTES PENDIENTES DE ASIGNACIÓN
    // ========================================

    @Transient
    public boolean isPendienteDeAsignacion() {

        boolean estadoInicial =
            estado == Estado.REGISTRADO
            || estado == Estado.EN_REVISION;

        return estadoInicial
            && responsable == null
            && creadoEn != null;
    }

    // ========================================
    // ASIGNACIÓN ATRASADA
    // ========================================

    @Transient
    public boolean isSinAsignarAtrasado() {

        if (!isPendienteDeAsignacion()) {
            return false;
        }

        LocalDateTime limite =
            creadoEn.plusHours(
                HORAS_MAXIMAS_SIN_ASIGNAR
            );

        return !LocalDateTime.now().isBefore(limite);
    }

    // ========================================
    // ASIGNACIÓN PRÓXIMA A ATRASARSE
    // ========================================

    @Transient
    public boolean isSinAsignarPorVencer() {

        if (!isPendienteDeAsignacion()) {
            return false;
        }

        LocalDateTime ahora =
            LocalDateTime.now();

        LocalDateTime inicioAlerta =
            creadoEn.plusHours(
                HORAS_ALERTA_ASIGNACION
            );

        LocalDateTime limite =
            creadoEn.plusHours(
                HORAS_MAXIMAS_SIN_ASIGNAR
            );

        return !ahora.isBefore(inicioAlerta)
            && ahora.isBefore(limite);
    }
}
