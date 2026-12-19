package com.clases.security.usuarios.cuentas;

import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

final class UsuarioSesion extends User {
    private final long id;
    private final String rol;
    private volatile String sal;

    UsuarioSesion(long id, String usuario, String hash, String rol, boolean activo) {
        super(usuario, hash, activo, true, true, true, List.of(new SimpleGrantedAuthority("ROLE_" + rol)));
        this.id = id;
        this.rol = rol;
        actualizarClave(hash);
    }

    long id() { return id; }
    String rol() { return rol; }
    String sal() { return sal; }

    // Los 16 bytes iniciales del PBKDF2 de Spring son la sal aleatoria, codificada en hexadecimal.
    // Una nueva contraseña cambia esta marca e invalida las demás sesiones.
    void actualizarClave(String hash) {
        sal = hash.substring(0, 32);
    }
}
