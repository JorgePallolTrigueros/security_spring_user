package com.clases.security.usuarios.imagenes;

import java.net.URI;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/imagenes")
public class ImagenesController {
    private final Imagenes imagenes;

    public ImagenesController(Imagenes imagenes) {
        this.imagenes = imagenes;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> subir(@RequestParam("archivo") MultipartFile archivo) {
        String url = imagenes.guardar(archivo);
        return ResponseEntity.created(URI.create(url)).body(Map.of("url", url));
    }

    @GetMapping("/{id:[1-9][0-9]*}")
    public ResponseEntity<byte[]> ver(@PathVariable("id") long id) {
        var imagen = imagenes.obtener(id);
        return ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .contentType(imagen.tipo())
                .contentLength(imagen.contenido().length)
                .body(imagen.contenido());
    }
}
