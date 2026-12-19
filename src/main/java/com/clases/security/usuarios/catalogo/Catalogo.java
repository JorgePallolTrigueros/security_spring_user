package com.clases.security.usuarios.catalogo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.clases.security.usuarios.imagenes.Imagenes;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
public class Catalogo {
    private final JdbcClient db;
    private final Imagenes imagenes;

    public Catalogo(JdbcClient db, Imagenes imagenes) {
        this.db = db;
        this.imagenes = imagenes;
    }

    public record Ficha(long id, String titulo, String genero, String sinopsis, String imagen,
                        int anio, int duracion, String direccion, boolean activa,
                        List<Reparto> reparto, List<Foto> galeria, List<Resena> criticas) {}
    public record Reparto(long id, String nombre, String personaje) {}
    public record Foto(long id, String url) {}
    public record Resena(String usuario, int nota, String texto) {}
    public record Interprete(long id, String nombre, String biografia, String imagen) {}

    @Transactional(readOnly = true)
    public List<Ficha> peliculas(boolean admin) {
        var fichas = new LinkedHashMap<Long, Ficha>();
        db.sql("""
                SELECT id, name, genre, description, image, anio, duracion, direccion, active
                FROM movie WHERE active = TRUE OR ? = TRUE ORDER BY id
                """).param(admin).query((RowCallbackHandler) rs -> {
            long id = rs.getLong("id");
            fichas.put(id, new Ficha(id, rs.getString("name"), rs.getString("genre"),
                    rs.getString("description"), local(rs.getString("image")), rs.getInt("anio"),
                    rs.getInt("duracion"), rs.getString("direccion"), rs.getBoolean("active"),
                    new ArrayList<>(), new ArrayList<>(), new ArrayList<>()));
        });
        if (fichas.isEmpty()) return List.of();

        // Una consulta por relación evita repetir películas o consultar cada ficha por separado.
        db.sql("""
                SELECT ma.id_movie, a.id, a.nombre, ma.actor_character
                FROM movie_actor ma JOIN actor a ON a.id = ma.id_actor
                WHERE ma.id_movie IN (:ids) ORDER BY ma.id_movie, ma.id_actor
                """).param("ids", fichas.keySet()).query((RowCallbackHandler) rs ->
                fichas.get(rs.getLong("id_movie")).reparto().add(new Reparto(
                        rs.getLong("id"), rs.getString("nombre"), rs.getString("actor_character"))));

        db.sql("SELECT id_movie, id, url FROM gallery WHERE id_movie IN (:ids) ORDER BY id")
                .param("ids", fichas.keySet()).query((RowCallbackHandler) rs -> {
                    String url = local(rs.getString("url"));
                    if (!url.isEmpty()) {
                        fichas.get(rs.getLong("id_movie")).galeria().add(new Foto(rs.getLong("id"), url));
                    }
                });

        db.sql("""
                SELECT mu.id_movie, u.username, mu.valoration, mu.critic
                FROM movie_user mu JOIN `user` u ON u.id = mu.id_user
                WHERE mu.id_movie IN (:ids) ORDER BY mu.view_date DESC, mu.id_user
                """).param("ids", fichas.keySet()).query((RowCallbackHandler) rs ->
                fichas.get(rs.getLong("id_movie")).criticas().add(new Resena(
                        rs.getString("username"), rs.getInt("valoration"), rs.getString("critic"))));
        return List.copyOf(fichas.values());
    }

    @Transactional(readOnly = true)
    public List<Interprete> actores() {
        return db.sql("SELECT id, nombre, biography, image FROM actor ORDER BY nombre, id")
                .query((rs, i) -> new Interprete(rs.getLong("id"), rs.getString("nombre"),
                        rs.getString("biography"), local(rs.getString("image")))).list();
    }

    private String local(String url) {
        return url != null && imagenes.esLocal(url) ? url : "";
    }

    private void validarImagen(String url) {
        if (!imagenes.valida(url)) throw new ResponseStatusException(BAD_REQUEST, "Imagen local no disponible");
    }

    private long insertar(JdbcClient.StatementSpec sentencia) {
        var claves = new GeneratedKeyHolder();
        sentencia.update(claves, "id");
        return Objects.requireNonNull(claves.getKey()).longValue();
    }

    private static void exigir(boolean existe) {
        if (!existe) throw new ResponseStatusException(NOT_FOUND, "Registro no encontrado");
    }

    private boolean bloquearPelicula(long id) {
        return db.sql("SELECT active FROM movie WHERE id = ? FOR UPDATE").param(id)
                .query(Boolean.class).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Película no encontrada"));
    }

    public long guardarPelicula(Long id, CatalogoController.Pelicula datos) {
        validarImagen(datos.imagen());
        if (id != null) bloquearPelicula(id);
        Map<Long, String> reparto = validarReparto(datos.reparto());
        Object[] valores = {datos.titulo().strip(), datos.genero().strip(), datos.sinopsis().strip(),
                datos.imagen(), datos.anio(), datos.duracion(), datos.direccion().strip(), datos.activa()};
        if (id == null) {
            id = insertar(db.sql("""
                    INSERT INTO movie (name, genre, description, image, anio, duracion, direccion, active)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """).params(valores));
        } else {
            db.sql("""
                    UPDATE movie SET name = ?, genre = ?, description = ?, image = ?,
                        anio = ?, duracion = ?, direccion = ?, active = ? WHERE id = ?
                    """).params(valores).param(id).update();
        }
        if (reparto != null) actualizarReparto(id, reparto);
        return id;
    }

