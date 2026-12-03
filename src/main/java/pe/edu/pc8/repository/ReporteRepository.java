
package pe.edu.pc8.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.edu.pc8.model.Categoria;
import pe.edu.pc8.model.Estado;
import pe.edu.pc8.model.Reporte;
import pe.edu.pc8.model.Usuario;

public interface ReporteRepository
        extends JpaRepository<Reporte, Long> {

    // ==========================================
    // MÉTODOS EXISTENTES
    // ==========================================

    List<Reporte> findByCiudadanoOrderByCreadoEnDesc(
        Usuario ciudadano
    );

    List<Reporte> findAllByOrderByCreadoEnDesc();

    long countByEstado(Estado estado);

    long countByCategoria(Categoria categoria);

    // ==========================================
    // PREVENCIÓN DE REPORTES EXCESIVOS
    // ==========================================

    long countByCiudadanoAndCreadoEnGreaterThanEqual(
        Usuario ciudadano,
        LocalDateTime desde
    );

    // ==========================================
    // COORDENADAS DEL MAPA PÚBLICO
    // ==========================================

    @Query("select r.latitud, r.longitud from Reporte r " +
           "where r.latitud is not null " +
           "and r.longitud is not null")
    List<Object[]> findCoordenadasMapaPublico();

    // ==========================================
    // NUEVO: CONSULTAS POR ESTADO
    // ==========================================

    List<Reporte> findByEstadoOrderByCreadoEnDesc(
        Estado estado
    );

    List<Reporte> findByEstadoInOrderByCreadoEnDesc(
        List<Estado> estados
    );

    long countByEstadoIn(
        List<Estado> estados
    );

    // ==========================================
    // NUEVO: REPORTES POR FUNCIONARIO
    // ==========================================

    List<Reporte> findByResponsableOrderByCreadoEnDesc(
        Usuario responsable
    );

    long countByResponsable(
        Usuario responsable
    );

    long countByResponsableAndEstado(
        Usuario responsable,
        Estado estado
    );

    List<Reporte>
        findByResponsableAndEstadoOrderByCreadoEnDesc(
            Usuario responsable,
            Estado estado
        );

    long countByResponsableAndEstadoIn(
        Usuario responsable,
        List<Estado> estados
    );

    // ==========================================
    // NUEVO: REPORTES CON PLAZO INCUMPLIDO
    // ==========================================

    @Query("""
        SELECT r
        FROM Reporte r
        WHERE r.responsable IS NOT NULL
          AND r.fechaLimite IS NOT NULL
          AND r.fechaLimite <= :ahora
          AND r.estado IN :estados
        ORDER BY r.fechaLimite ASC
        """)
    List<Reporte> findReportesConPlazoIncumplido(
        @Param("ahora") LocalDateTime ahora,
        @Param("estados") List<Estado> estados
    );

    // ==========================================
    // NUEVO: REPORTES SIN RESPONSABLE
    // ==========================================

    long countByResponsableIsNullAndEstadoIn(
        List<Estado> estados
    );

    List<Reporte>
        findByResponsableIsNullAndEstadoInOrderByCreadoEnAsc(
            List<Estado> estados
        );

    // ==========================================
    // NUEVO: DEMANDA POR PERIODO
    // ==========================================

    long countByCreadoEnGreaterThanEqualAndCreadoEnLessThan(
        LocalDateTime desde,
        LocalDateTime hasta
    );

    // ==========================================
    // NUEVO: REPORTES ACTIVOS POR FUNCIONARIO
    // ==========================================

    @Query("""
        SELECT r
        FROM Reporte r
        WHERE r.responsable = :responsable
          AND r.estado IN :estados
        ORDER BY r.creadoEn ASC
        """)
    List<Reporte> findReportesActivosPorFuncionario(
        @Param("responsable") Usuario responsable,
        @Param("estados") List<Estado> estados
    );

}
