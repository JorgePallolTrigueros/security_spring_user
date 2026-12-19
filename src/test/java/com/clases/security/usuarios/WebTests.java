package com.clases.security.usuarios;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

@SpringBootTest(webEnvironment = RANDOM_PORT, properties = "server.address=127.0.0.1")
@ActiveProfiles("demo")
@DirtiesContext
class WebTests {
    @LocalServerPort int puerto;
    @Autowired JdbcClient jdbc;

    private final HttpClient navegador = HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @AfterEach
    void cerrar() {
        navegador.close();
    }

    @Test
    void laRaizEntregaElDocumentoDeSala7ConPoliticaDeContenidoLocal() throws Exception {
        var respuesta = get("/");
        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/html");
        assertThat(respuesta.body()).contains("<title>Sala 7", "sala.css", "sala.js");
        assertThat(respuesta.headers().firstValue("Content-Security-Policy").orElseThrow())
                .contains("default-src 'none'", "script-src 'self'", "style-src 'self'", "img-src 'self'",
                        "connect-src 'self'", "base-uri 'none'", "form-action 'self'", "frame-ancestors 'none'")
                .doesNotContain("unsafe-inline", "unsafe-eval");
    }

    @ParameterizedTest
    @CsvSource({
            "/pelis-movie, /#cartelera",
            "/movieindex, /#cartelera",
            "/moviepaginada, /#cartelera",
            "/actorindex, /#reparto",
            "/movies/3/view, /#pelicula-3",
            "/actors/2/view, /#actor-2",
            "/login, /#acceso",
            "/registro, /#registro",
            "/sobrenosotros, /#sala",
            "/sobrenosotros1, /#sala"
    })
    void losEnlacesAntiguosLlevanALaSeccionCorrecta(String origen, String destino) throws Exception {
        var respuesta = get(origen);
        assertThat(respuesta.statusCode()).isEqualTo(302);
        String ubicacion = respuesta.headers().firstValue("Location").orElseThrow();
        assertThat(respuesta.uri().resolve(ubicacion)).isEqualTo(respuesta.uri().resolve(destino));
    }

    @Test
    void losGetAntiguosNoBorranDatosNiConUnaSesionAdministrativa() throws Exception {
        var rutas = List.of("/movies/1/borrar", "/galerias/1/borrar", "/users/2/borrar");
        var antes = registros();
        assertThat(antes).containsExactly(1, 1, 1);
        for (String ruta : rutas) assertThat(get(ruta).statusCode()).as(ruta).isEqualTo(401);
        assertThat(registros()).isEqualTo(antes);

        String token = JsonPath.read(get("/api/sesion").body(), "$.csrf");
        var login = peticion("/api/demo").header("X-CSRF-TOKEN", token)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("usuario=proyeccion")).build();
        assertThat(navegador.send(login, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
        assertThat(get("/api/usuarios").statusCode()).isEqualTo(200);
        for (String ruta : rutas) assertThat(get(ruta).statusCode()).as(ruta).isEqualTo(403);
        assertThat(registros()).isEqualTo(antes);
    }

    private List<Integer> registros() {
        return List.of(
                jdbc.sql("SELECT COUNT(*) FROM movie WHERE id = 1 AND active = TRUE").query(Integer.class).single(),
                jdbc.sql("SELECT COUNT(*) FROM gallery WHERE id = 1").query(Integer.class).single(),
                jdbc.sql("SELECT COUNT(*) FROM `user` WHERE id = 2 AND enabled = TRUE").query(Integer.class).single());
    }

    private HttpRequest.Builder peticion(String ruta) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta)).timeout(Duration.ofSeconds(5));
    }

    private HttpResponse<String> get(String ruta) throws Exception {
        return navegador.send(peticion(ruta).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
