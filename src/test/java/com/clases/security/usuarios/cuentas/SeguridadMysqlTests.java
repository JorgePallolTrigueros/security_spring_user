package com.clases.security.usuarios.cuentas;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:privada;MODE=MySQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=test",
        "spring.datasource.password="
})
@ActiveProfiles("mysql")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class SeguridadMysqlTests {
    @Autowired MockMvc web;

    @Test
    void elPerfilPrivadoNoOfreceElAtajoDeLaDemo() throws Exception {
        web.perform(get("/api/sesion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.demo").value(false))
                .andExpect(jsonPath("$.usuario").isEmpty());
        web.perform(post("/api/demo").param("usuario", "proyeccion").with(csrf()))
                .andExpect(status().isUnauthorized());
        web.perform(post("/api/demo").param("usuario", "proyeccion").with(csrf()).with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden());
    }
}
