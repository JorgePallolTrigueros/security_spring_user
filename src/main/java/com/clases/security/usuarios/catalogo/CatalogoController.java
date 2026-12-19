package com.clases.security.usuarios.catalogo;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api")
public class CatalogoController {
    private static final String ADMIN = "hasRole('ADMIN')";
    private final Catalogo catalogo;

    public CatalogoController(Catalogo catalogo) {
        this.catalogo = catalogo;
    }

    public record Papel(@Positive long id, @NotBlank @Size(max = 100) String personaje) {}

    public record Pelicula(
            @NotBlank @Size(max = 120) String titulo,
            @NotBlank @Size(max = 60) String genero,
            @NotBlank @Size(max = 2000) String sinopsis,
            @NotBlank @Size(max = 255) String imagen,
            @Min(1888) @Max(2100) int anio,
            @Min(1) @Max(1000) int duracion,
            @NotBlank @Size(max = 120) String direccion,
            @NotNull Boolean activa,
            @Size(max = 50) List<@NotNull @Valid Papel> reparto) {}

    public record Actor(@NotBlank @Size(max = 120) String nombre, @Size(max = 2000) String biografia,
                        @Size(max = 255) String imagen) {}

    public record Foto(@NotBlank @Size(max = 255) String url) {}

    public record Critica(@Min(1) @Max(5) int nota, @NotBlank @Size(max = 1000) String texto) {}

    @GetMapping("/peliculas")
    public List<Catalogo.Ficha> peliculas(Authentication sesion) {
        boolean admin = sesion != null && sesion.getAuthorities().stream()
                .anyMatch(rol -> "ROLE_ADMIN".equals(rol.getAuthority()));
        return catalogo.peliculas(admin);
    }

    @GetMapping("/actores")
    public List<Catalogo.Interprete> actores() {
        return catalogo.actores();
    }

    @PreAuthorize(ADMIN)
    @PostMapping("/peliculas")
    @ResponseStatus(CREATED)
    public Map<String, Long> crear(@Valid @RequestBody Pelicula datos) {
        return Map.of("id", catalogo.guardarPelicula(null, datos));
    }

    @PreAuthorize(ADMIN)
    @PutMapping("/peliculas/{id}")
    @ResponseStatus(NO_CONTENT)
    public void editar(@PathVariable("id") @Positive long id, @Valid @RequestBody Pelicula datos) {
        catalogo.guardarPelicula(id, datos);
    }

    @PreAuthorize(ADMIN)
    @DeleteMapping("/peliculas/{id}")
    @ResponseStatus(NO_CONTENT)
    public void borrar(@PathVariable("id") @Positive long id) {
        catalogo.borrarPelicula(id);
    }

    @PreAuthorize(ADMIN)
    @PostMapping("/actores")
    @ResponseStatus(CREATED)
    public Map<String, Long> crearActor(@Valid @RequestBody Actor datos) {
        return Map.of("id", catalogo.guardarActor(null, datos));
    }

    @PreAuthorize(ADMIN)
    @PutMapping("/actores/{id}")
    @ResponseStatus(NO_CONTENT)
    public void editarActor(@PathVariable("id") @Positive long id, @Valid @RequestBody Actor datos) {
        catalogo.guardarActor(id, datos);
    }

    @PreAuthorize(ADMIN)
    @DeleteMapping("/actores/{id}")
    @ResponseStatus(NO_CONTENT)
    public void borrarActor(@PathVariable("id") @Positive long id) {
        catalogo.borrarActor(id);
    }

    @PreAuthorize(ADMIN)
    @PostMapping("/peliculas/{id}/galeria")
    @ResponseStatus(CREATED)
    public Map<String, Long> agregarFoto(@PathVariable("id") @Positive long id, @Valid @RequestBody Foto foto) {
        return Map.of("id", catalogo.agregarFoto(id, foto.url()));
    }

    @PreAuthorize(ADMIN)
    @DeleteMapping("/peliculas/{id}/galeria/{foto}")
    @ResponseStatus(NO_CONTENT)
    public void borrarFoto(@PathVariable("id") @Positive long id, @PathVariable("foto") @Positive long foto) {
        catalogo.borrarFoto(id, foto);
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/peliculas/{id}/critica")
    @ResponseStatus(NO_CONTENT)
    public void criticar(@PathVariable("id") @Positive long id, @Valid @RequestBody Critica datos, Authentication sesion) {
        catalogo.guardarCritica(id, sesion.getName(), datos);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/peliculas/{id}/critica")
    @ResponseStatus(NO_CONTENT)
    public void borrarCritica(@PathVariable("id") @Positive long id, Authentication sesion) {
        catalogo.borrarCritica(id, sesion.getName());
    }
}
