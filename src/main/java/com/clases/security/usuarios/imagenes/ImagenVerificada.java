package com.clases.security.usuarios.imagenes;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

record ImagenVerificada(byte[] contenido, MediaType tipo) {
    static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final int MAX_LADO = 4096;
    private static final long MAX_PIXELES = 8_000_000;
    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10 };
    private static final byte[] JPEG = { (byte) 0xff, (byte) 0xd8, (byte) 0xff };

    static ImagenVerificada leer(MultipartFile archivo) {
        if (archivo.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona una imagen");
        limitar(archivo.getSize());
        try (var entrada = archivo.getInputStream()) {
            byte[] datos = entrada.readNBytes(MAX_BYTES + 1);
            limitar(datos.length);
            MediaType tipo = detectar(datos);
            if (tipo == null) {
                throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Solo se admiten imágenes JPEG o PNG");
            }

            // No usar el nombre, la extensión ni el tipo declarado por el cliente.
            boolean png = MediaType.IMAGE_PNG.equals(tipo);
            String formato = png ? "png" : "jpeg";
            BufferedImage original = decodificar(datos, formato);
            int modelo = png && original.getColorModel().hasAlpha() ?
                    BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
            var limpia = new BufferedImage(original.getWidth(), original.getHeight(), modelo);
            var lienzo = limpia.createGraphics();
            try {
                lienzo.drawImage(original, 0, 0, null);
            } finally {
                lienzo.dispose();
                original.flush();
            }

            // Solo se conservan los píxeles. La caché del códec tampoco utiliza archivos temporales.
            var resultado = new ByteArrayOutputStream();
            try (var salida = new MemoryCacheImageOutputStream(resultado)) {
                if (!ImageIO.write(limpia, formato, salida)) throw new IOException("Formato no disponible");
            }
            limitar(resultado.size());
            return new ImagenVerificada(resultado.toByteArray(), tipo);
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo leer la imagen");
        }
    }

    private static BufferedImage decodificar(byte[] datos, String formato) throws IOException {
        var lector = ImageIO.getImageReadersByFormatName(formato).next();
        try (var flujo = new MemoryCacheImageInputStream(new ByteArrayInputStream(datos))) {
            lector.setInput(flujo, true, true);
            lector.addIIOReadWarningListener((origen, aviso) -> {
                throw new IllegalArgumentException("La imagen está dañada");
            });
            int ancho = lector.getWidth(0);
            int alto = lector.getHeight(0);
            if (ancho <= 0 || alto <= 0) throw new IOException("Dimensiones inválidas");
            if (ancho > MAX_LADO || alto > MAX_LADO || (long) ancho * alto > MAX_PIXELES) {
                throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                        "Máximo de 4096 píxeles por lado y 8 millones de píxeles por imagen");
            }
            return lector.read(0);
        } finally {
            lector.dispose();
        }
    }

    // El tipo HTTP se obtiene de las firmas admitidas, nunca de texto arbitrario de la tabla.
    static ImagenVerificada almacenada(byte[] datos, String registrado) {
        MediaType tipo = detectar(datos);
        if (tipo == null || !tipo.toString().equals(registrado)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagen no encontrada");
        }
        return new ImagenVerificada(datos, tipo);
    }

    private static MediaType detectar(byte[] datos) {
        if (datos.length < PNG.length) return null;
        if (Arrays.equals(datos, 0, PNG.length, PNG, 0, PNG.length)) return MediaType.IMAGE_PNG;
        if (Arrays.equals(datos, 0, JPEG.length, JPEG, 0, JPEG.length)) return MediaType.IMAGE_JPEG;
        return null;
    }

    private static void limitar(long bytes) {
        if (bytes > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "La imagen supera el límite de 3 MB");
        }
    }
}
