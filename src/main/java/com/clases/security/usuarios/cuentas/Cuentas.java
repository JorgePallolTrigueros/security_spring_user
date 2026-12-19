package com.clases.security.usuarios.cuentas;

import java.util.List;
import java.util.Locale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
class Cuentas implements UserDetailsService {
    record Perfil(String usuario, String nombre, String correo, String direccion) {}
    record Ficha(long id, String usuario, String nombre, boolean activo, boolean admin) {}
    private record Credenciales(long id, String correo, String hash) {}

    private static final String FICHAS = """
            SELECT id, username AS usuario, name AS nombre, enabled AS activo, rol = 'ADMIN' AS admin
            FROM `user`
            """;

    private final JdbcClient jdbc;
    private final PasswordEncoder codificador;

    Cuentas(JdbcClient jdbc, PasswordEncoder codificador) {
        this.jdbc = jdbc;
        this.codificador = codificador;
    }

    @Override
    public UsuarioSesion loadUserByUsername(String usuario) {
        return jdbc.sql("SELECT id, username, password, enabled, rol FROM `user` WHERE username = ?")
                .param(usuario.toLowerCase(Locale.ROOT))
                .query((rs, i) -> {
                    var hash = rs.getString("password");
                    var rol = rs.getString("rol");
                    if (hash == null || !hash.matches("[0-9a-f]{96}") || !("ADMIN".equals(rol) || "USER".equals(rol))) {
                        throw new UsernameNotFoundException("Cuenta no disponible.");
                    }
                    return new UsuarioSesion(rs.getLong("id"), rs.getString("username"), hash, rol, rs.getBoolean("enabled"));
                }).optional().orElseThrow(() -> new UsernameNotFoundException("Cuenta no disponible."));
    }

    boolean vigente(UsuarioSesion usuario) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM `user` WHERE id = ? AND username = ? AND enabled = TRUE
                AND rol = ? AND LEFT(password, 32) = ?
                """).params(usuario.id(), usuario.getUsername(), usuario.rol(), usuario.sal())
                .query(Integer.class).single() == 1;
    }

    void registrar(String usuario, String clave, String nombre, String correo) {
        try {
            jdbc.sql("""
                    INSERT INTO `user` (username, name, email, password, enabled, rol)
                    VALUES (?, ?, ?, ?, TRUE, 'USER')
                    """).params(usuario.toLowerCase(Locale.ROOT), nombre, correo, codificador.encode(clave)).update();
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "No se puede registrar la cuenta con estos datos.");
        }
    }

    Perfil perfil(String usuario) {
        return jdbc.sql("""
                SELECT u.username AS usuario, u.name AS nombre, u.email AS correo, COALESCE(a.content, '') AS direccion
                FROM `user` u LEFT JOIN address a ON a.user_id = u.id WHERE u.username = ? AND u.enabled = TRUE
                """).param(usuario).query(Perfil.class).optional().orElseThrow(Cuentas::noEncontrada);
    }

    @Transactional
    public Perfil actualizar(Authentication auth, String nombre, String correo, String direccion, String actual, String clave) {
        var cuenta = jdbc.sql("""
                SELECT id, email AS correo, password AS hash FROM `user` WHERE username = ? AND enabled = TRUE FOR UPDATE
                """).param(auth.getName()).query(Credenciales.class).optional().orElseThrow(Cuentas::noEncontrada);
        boolean cambiaClave = clave != null && !clave.isEmpty();
        if (cambiaClave && (clave.isBlank() || clave.length() < 12)) {
            throw new ResponseStatusException(BAD_REQUEST, "La clave debe tener entre 12 y 128 caracteres.");
        }
        if ((cambiaClave || !correo.equals(cuenta.correo()))
                && (actual == null || !codificador.matches(actual, cuenta.hash()))) {
            throw new ResponseStatusException(FORBIDDEN, "Comprueba la clave actual.");
        }
        String hash = cambiaClave ? codificador.encode(clave) : cuenta.hash();
        try {
            jdbc.sql("UPDATE `user` SET name = ?, email = ?, password = ? WHERE id = ?")
                    .params(nombre, correo, hash, cuenta.id()).update();
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "No se puede actualizar la cuenta con estos datos.");
        }
        jdbc.sql("DELETE FROM address WHERE user_id = ?").param(cuenta.id()).update();
        if (!direccion.isEmpty()) {
            jdbc.sql("INSERT INTO address (user_id, content) VALUES (?, ?)").params(cuenta.id(), direccion).update();
        }
        if (cambiaClave && auth.getPrincipal() instanceof UsuarioSesion u) u.actualizarClave(hash);
        return new Perfil(auth.getName(), nombre, correo, direccion);
    }

    List<Ficha> listar() {
        return jdbc.sql(FICHAS + " ORDER BY id").query(Ficha.class).list();
    }

    @Transactional
    public Ficha modificar(long id, boolean activo, boolean admin) {
        if (!activo || !admin) protegerUltimoAdmin(id);
        jdbc.sql("UPDATE `user` SET enabled = ?, rol = ?, status = ? WHERE id = ?")
                .params(activo, admin ? "ADMIN" : "USER", activo ? "ACTIVO" : "INACTIVO", id).update();
        return jdbc.sql(FICHAS + " WHERE id = ?").param(id).query(Ficha.class).optional()
                .orElseThrow(Cuentas::noEncontrada);
    }

    @Transactional
    public void eliminar(long id) {
        protegerUltimoAdmin(id);
        if (jdbc.sql("DELETE FROM `user` WHERE id = ?").param(id).update() == 0) throw noEncontrada();
    }

    private void protegerUltimoAdmin(long id) {
        // El bloqueo se mantiene hasta el final de la transacción, incluso ante dos bajas simultáneas.
        var admins = jdbc.sql("SELECT id FROM `user` WHERE rol = 'ADMIN' AND enabled = TRUE ORDER BY id FOR UPDATE")
                .query(Long.class).list();
        if (admins.size() == 1 && admins.getFirst() == id) {
            throw new ResponseStatusException(CONFLICT, "Debe quedar al menos un administrador activo.");
        }
    }

    private static ResponseStatusException noEncontrada() {
        return new ResponseStatusException(NOT_FOUND, "Cuenta no encontrada.");
    }
}
