package com.clases.security.usuarios.cuentas;

import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!mysql")
public final class ClavesDemo {
    private final Map<String, String> claves = Map.of(
            "proyeccion", UUID.randomUUID().toString(),
            "luna", UUID.randomUUID().toString());

    public String obtener(String usuario) {
        return usuario == null ? null : claves.get(usuario);
    }
}
