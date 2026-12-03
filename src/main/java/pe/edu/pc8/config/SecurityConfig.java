
package pe.edu.pc8.config;

import pe.edu.pc8.repository.UsuarioRepository;
import pe.edu.pc8.security.JwtService;
import pe.edu.pc8.security.JwtAuthenticationFilter;

import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.userdetails.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetailsService(UsuarioRepository repo) {

        return email -> repo.findByCorreoIgnoreCase(email)
            .map(u -> new org.springframework.security.core.userdetails.User(
                u.getCorreo(),
                u.getClaveHash(),
                u.isActivo(),
                true,
                true,
                true,
                List.of(
                    new SimpleGrantedAuthority(
                        "ROLE_" + u.getRol().name()
                    )
                )
            ))
            .orElseThrow(
                () -> new UsernameNotFoundException(
                    "No existe el usuario"
                )
            );
    }

    @Bean
    AuthenticationManager authenticationManager(
            AuthenticationConfiguration configuration)
            throws Exception {

        return configuration.getAuthenticationManager();
    }

    // ==========================================
    // API MOVIL: AUTENTICACION JWT
    // ==========================================

    @Bean
    @Order(1)
    SecurityFilterChain mobileApiFilterChain(
            HttpSecurity http,
            JwtService jwtService,
            UserDetailsService userDetailsService)
            throws Exception {

        http
            .securityMatcher("/api/movil/**")

            .csrf(AbstractHttpConfigurer::disable)

            .sessionManagement(session ->
                session.sessionCreationPolicy(
                    SessionCreationPolicy.STATELESS
                )
            )

            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)

            .authorizeHttpRequests(auth -> auth

                .requestMatchers(
                    HttpMethod.POST,
                    "/api/movil/auth/login"
                ).permitAll()

                .anyRequest().hasRole("CIUDADANO")
            )

            .exceptionHandling(ex -> ex

                .authenticationEntryPoint(
                    new HttpStatusEntryPoint(
                        HttpStatus.UNAUTHORIZED
                    )
                )

                .accessDeniedHandler(
                    (request, response, exception) ->
                        response.sendError(
                            HttpStatus.FORBIDDEN.value()
                        )
                )
            )

            .addFilterBefore(
                new JwtAuthenticationFilter(
                    jwtService,
                    userDetailsService
                ),
                UsernamePasswordAuthenticationFilter.class
            );

        return http.build();
    }

    // ==========================================
    // APLICACION WEB
    // ==========================================

    @Bean
    @Order(2)
    SecurityFilterChain webFilterChain(HttpSecurity http)
            throws Exception {

        http.authorizeHttpRequests(auth -> auth

            // =====================================
            // PAGINAS PUBLICAS
            // =====================================

            .requestMatchers(
                "/",
                "/login",
                "/registro",
                "/que-reportar",
                "/manual",
                "/invitado",
                "/soporte",
                "/accesibilidad",
                "/transparencia",
                "/transparencia/mapa-publico",
                "/css/**",
                "/js/**",
                "/img/**",
                "/favicon.ico",
                "/error"
            ).permitAll()

            // =====================================
            // MODO INVITADO
            // =====================================

            .requestMatchers(
                HttpMethod.GET,
                "/invitado/reportar",
                "/invitado/recibido",
                "/api/distritos/chorrillos",
                "/api/geocodificacion/inversa"
            ).permitAll()

            .requestMatchers(
                HttpMethod.POST,
                "/invitado/reportar"
            ).permitAll()

            // =====================================
            // DASHBOARD ADMINISTRATIVO
            // ADMIN Y SUPERVISOR
            // IMPORTANTE: ANTES DE /admin/**
            // =====================================

            .requestMatchers(
                "/admin/dashboard",
                "/admin/dashboard/**"
            ).hasAnyRole(
                    "ADMIN",
                    "SUPERVISOR",
                    "FUNCIONARIO"
            )

            // =====================================
            // RESTO DE ADMINISTRACION
            // EXCLUSIVO ADMIN
            // =====================================

            .requestMatchers(
                "/admin",
                "/admin/**"
            ).hasRole("ADMIN")

            // =====================================
            // GESTION MUNICIPAL
            // =====================================

            .requestMatchers(
                "/gestion",
                "/gestion/**"
            ).hasAnyRole(
                "FUNCIONARIO",
                "MANTENIMIENTO",
                "SUPERVISOR",
                "ADMIN"
            )

            // =====================================
            // NOTIFICACIONES
            // =====================================

            .requestMatchers(
                "/notificaciones",
                "/notificaciones/**"
            ).hasAnyRole(
                "CIUDADANO",
                "FUNCIONARIO",
                "MANTENIMIENTO",
                "SUPERVISOR",
                "ADMIN"
            )

            // =====================================
            // PREFERENCIAS DEL CIUDADANO
            // =====================================

            .requestMatchers(
                "/preferencias",
                "/preferencias/**"
            ).hasRole("CIUDADANO")

            // =====================================
            // CATEGORIAS PERSONALIZADAS
            // =====================================

            .requestMatchers(
                "/categorias/personalizadas",
                "/categorias/personalizadas/**"
            ).hasRole("CIUDADANO")

            // =====================================
            // REPORTES DEL CIUDADANO
            // =====================================

            .requestMatchers(
                "/mis-reportes",
                "/reportes/nuevo",
                "/reportes/*/confirmar"
            ).hasRole("CIUDADANO")

            // =====================================
            // RESTO DE RUTAS
            // =====================================

            .anyRequest().authenticated()
        );

        // ==========================================
        // INICIO DE SESION
        // ==========================================

        http.formLogin(form -> form

            .loginPage("/login")
            .loginProcessingUrl("/login")
            .usernameParameter("username")
            .passwordParameter("password")
            .defaultSuccessUrl("/inicio", true)
            .failureUrl("/login?error")
            .permitAll()
        );

        // ==========================================
        // CIERRE DE SESION
        // ==========================================

        http.exceptionHandling(ex -> ex
            .accessDeniedHandler((request, response, exception) -> {

                boolean loginPost =
                    "POST".equalsIgnoreCase(request.getMethod())
                    && "/login".equals(request.getServletPath());

                if (loginPost && exception instanceof
                        org.springframework.security.web.csrf.CsrfException) {

                    response.sendRedirect(
                        request.getContextPath() + "/login?sesion"
                    );
                    return;
                }

                response.sendError(403);
            })
        );

        http.logout(logout -> logout

            .logoutUrl("/logout")
            .logoutSuccessUrl("/?salir")
            .permitAll()
        );

        return http.build();
    }
}
