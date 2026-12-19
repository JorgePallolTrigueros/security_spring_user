package com.clases.security.usuarios;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@Controller
class Enlaces {
    @GetMapping({"/pelis-movie", "/movieindex", "/moviepaginada"})
    String catalogo() { return "redirect:/#cartelera"; }

    @GetMapping("/actorindex")
    String actores() { return "redirect:/#reparto"; }

    @GetMapping("/movies/{id}/view")
    String pelicula(@PathVariable long id) { return "redirect:/#pelicula-" + id; }

    @GetMapping("/actors/{id}/view")
    String actor(@PathVariable long id) { return "redirect:/#actor-" + id; }

    @GetMapping("/login")
    String acceso() { return "redirect:/#acceso"; }

    @GetMapping("/registro")
    String registro() { return "redirect:/#registro"; }

    @GetMapping({"/sobrenosotros", "/sobrenosotros1"})
    String acerca() { return "redirect:/#sala"; }
}
