package com.clases.security.usuarios.imagenes;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ImagenesTests {
    private static final String RUTA = "/api/imagenes";
    private static final String COMENTARIO = "Origen de la fotografia";

    @Autowired MockMvc web;
    @Autowired Imagenes imagenes;
    @Autowired JdbcClient jdbc;

    @Test
    void soloAceptaAdministradoresConCsrf() throws Exception {
        var archivo = archivo(pngConComentario());
        web.perform(multipart(RUTA).file(archivo).with(csrf()))
                .andExpect(status().isUnauthorized());
        web.perform(multipart(RUTA).file(archivo).with(user("luna").roles("USER")).with(csrf()))
                .andExpect(status().isForbidden());
        web.perform(multipart(RUTA).file(archivo).with(user("proyeccion").roles("ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void sirvePngSinMetadatosConUrlPropiaSinConfiarEnElNombreNiEnElTipoDeclarado() throws Exception {
        byte[] entrada = pngConComentario();
        assertTrue(new String(entrada, StandardCharsets.ISO_8859_1).contains(COMENTARIO));
        String url = subir(entrada).andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        assertNotNull(url);
        assertTrue(url.matches("/api/imagenes/[1-9][0-9]*"));
        assertTrue(imagenes.valida(url));

        byte[] salida = web.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        assertFalse(new String(salida, StandardCharsets.ISO_8859_1).contains(COMENTARIO));
        // ImageIO.read(ImageInputStream) cierra el flujo al terminar.
        var imagen = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(salida)));
        assertNotNull(imagen);
        assertEquals(9, imagen.getWidth());
        assertEquals(7, imagen.getHeight());
        assertEquals(128, imagen.getRGB(0, 0) >>> 24);
    }

    @Test
    void admiteJpegYDevuelveLaMismaUrlEnLaCabeceraYElJson() throws Exception {
        byte[] foto = codificar("jpeg", 10, 8);
        var respuesta = subir(foto).andExpect(status().isCreated());
        String url = respuesta.andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        assertNotNull(url);
        respuesta.andExpect(jsonPath("$.url").value(url));
        web.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG));
    }

    @Test
    void rechazaImagenesVaciasFalsasOCorruptasSinCrearFilas() throws Exception {
        long antes = cantidad();
        subir(new byte[0]).andExpect(status().isBadRequest());
        subir("archivo de texto".getBytes(StandardCharsets.UTF_8)).andExpect(status().isUnsupportedMediaType());
        subir(Arrays.copyOf(pngConComentario(), 20)).andExpect(status().isBadRequest());
        assertEquals(antes, cantidad());
    }

    @Test
    void limitaBytesLadosYPixelesAntesDeGuardar() throws Exception {
        long antes = cantidad();
        subir(new byte[3 * 1024 * 1024 + 1]).andExpect(status().is(413));
        subir(codificar("png", 4097, 1)).andExpect(status().is(413));
        subir(codificar("png", 4001, 2000)).andExpect(status().is(413));
        assertEquals(antes, cantidad());
    }

    @Test
    void compruebaLasRutasIncluidasYLaExistenciaDeCadaImagen() throws Exception {
        assertTrue(imagenes.valida("/arte/salitre.jpg"));
        assertTrue(imagenes.valida("/arte/senal.jpg"));
        assertTrue(imagenes.valida("/arte/azul.jpg"));
        assertTrue(imagenes.esLocal("/arte/otra-portada.jpg"));
        assertFalse(imagenes.valida("/arte/otra-portada.jpg"));
        assertFalse(imagenes.valida(null));
        for (String ruta : new String[] { "", "/arte/x.svg", "/arte/a/b.jpg", "https://ejemplo.test/a.jpg",
                "/arte/azul.jpg?x=1", "/api/imagenes/0", "/api/imagenes/-1", "/api/imagenes/01",
                "/api/imagenes/9999999999999999999" }) {
            assertFalse(imagenes.esLocal(ruta));
            assertFalse(imagenes.valida(ruta));
        }
        String ausente = RUTA + "/" + Long.MAX_VALUE;
        assertTrue(imagenes.esLocal(ausente));
        assertFalse(imagenes.valida(ausente));
        web.perform(get(ausente)).andExpect(status().isNotFound());
    }

    private long cantidad() {
        return jdbc.sql("SELECT COUNT(*) FROM imagen").query(Long.class).single();
    }

    private ResultActions subir(byte[] contenido) throws Exception {
        return web.perform(multipart(RUTA).file(archivo(contenido))
                .with(user("proyeccion").roles("ADMIN")).with(csrf()));
    }

    private static MockMultipartFile archivo(byte[] contenido) {
        return new MockMultipartFile("archivo", "cartel.jpeg", "image/jpeg", contenido);
    }

    private static byte[] codificar(String formato, int ancho, int alto) throws Exception {
        var imagen = new BufferedImage(ancho, alto, formato.equals("png") ?
                BufferedImage.TYPE_BYTE_BINARY : BufferedImage.TYPE_INT_RGB);
        var resultado = new ByteArrayOutputStream();
        try (var salida = new MemoryCacheImageOutputStream(resultado)) {
            assertTrue(ImageIO.write(imagen, formato, salida));
        }
        return resultado.toByteArray();
    }

    private static byte[] pngConComentario() throws Exception {
        var imagen = new BufferedImage(9, 7, BufferedImage.TYPE_INT_ARGB);
        imagen.setRGB(0, 0, 0x80553311);
        var escritor = ImageIO.getImageWritersByFormatName("png").next();
        var resultado = new ByteArrayOutputStream();
        try (var salida = new MemoryCacheImageOutputStream(resultado)) {
            escritor.setOutput(salida);
            var parametros = escritor.getDefaultWriteParam();
            var metadatos = escritor.getDefaultImageMetadata(new ImageTypeSpecifier(imagen), parametros);
            var raiz = new IIOMetadataNode(metadatos.getNativeMetadataFormatName());
            var texto = new IIOMetadataNode("tEXt");
            var comentario = new IIOMetadataNode("tEXtEntry");
            comentario.setAttribute("keyword", "Comment");
            comentario.setAttribute("value", COMENTARIO);
            texto.appendChild(comentario);
            raiz.appendChild(texto);
            metadatos.mergeTree(raiz.getNodeName(), raiz);
            escritor.write(null, new IIOImage(imagen, null, metadatos), parametros);
        } finally {
            escritor.dispose();
        }
        return resultado.toByteArray();
    }
}
