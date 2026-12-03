
package pe.edu.pc8.repository;

import pe.edu.pc8.model.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HistorialRepository
        extends JpaRepository<HistorialReporte, Long> {

    // ==========================================
    // HISTORIAL DE UN REPORTE
    // ==========================================

    List<HistorialReporte> findByReporteOrderByFechaDesc(
            Reporte reporte
    );

    // ==========================================
    // HISTORIAL GENERAL
    // ==========================================

    List<HistorialReporte> findByEstado(
            Estado estado
    );

    List<HistorialReporte> findAllByOrderByFechaAsc();

    List<HistorialReporte> findByEstadoOrderByFechaDesc(
            Estado estado
    );

    // ==========================================
    // HISTORIAL COMPLETO POR FUNCIONARIO
    // ==========================================

    List<HistorialReporte> findByResponsableUsuarioIdOrderByFechaDesc(
            Long responsableUsuarioId
    );

    // ==========================================
    // EVENTOS POR FUNCIONARIO Y ESTADO
    // ==========================================

    long countByResponsableUsuarioIdAndEstado(
            Long responsableUsuarioId,
            Estado estado
    );

    List<HistorialReporte>
    findByResponsableUsuarioIdAndEstadoOrderByFechaDesc(
            Long responsableUsuarioId,
            Estado estado
    );

    // ==========================================
    // CONTAR REPORTES UNICOS POR FUNCIONARIO
    // ==========================================

    @Query("""
        SELECT COUNT(DISTINCT h.reporte.id)
        FROM HistorialReporte h
        WHERE h.responsableUsuarioId = :responsableId
          AND h.estado = :estado
        """)
    long contarReportesUnicosPorResponsableYEstado(
            @Param("responsableId") Long responsableId,
            @Param("estado") Estado estado
    );

    // ==========================================
    // HISTORIAL POR AUTOR DE LA ACCION
    // ==========================================

    List<HistorialReporte> findByActorUsuarioIdOrderByFechaDesc(
            Long actorUsuarioId
    );

}
