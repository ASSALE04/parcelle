package fr.parcelle.web;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

/** Page de connexion ; le contrôle du mot de passe est fait par Spring Security (POST /connexion). */
@Controller
public class ConnexionController {

    @GetMapping("/connexion")
    public String connexion(@RequestParam(required = false) String erreur,
                            @RequestParam(required = false) String deconnecte, Model model) {
        if (administrateurConnecte()) return "redirect:/admin";
        model.addAttribute("erreur", erreur != null);
        model.addAttribute("deconnecte", deconnecte != null);
        return "connexion";
    }

    static boolean administrateurConnecte() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.isAuthenticated() && !(a instanceof AnonymousAuthenticationToken)
                && a.getAuthorities().stream().anyMatch(r -> "ROLE_ADMIN".equals(r.getAuthority()));
    }

    /** Toutes les pages savent si un administrateur est connecté (lien « Administration » de l'en-tête). */
    @ControllerAdvice
    static class Entete {
        @ModelAttribute("administrateur")
        boolean administrateur() {
            return administrateurConnecte();
        }
    }
}