    private Map<Long, String> validarReparto(List<CatalogoController.Papel> papeles) {
        if (papeles == null) return null;
        var reparto = new LinkedHashMap<Long, String>();
        for (var papel : papeles) {
            if (reparto.put(papel.id(), papel.personaje().strip()) != null) {
                throw new ResponseStatusException(BAD_REQUEST, "Un intérprete figura dos veces en el reparto");
            }
        }
        if (!reparto.isEmpty()) {
            var ids = db.sql("SELECT id FROM actor WHERE id IN (:ids) ORDER BY id FOR UPDATE")
                    .param("ids", reparto.keySet()).query(Long.class).list();
            if (ids.size() != reparto.size()) throw new ResponseStatusException(BAD_REQUEST, "Intérprete inexistente");
        }
        return reparto;
    }

    private void actualizarReparto(long pelicula, Map<Long, String> reparto) {
        var anteriores = db.sql("SELECT id_actor FROM movie_actor WHERE id_movie = ?")
                .param(pelicula).query(Long.class).list();
        for (long actor : anteriores) {
            if (!reparto.containsKey(actor)) {
                db.sql("DELETE FROM movie_actor WHERE id_movie = ? AND id_actor = ?").params(pelicula, actor).update();
            }
        }
        reparto.forEach((actor, personaje) -> {
            if (anteriores.contains(actor)) {
                db.sql("UPDATE movie_actor SET actor_character = ? WHERE id_movie = ? AND id_actor = ?")
                        .params(personaje, pelicula, actor).update();
            } else {
                db.sql("""
                        INSERT INTO movie_actor (id_movie, id_actor, actor_character, participation)
                        VALUES (?, ?, ?, CURRENT_DATE)
                        """).params(pelicula, actor, personaje).update();
            }
        });
    }

    public void borrarPelicula(long id) {
        exigir(db.sql("DELETE FROM movie WHERE id = ?").param(id).update() == 1);
    }

    public long guardarActor(Long id, CatalogoController.Actor datos) {
        String imagen = datos.imagen() == null ? "" : datos.imagen().strip();
        if (!imagen.isEmpty()) validarImagen(imagen);
        String bio = datos.biografia() == null ? "" : datos.biografia().strip();
        String nombre = datos.nombre().strip();
        if (id == null) {
            return insertar(db.sql("INSERT INTO actor (nombre, biography, image) VALUES (?, ?, ?)")
                    .params(nombre, bio, imagen));
        }
        exigir(db.sql("UPDATE actor SET nombre = ?, biography = ?, image = ? WHERE id = ?")
                .params(nombre, bio, imagen, id).update() == 1);
        return id;
    }

    public void borrarActor(long id) {
        exigir(db.sql("SELECT id FROM actor WHERE id = ? FOR UPDATE").param(id).query(Long.class).optional().isPresent());
        if (db.sql("SELECT COUNT(*) FROM movie_actor WHERE id_actor = ?").param(id).query(Long.class).single() > 0) {
            throw new ResponseStatusException(CONFLICT, "Retira al intérprete de sus películas antes de borrarlo");
        }
        db.sql("DELETE FROM actor WHERE id = ?").param(id).update();
    }

    public long agregarFoto(long pelicula, String url) {
        validarImagen(url);
        bloquearPelicula(pelicula);
        List<String> fotos = db.sql("SELECT url FROM gallery WHERE id_movie = ?").param(pelicula).query(String.class).list();
        if (fotos.contains(url)) throw new ResponseStatusException(CONFLICT, "La foto ya está en la galería");
        if (fotos.size() >= 24) throw new ResponseStatusException(CONFLICT, "La galería admite hasta 24 fotos");
        return insertar(db.sql("INSERT INTO gallery (id_movie, url) VALUES (?, ?)").params(pelicula, url));
    }

    public void borrarFoto(long pelicula, long foto) {
        exigir(db.sql("DELETE FROM gallery WHERE id_movie = ? AND id = ?").params(pelicula, foto).update() == 1);
    }

    private long autor(String usuario) {
        return db.sql("SELECT id FROM `user` WHERE username = ?").param(usuario).query(Long.class).optional()
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "Sesión no válida"));
    }

    public void guardarCritica(long pelicula, String usuario, CatalogoController.Critica datos) {
        // El bloqueo serializa las altas simultáneas. El autor solo procede de la sesión.
        exigir(bloquearPelicula(pelicula));
        long id = autor(usuario);
        boolean existe = db.sql("SELECT id_user FROM movie_user WHERE id_movie = ? AND id_user = ?")
                .params(pelicula, id).query(Long.class).optional().isPresent();
        if (existe) {
            db.sql("UPDATE movie_user SET valoration = ?, critic = ? WHERE id_movie = ? AND id_user = ?")
                    .params(datos.nota(), datos.texto().strip(), pelicula, id).update();
        } else {
            db.sql("""
                    INSERT INTO movie_user (id_movie, id_user, valoration, critic)
                    VALUES (?, ?, ?, ?)
                    """).params(pelicula, id, datos.nota(), datos.texto().strip()).update();
        }
    }

    public void borrarCritica(long pelicula, String usuario) {
        exigir(db.sql("DELETE FROM movie_user WHERE id_movie = ? AND id_user = ?")
                .params(pelicula, autor(usuario)).update() == 1);
    }
}
