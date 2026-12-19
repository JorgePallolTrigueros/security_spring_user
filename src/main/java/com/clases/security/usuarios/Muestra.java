package com.clases.security.usuarios;

import com.clases.security.usuarios.cuentas.ClavesDemo;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@Profile("!mysql")
class Muestra {
    record Actor(long id, String nombre, String biografia, String imagen) {}
    record Papel(long id, String nombre, String personaje) {}
    record Critica(String usuario, int nota, String texto) {}
    record Foto(long id, String url) {}
    record Pelicula(long id, String titulo, String genero, String sinopsis, String imagen,
                    int anio, int duracion, String direccion, boolean activa, List<Papel> reparto,
                    List<Foto> galeria, List<Critica> criticas) {}
    record Cartelera(List<Actor> actores, List<Pelicula> peliculas) {}

    @Bean(destroyMethod = "shutdown")
    EmbeddedDatabase demoDataSource() {
        return new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2)
                .setName("sala_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE")
                .addScript("classpath:sala.sql").build();
    }

    @Bean
    ApplicationRunner ejemplos(JdbcTemplate db, JsonMapper mapper, PasswordEncoder encoder, ClavesDemo claves) {
        return args -> {
            var datos = new ClassPathResource("cartelera.json").getContentAsByteArray();
            var cartelera = mapper.readValue(datos, Cartelera.class);
            for (String usuario : List.of("proyeccion", "luna")) {
                boolean admin = usuario.equals("proyeccion");
                db.update("INSERT INTO `user` (username,name,email,rol,password) VALUES (?,?,?,?,?)",
                        usuario, admin ? "Proyección" : "Luna", usuario + "@example.org",
                        admin ? "ADMIN" : "USER", encoder.encode(claves.obtener(usuario)));
            }
            for (Actor a : cartelera.actores()) {
                db.update("INSERT INTO actor (nombre,biography,image) VALUES (?,?,?)",
                        a.nombre(), a.biografia(), a.imagen());
            }
            for (Pelicula p : cartelera.peliculas()) {
                db.update("""
                        INSERT INTO movie (name,genre,description,image,anio,duracion,direccion,active)
                        VALUES (?,?,?,?,?,?,?,?)
                        """, p.titulo(),p.genero(),p.sinopsis(),p.imagen(),p.anio(),p.duracion(),p.direccion(),p.activa());
                for (Papel papel : p.reparto()) {
                    db.update("INSERT INTO movie_actor (id_movie,id_actor,actor_character) VALUES (?,?,?)",
                            p.id(), papel.id(), papel.personaje());
                }
                for (Foto foto : p.galeria()) {
                    db.update("INSERT INTO gallery (id_movie,url) VALUES (?,?)", p.id(), foto.url());
                }
                for (Critica c : p.criticas()) {
                    db.update("""
                            INSERT INTO movie_user (id_movie,id_user,valoration,critic)
                            SELECT ?,id,?,? FROM `user` WHERE username=?
                            """, p.id(), c.nota(), c.texto(), c.usuario());
                }
            }
        };
    }
}
