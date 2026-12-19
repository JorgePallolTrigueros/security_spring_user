package com.clases.security.usuarios.catalogo;

import java.util.List;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@Transactional
class CatalogoTests {
    private static final String PELICULAS = "/api/peliculas";
    private static final String ACTORES = "/api/actores";
    private static final String CRITICA = PELICULAS + "/1/critica";
    private static final String OPINION = """
            {"nota":4,"texto":"La luz del puerto es inolvidable."}
            """;
    private static final String PELICULA = """
            {"titulo":"Luz de invierno","genero":"Drama","sinopsis":"La última nevada.",
             "imagen":"/arte/salitre.jpg","anio":2025,"duracion":93,"direccion":"Mara del Río",
             "activa":true,"reparto":[{"id":1,"personaje":"Alicia"}]}
            """;

    @Autowired MockMvc api;
    @Autowired JdbcClient db;

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder peticion, String datos) {
        return peticion.with(csrf()).contentType(APPLICATION_JSON).content(datos);
    }

    private long crear(String ruta, String datos) throws Exception {
        var respuesta = api.perform(json(post(ruta), datos)).andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(respuesta.getResponse().getContentAsString(), "$.id")).longValue();
    }

    @Test
    void lasFichasPublicasOcultanLasInactivasYLosDatosPrivados() throws Exception {
        db.sql("UPDATE movie SET active = FALSE WHERE id = 1").update();
        api.perform(get(PELICULAS)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == 1)]").isEmpty())
                .andExpect(jsonPath("$[0].reparto").isArray())
                .andExpect(jsonPath("$[0].galeria").isArray())
                .andExpect(jsonPath("$[0].criticas").isArray())
                .andExpect(content().string(not(containsString("\"correo\""))))
                .andExpect(content().string(not(containsString("\"password\""))));
        api.perform(get(PELICULAS).with(user("proyeccion").roles("ADMIN")))
                .andExpect(jsonPath("$[?(@.id == 1)].titulo").isNotEmpty());
        api.perform(get(ACTORES)).andExpect(status().isOk()).andExpect(jsonPath("$[0].nombre").isString());
    }

    @Test
    void laGestionExigePermisoDeAdministracionYCsrf() throws Exception {
        api.perform(json(put(CRITICA), OPINION)).andExpect(status().isUnauthorized());
        api.perform(json(post(PELICULAS), PELICULA).with(user("luna"))).andExpect(status().isForbidden());
        api.perform(delete(ACTORES + "/1").with(csrf()).with(user("luna"))).andExpect(status().isForbidden());
        api.perform(delete(PELICULAS + "/1").with(user("proyeccion").roles("ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "proyeccion", roles = "ADMIN")
    void crearYEditarRepartoMantieneLaIntegridadDeLasFichas() throws Exception {
        long actor = crear(ACTORES, "{\"nombre\":\"Luz D'Or\",\"imagen\":\"\"}");
        api.perform(json(put(ACTORES + "/" + actor), "{\"nombre\":\"Luz Alba\",\"biografia\":\"Debut\"}"))
                .andExpect(status().isNoContent());
        String datos = PELICULA.replace("\"id\":1", "\"id\":" + actor);
        long id = crear(PELICULAS, datos);
        api.perform(delete(ACTORES + "/" + actor).with(csrf())).andExpect(status().isConflict());
        api.perform(json(put(PELICULAS + "/" + id), datos.replace("Alicia", "Elena")))
                .andExpect(status().isNoContent());
        api.perform(get(PELICULAS)).andExpect(jsonPath("$[?(@.id == " + id + ")].reparto[0].personaje")
                .value(org.hamcrest.Matchers.contains("Elena")));
        api.perform(delete(PELICULAS + "/" + id).with(csrf())).andExpect(status().isNoContent());
        api.perform(delete(ACTORES + "/" + actor).with(csrf())).andExpect(status().isNoContent());
    }

    @Test
    @WithMockUser(username = "proyeccion", roles = "ADMIN")
    void rechazaRepartosInvalidosEImagenesExternasSinCambiarLaPelicula() throws Exception {
        for (String datos : List.of(
                PELICULA.replace("\"id\":1", "\"id\":999999"),
                PELICULA.replace("}]", "},{\"id\":1,\"personaje\":\"B\"}]"),
                PELICULA.replace("Alicia", " "),
                PELICULA.replace("2025", "1500"),
                PELICULA.replace("/arte/salitre.jpg", "https://example.org/poster.jpg"),
                PELICULA.replace("/arte/salitre.jpg", "/arte/no-existe.jpg"))) {
            api.perform(json(put(PELICULAS + "/1"), datos)).andExpect(status().isBadRequest());
        }
        assertThat(db.sql("SELECT name FROM movie WHERE id = 1").query(String.class).single()).isEqualTo("Salitre");
    }

    @Test
    @WithMockUser(username = "proyeccion", roles = "ADMIN")
    void unaFotoSoloSeBorraDentroDeSuPelicula() throws Exception {
        long pelicula = crear(PELICULAS, PELICULA);
        String ruta = PELICULAS + "/" + pelicula + "/galeria";
        String datos = "{\"url\":\"/arte/salitre.jpg\"}";
        long foto = crear(ruta, datos);
        api.perform(json(post(ruta), datos)).andExpect(status().isConflict());
        api.perform(delete(PELICULAS + "/1/galeria/" + foto).with(csrf())).andExpect(status().isNotFound());
        api.perform(delete(ruta + "/" + foto).with(csrf())).andExpect(status().isNoContent());
    }

    @Test
    @WithMockUser(username = "luna")
    void soloElAutorPuedeCambiarOBorrarSuCritica() throws Exception {
        api.perform(json(put(CRITICA), OPINION)).andExpect(status().isNoContent());
        api.perform(json(put(CRITICA), OPINION.replace("4", "5"))).andExpect(status().isNoContent());
        assertThat(db.sql("SELECT valoration FROM movie_user WHERE id_movie = 1 AND id_user = 2")
                .query(Integer.class).single()).isEqualTo(5);
        api.perform(json(put(CRITICA), OPINION).with(user("proyeccion").roles("ADMIN")))
                .andExpect(status().isNoContent());
        api.perform(delete(CRITICA).with(csrf())).andExpect(status().isNoContent());
        api.perform(delete(CRITICA).with(csrf())).andExpect(status().isNotFound());
        var autores = db.sql("SELECT id_user FROM movie_user WHERE id_movie = 1").query(Long.class).list();
        assertThat(autores).contains(1L).doesNotContain(2L);
    }

    @Test
    @WithMockUser(username = "luna")
    void lasCriticasRequierenNotaValidaTextoYUnaPeliculaVisible() throws Exception {
        for (String datos : List.of(OPINION.replace("4", "6"), OPINION.replace("4", "0"),
                OPINION.replace("4", "3.5"), OPINION.replace("}", ",\"usuario\":\"proyeccion\"}"),
                "{\"nota\":2,\"texto\":\" \"}", OPINION.replace("puerto", "x".repeat(1001)))) {
            api.perform(json(put(CRITICA), datos)).andExpect(status().isBadRequest());
        }
        db.sql("UPDATE movie SET active = FALSE WHERE id = 1").update();
        api.perform(json(put(CRITICA), OPINION)).andExpect(status().isNotFound());
    }
}
