package com.clases.security.usuarios.cuentas;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Transactional
class CuentasTests {
    private static final String ALTA = """
            {"usuario":"Cinefila","nombre":"Luz","correo":"cinefila@example.invalid","clave":"%s"}
            """;
    private static final String ADMIN = "{\"activo\":true,\"admin\":true}";
    private static final String USER = "{\"activo\":true,\"admin\":false}";

    @Autowired MockMvc web;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder codificador;

    @Test
    void sesionAnonimaCsrfYPermisos() throws Exception {
        web.perform(get("/api/sesion"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demo").value(true))
                .andExpect(jsonPath("$.admin").value(false))
                .andExpect(jsonPath("$.usuario").isEmpty())
                .andExpect(jsonPath("$.csrf").isNotEmpty())
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Content-Security-Policy", not(containsString("unsafe-inline"))));
        web.perform(get("/api/perfil")).andExpect(status().isUnauthorized());
        web.perform(get("/api/usuarios")).andExpect(status().isUnauthorized());
        for (String ruta : new String[]{"/api/login", "/api/demo", "/api/registro", "/api/logout"}) {
            web.perform(post(ruta)).andExpect(status().isForbidden());
        }
        web.perform(post("/api/demo").param("usuario", "desconocido").with(csrf()))
                .andExpect(status().isUnauthorized()).andExpect(unauthenticated());
    }

    @Test
    void demoRotaLaSesionYExigeUnTokenNuevoParaCerrar() throws Exception {
        var sesion = new MockHttpSession();
        String idInicial = sesion.getId();
        String token = token(sesion);
        web.perform(post("/api/demo").session(sesion).param("usuario", "proyeccion").header("X-CSRF-TOKEN", token)
                        .with(request -> {
                            // MockMvc asocia la sesión, pero el navegador también envía su identificador.
                            request.setRequestedSessionId(idInicial);
                            return request;
                        }))
                .andExpect(status().isNoContent()).andExpect(authenticated().withRoles("ADMIN"));
        assertThat(sesion.getId()).isNotEqualTo(idInicial);
        web.perform(get("/api/sesion").session(sesion))
                .andExpect(jsonPath("$.usuario").value("proyeccion"))
                .andExpect(jsonPath("$.admin").value(true));
        web.perform(post("/api/logout").session(sesion).header("X-CSRF-TOKEN", token))
                .andExpect(status().isForbidden());
        web.perform(post("/api/logout").session(sesion).header("X-CSRF-TOKEN", token(sesion)))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("SALA7SESSION", 0));
        assertThat(sesion.isInvalid()).isTrue();
    }

    @Test
    void elRegistroSoloCreaUsuariosOrdinariosConClaveCodificada() throws Exception {
        var clave = UUID.randomUUID().toString();
        String datos = ALTA.formatted(clave);
        web.perform(post("/api/registro").with(csrf()).contentType(APPLICATION_JSON)
                        .content(datos.replace("}", ",\"admin\":true}")))
                .andExpect(status().isBadRequest());
        web.perform(post("/api/registro").with(csrf()).contentType(APPLICATION_JSON).content(ALTA.formatted("x")))
                .andExpect(status().isBadRequest());
        web.perform(post("/api/registro").with(csrf()).contentType(APPLICATION_JSON).content(datos))
                .andExpect(status().isCreated()).andExpect(unauthenticated());
        web.perform(post("/api/registro").with(csrf()).contentType(APPLICATION_JSON).content(datos))
                .andExpect(status().isConflict()).andExpect(content().string(not(containsString("@"))));
        var hash = jdbc.sql("SELECT password FROM `user` WHERE username = 'cinefila'").query(String.class).single();
        assertThat(codificador.matches(clave, hash)).isTrue();
        assertThat(codificador.encode(clave).equals(hash)).isFalse();

        var sesion = entrar(clave);
        web.perform(get("/api/usuarios").session(sesion)).andExpect(status().isForbidden());
        web.perform(put("/api/usuarios/1").session(sesion).with(csrf()).contentType(APPLICATION_JSON).content(ADMIN))
                .andExpect(status().isForbidden());
        web.perform(delete("/api/usuarios/1").session(sesion).with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    void soloElTitularPuedeCambiarSuPerfilYLaNuevaClaveRevocaLasOtrasSesiones() throws Exception {
        var clave = UUID.randomUUID().toString();
        var nueva = UUID.randomUUID().toString();
        web.perform(post("/api/registro").with(csrf()).contentType(APPLICATION_JSON).content(ALTA.formatted(clave)))
                .andExpect(status().isCreated());
        var sesion = entrar(clave);
        var anterior = entrar(clave);
        String perfil = """
                {"nombre":"Luz Prado","correo":"cinefila@example.invalid","direccion":"Plaza de la Luna"}
                """;
        web.perform(put("/api/perfil").session(sesion).with(csrf()).contentType(APPLICATION_JSON)
                        .content(perfil.replace("}", ",\"usuario\":\"luna\"}")))
                .andExpect(status().isBadRequest());
        web.perform(put("/api/perfil").session(sesion).with(csrf()).contentType(APPLICATION_JSON).content(perfil))
                .andExpect(status().isOk()).andExpect(jsonPath("$.direccion").value("Plaza de la Luna"));
        web.perform(get("/api/perfil").session(sesion))
                .andExpect(jsonPath("$.nombre").value("Luz Prado"))
                .andExpect(jsonPath("$.direccion").value("Plaza de la Luna"))
                .andExpect(jsonPath("$.clave").doesNotExist()).andExpect(jsonPath("$.password").doesNotExist());
        web.perform(put("/api/perfil").session(sesion).with(csrf()).contentType(APPLICATION_JSON)
                        .content(perfil.replace("cinefila@", "luz@")))
                .andExpect(status().isForbidden());
        String cambio = """
                {"nombre":"Luz","correo":"luz@example.invalid","direccion":"","actual":"%s","clave":"%s"}
                """;
        web.perform(put("/api/perfil").session(sesion).with(csrf()).contentType(APPLICATION_JSON)
                        .content(cambio.formatted(clave, nueva)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.direccion").value(""));
        web.perform(get("/api/perfil").session(sesion))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correo").value("luz@example.invalid"));
        web.perform(get("/api/perfil").session(anterior)).andExpect(status().isUnauthorized());
        web.perform(post("/api/login").with(csrf()).param("username", "cinefila").param("password", clave))
                .andExpect(status().isUnauthorized()).andExpect(unauthenticated());
        entrar(nueva);
    }

    @Test
    @WithMockUser(username = "proyeccion", roles = "ADMIN")
    void administracionSinDatosPrivadosProtegeAlUltimoAdministrador() throws Exception {
        web.perform(get("/api/usuarios")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].usuario").value("proyeccion"))
                .andExpect(jsonPath("$[0].admin").value(true))
                .andExpect(jsonPath("$[0].correo").doesNotExist())
                .andExpect(jsonPath("$[0].direccion").doesNotExist())
                .andExpect(jsonPath("$[0].password").doesNotExist());
        for (String estado : new String[]{USER, "{\"activo\":false,\"admin\":true}"}) {
            web.perform(put("/api/usuarios/1").with(csrf()).contentType(APPLICATION_JSON).content(estado))
                    .andExpect(status().isConflict());
        }
        web.perform(delete("/api/usuarios/1").with(csrf())).andExpect(status().isConflict());
        web.perform(put("/api/usuarios/2").with(csrf()).contentType(APPLICATION_JSON).content(ADMIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.admin").value(true));
        web.perform(delete("/api/usuarios/1").with(csrf())).andExpect(status().isNoContent());
        web.perform(delete("/api/usuarios/2").with(csrf())).andExpect(status().isConflict());
    }

    @Test
    void desactivarRevocaLaSesionEBloqueaElAccesoDemo() throws Exception {
        var sesion = new MockHttpSession();
        web.perform(post("/api/demo").session(sesion).param("usuario", "luna").with(csrf()))
                .andExpect(status().isNoContent()).andExpect(authenticated().withRoles("USER"));
        var admin = new MockHttpSession();
        web.perform(post("/api/demo").session(admin).param("usuario", "proyeccion").with(csrf()))
                .andExpect(status().isNoContent());
        web.perform(put("/api/usuarios/2").session(admin).with(csrf()).contentType(APPLICATION_JSON)
                        .content("{\"activo\":false,\"admin\":false}"))
                .andExpect(status().isOk());
        web.perform(get("/api/perfil").session(sesion)).andExpect(status().isUnauthorized());
        web.perform(post("/api/demo").param("usuario", "luna").with(csrf())).andExpect(status().isUnauthorized());
    }

    private MockHttpSession entrar(String clave) throws Exception {
        var sesion = new MockHttpSession();
        web.perform(post("/api/login").session(sesion).param("username", "cinefila")
                        .param("password", clave).header("X-CSRF-TOKEN", token(sesion)))
                .andExpect(status().isNoContent()).andExpect(authenticated().withRoles("USER"));
        return sesion;
    }

    private String token(MockHttpSession sesion) throws Exception {
        var respuesta = web.perform(get("/api/sesion").session(sesion)).andExpect(status().isOk()).andReturn();
        return JsonPath.read(respuesta.getResponse().getContentAsString(), "$.csrf");
    }
}
