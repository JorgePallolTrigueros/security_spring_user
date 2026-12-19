package com.clases.security.usuarios.cuentas;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import static jakarta.servlet.DispatcherType.ERROR;
import static jakarta.servlet.DispatcherType.FORWARD;
import static org.springframework.http.HttpMethod.*;
import static org.springframework.security.crypto.password.Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256;
import static org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.pathPattern;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class Seguridad {
    @Bean
    PasswordEncoder codificador() {
        return new Pbkdf2PasswordEncoder("", 16, 600_000, PBKDF2WithHmacSHA256);
    }

    @Bean
    SecurityFilterChain reglas(HttpSecurity http, AuthenticationConfiguration config, Cuentas cuentas,
                               ObjectProvider<ClavesDemo> demo,
                               @Value("${server.servlet.session.cookie.name:SALA7SESSION}") String cookie) throws Exception {
        var csrf = new HttpSessionCsrfTokenRepository();
        var login = acceso(config.getAuthenticationManager(), csrf, demo.getIfAvailable());
        http.csrf(c -> c.csrfTokenRepository(csrf))
                .requestCache(c -> c.disable())
                .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(
                        "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; "
                        + "connect-src 'self'; base-uri 'none'; object-src 'none'; form-action 'self'; frame-ancestors 'none'")))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> error(res, 401, "Inicia sesión para continuar."))
                        .accessDeniedHandler((req, res, ex) -> error(res, 403, "Acceso denegado.")))
                .authorizeHttpRequests(a -> a
                        .dispatcherTypeMatchers(ERROR, FORWARD).permitAll()
                        .requestMatchers(GET, "/", "/index.html", "/sala.css", "/sala.js", "/gestion.js",
                                "/datos.js", "/arte/*.jpg", "/arte/*.svg", "/api/peliculas", "/api/actores",
                                "/api/imagenes/{id}", "/api/sesion").permitAll()
                        .requestMatchers(GET, "/movieindex", "/pelis-movie", "/moviepaginada", "/actorindex", "/login",
                                "/registro", "/movies/{id}/view", "/actors/{id}/view", "/sobrenosotros",
                                "/sobrenosotros1").permitAll()
                        .requestMatchers(POST, "/api/registro").permitAll()
                        .requestMatchers(GET, "/api/perfil").authenticated()
                        .requestMatchers(PUT, "/api/perfil", "/api/peliculas/{id}/critica").authenticated()
                        .requestMatchers(DELETE, "/api/peliculas/{id}/critica").authenticated()
                        .requestMatchers("/api/usuarios/**", "/api/peliculas/**", "/api/actores/**",
                                "/api/imagenes/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .addFilterBefore(verificarSesion(cuentas), CsrfFilter.class)
                .addFilterAt(login, UsernamePasswordAuthenticationFilter.class)
                .logout(l -> l.logoutUrl("/api/logout").deleteCookies(cookie)
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)));
        return http.build();
    }

    // Los dos accesos pasan por el mismo proveedor, rotan la sesión y renuevan el token CSRF.
    private UsernamePasswordAuthenticationFilter acceso(AuthenticationManager manager,
                                                       HttpSessionCsrfTokenRepository csrf, ClavesDemo claves) {
        var normal = pathPattern(POST, "/api/login");
        var demo = pathPattern(POST, "/api/demo");
        var filtro = new UsernamePasswordAuthenticationFilter(manager) {
            @Override
            protected String obtainUsername(HttpServletRequest request) {
                return demo.matches(request) ? request.getParameter("usuario") : super.obtainUsername(request);
            }

            @Override
            protected String obtainPassword(HttpServletRequest request) {
                String clave = demo.matches(request) ? claves.obtener(obtainUsername(request)) : super.obtainPassword(request);
                if (clave == null || clave.length() > 128 || request.getQueryString() != null) {
                    throw new BadCredentialsException("Credenciales no válidas.");
                }
                return clave;
            }
        };
        filtro.setRequiresAuthenticationRequestMatcher(req -> normal.matches(req) || claves != null && demo.matches(req));
        filtro.setSecurityContextRepository(new HttpSessionSecurityContextRepository());
        filtro.setSessionAuthenticationStrategy(new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrf))));
        filtro.setAuthenticationSuccessHandler((req, res, auth) -> res.setStatus(204));
        filtro.setAuthenticationFailureHandler((req, res, ex) -> error(res, 401, "Usuario o clave incorrectos."));
        return filtro;
    }

    // Una baja, un cambio de rol o una nueva contraseña anulan las sesiones anteriores.
    private OncePerRequestFilter verificarSesion(Cuentas cuentas) {
        var api = pathPattern("/api/**");
        return new OncePerRequestFilter() {
            @Override
            protected boolean shouldNotFilter(HttpServletRequest request) {
                return !api.matches(request);
            }

            @Override
            protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                    throws ServletException, IOException {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getPrincipal() instanceof UsuarioSesion u && !cuentas.vigente(u)) {
                    new SecurityContextLogoutHandler().logout(req, res, auth);
                }
                chain.doFilter(req, res);
            }
        };
    }

    private static void error(HttpServletResponse respuesta, int estado, String mensaje) throws IOException {
        respuesta.setStatus(estado);
        respuesta.setContentType("application/json;charset=UTF-8");
        respuesta.getWriter().write("{\"error\":\"" + mensaje + "\"}");
    }
}
