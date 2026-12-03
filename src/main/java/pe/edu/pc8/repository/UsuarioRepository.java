
package pe.edu.pc8.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.edu.pc8.model.Usuario;
import pe.edu.pc8.model.Rol;

public interface UsuarioRepository
        extends JpaRepository<Usuario, Long> {

    // ==========================================
    // MÉTODOS EXISTENTES
    // ==========================================

    Optional<Usuario> findByCorreoIgnoreCase(
        String correo
    );

    boolean existsByCorreoIgnoreCase(
        String correo
    );

    boolean existsByDni(
        String dni
    );

    long countByRolAndActivoTrue(
        Rol rol
    );

    boolean existsByRol(
        Rol rol
    );

    // ==========================================
    // NUEVO: CONSULTAS DE PERSONAL POR ROL
    // ==========================================

    List<Usuario> findByRolOrderByNombreAsc(
        Rol rol
    );

    List<Usuario> findByRolAndActivoTrueOrderByNombreAsc(
        Rol rol
    );

    List<Usuario> findByRolInOrderByNombreAsc(
        List<Rol> roles
    );

    List<Usuario> findByRolInAndActivoTrueOrderByNombreAsc(
        List<Rol> roles
    );

    long countByRolInAndActivoTrue(
        List<Rol> roles
    );

    // ==========================================
    // NUEVO: PERSONAL OPERATIVO ACTIVO
    // ==========================================

    @Query("""
        SELECT u
        FROM Usuario u
        WHERE u.activo = true
          AND u.rol IN :roles
        ORDER BY u.nombre ASC
        """)
    List<Usuario> findPersonalOperativoActivo(
        @Param("roles") List<Rol> roles
    );

    // ==========================================
    // NUEVO: PERSONAL CON CAPACIDAD HABILITADA
    // ==========================================

    @Query("""
        SELECT u
        FROM Usuario u
        WHERE u.activo = true
          AND u.rol IN :roles
          AND u.capacidadDiaria > 0
        ORDER BY u.nombre ASC
        """)
    List<Usuario> findPersonalConCapacidad(
        @Param("roles") List<Rol> roles
    );

    // ==========================================
    // NUEVO: CAPACIDAD OPERATIVA TOTAL
    // ==========================================

    @Query("""
        SELECT COALESCE(SUM(u.capacidadDiaria), 0)
        FROM Usuario u
        WHERE u.activo = true
          AND u.rol IN :roles
        """)
    long calcularCapacidadOperativaTotal(
        @Param("roles") List<Rol> roles
    );

    // ==========================================
    // NUEVO: PERSONAL SIN CAPACIDAD OPERATIVA
    // ==========================================

    @Query("""
        SELECT u
        FROM Usuario u
        WHERE u.activo = true
          AND u.rol IN :roles
          AND u.capacidadDiaria = 0
        ORDER BY u.nombre ASC
        """)
    List<Usuario> findPersonalSinCapacidad(
        @Param("roles") List<Rol> roles
    );

}
