package com.clases.security.usuarios;

import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
class Errores {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> solicitud(ResponseStatusException ex) {
        String razon = ex.getReason();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("error",
                razon == null ? "Solicitud no válida." : razon));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> conflicto() {
        return ResponseEntity.status(409).body(Map.of("error", "Comprueba los datos y las referencias existentes."));
    }

    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class})
    ResponseEntity<?> datosInvalidos() {
        return ResponseEntity.badRequest().body(Map.of("error", "Comprueba los datos enviados."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<?> limite() {
        return ResponseEntity.status(413).body(Map.of("error", "El archivo supera el límite de 3 MB."));
    }
}
