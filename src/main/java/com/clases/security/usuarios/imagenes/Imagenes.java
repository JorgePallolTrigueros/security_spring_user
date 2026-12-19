package com.clases.security.usuarios.imagenes;

import java.util.regex.Pattern;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Imagenes {
    private static final String PREFIJO = "/api/imagenes/";
    private static final Pattern RECURSO = Pattern.compile("/arte/[a-z0-9]+(?:-[a-z0-9]+)*\\.jpg");
    private static final Pattern SUBIDA = Pattern.compile("/api/imagenes/([1-9][0-9]{0,18})");

    private final JdbcClient jdbc;

    public Imagenes(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // Para listados, no consultar la base de datos una vez por cada portada.
    public boolean esLocal(String url) {
        return url != null && url.length() <= 128 &&
                (RECURSO.matcher(url).matches() || identificador(url) != null);
    }

    // Al vincular una imagen sí se comprueba que existe.
    public boolean valida(String url) {
        if (url == null || url.length() > 128) return false;
        if (RECURSO.matcher(url).matches()) {
            return new ClassPathResource("static" + url).isReadable();
        }
        Long id = identificador(url);
        return id != null && jdbc.sql("SELECT 1 FROM imagen WHERE id = :id")
                .param("id", id).query(Integer.class).optional().isPresent();
    }

    private static Long identificador(String url) {
        var coincidencia = SUBIDA.matcher(url);
        if (!coincidencia.matches()) return null;
        try {
            return Long.valueOf(coincidencia.group(1));
        } catch (NumberFormatException fueraDeRango) {
            return null;
        }
    }

    @Transactional
    public String guardar(MultipartFile archivo) {
        var imagen = ImagenVerificada.leer(archivo);
        var clave = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO imagen(contenido, tipo) VALUES (:contenido, :tipo)")
                .param("contenido", imagen.contenido())
                .param("tipo", imagen.tipo().toString())
                .update(clave, "id");
        Number id = clave.getKey();
        if (id == null) throw new IllegalStateException("No se pudo identificar la imagen");
        return PREFIJO + id.longValue();
    }

    ImagenVerificada obtener(long id) {
        return jdbc.sql("""
                SELECT contenido, tipo FROM imagen
                WHERE id = :id AND OCTET_LENGTH(contenido) BETWEEN 1 AND :maximo
                """)
                .param("id", id).param("maximo", ImagenVerificada.MAX_BYTES)
                .query((fila, numero) -> ImagenVerificada.almacenada(fila.getBytes("contenido"), fila.getString("tipo")))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagen no encontrada"));
    }
}
