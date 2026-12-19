package com.clases.security.usuarios.cuentas;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

import org.springframework.core.env.Environment;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api")
class CuentasController {
    record Sesion(boolean demo, String usuario, boolean admin, String csrf) {}
    record Alta(@NotNull @Pattern(regexp = "[A-Za-z0-9._-]{3,32}") String usuario,
                @NotBlank @Size(min = 12, max = 128) String clave,
                @NotBlank @Size(min = 2, max = 50) String nombre,
                @NotBlank @Email @Size(max = 50) String correo) {
        Alta {
            nombre = limpiar(nombre);
            correo = limpiar(correo);
        }
        @Override public String toString() { return "Alta [datos privados]"; }
    }
    record Cambio(@NotBlank @Size(min = 2, max = 50) String nombre,
                  @NotBlank @Email @Size(max = 50) String correo,
                  @Size(max = 250) String direccion,
                  @Size(max = 128) String actual,
                  @Size(max = 128) String clave) {
        Cambio {
            nombre = limpiar(nombre);
            correo = limpiar(correo);
            direccion = limpiar(direccion);
        }
        @Override public String toString() { return "Cambio [datos privados]"; }
    }
    record Estado(@NotNull Boolean activo, @NotNull Boolean admin) {}

    private final Cuentas cuentas;
    private final boolean demo;

    CuentasController(Cuentas cuentas, Environment entorno) {
        this.cuentas = cuentas;
        demo = !entorno.matchesProfiles("mysql");
    }

    @GetMapping("/sesion")
    Sesion sesion(Authentication auth, CsrfToken token) {
        boolean admin = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return new Sesion(demo, auth == null ? null : auth.getName(), admin, token.getToken());
    }

    @PostMapping("/registro")
    @ResponseStatus(CREATED)
    void registrar(@Valid @RequestBody Alta alta) {
        cuentas.registrar(alta.usuario(), alta.clave(), alta.nombre(), alta.correo());
    }

    @GetMapping("/perfil")
    Cuentas.Perfil perfil(Authentication auth) {
        return cuentas.perfil(auth.getName());
    }

    @PutMapping("/perfil")
    Cuentas.Perfil actualizar(Authentication auth, @Valid @RequestBody Cambio cambio) {
        return cuentas.actualizar(auth, cambio.nombre(), cambio.correo(), cambio.direccion(),
                cambio.actual(), cambio.clave());
    }

    @GetMapping("/usuarios")
    @PreAuthorize("hasRole('ADMIN')")
    public List<Cuentas.Ficha> listar() {
        return cuentas.listar();
    }

    @PutMapping("/usuarios/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Cuentas.Ficha modificar(@PathVariable long id, @Valid @RequestBody Estado estado) {
        return cuentas.modificar(id, estado.activo(), estado.admin());
    }

    @DeleteMapping("/usuarios/{id}")
    @ResponseStatus(NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void eliminar(@PathVariable long id) {
        cuentas.eliminar(id);
    }

    private static String limpiar(String texto) {
        return texto == null ? "" : texto.strip();
    }
}
