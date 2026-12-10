package fr.parcelle.web;

import java.math.BigDecimal;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

import fr.parcelle.geo.Zone;
import fr.parcelle.geo.ZoneDao;
import fr.parcelle.recherche.Criteres;
import fr.parcelle.recherche.Perimetre;
import fr.parcelle.recherche.RechercheDao;

/**
 * Écran de recherche (étape ii) : appellation, millésime, fourchette de prix, couleur,
 * et périmètre choisi à la souris sur la carte.
 * Toute la recherche tient dans l'URL : on peut la partager, la recharger, revenir en arrière.
 */
@Controller
public class RechercheController {

    private final RechercheDao recherche;
    private final Perimetre perimetre;
    private final ZoneDao zones;

    public RechercheController(RechercheDao recherche, Perimetre perimetre, ZoneDao zones) {
        this.recherche = recherche;
        this.perimetre = perimetre;
        this.zones = zones;
    }

    /**
     * @param zone     les zones du périmètre (paramètre répété)
     * @param vue      la zone dont la carte montre les sous-zones (la France si absente)
     * @param basculer une zone cliquée sur la carte, à ajouter au périmètre ou à en retirer
     */
    @GetMapping("/recherche")
    public String rechercher(@RequestParam(required = false) String texte,
                             @RequestParam(required = false) Integer annee,
                             @RequestParam(required = false) BigDecimal prixMin,
                             @RequestParam(required = false) BigDecimal prixMax,
                             @RequestParam(required = false) String couleur,
                             @RequestParam(required = false) List<Long> zone,
                             @RequestParam(required = false) Criteres.Tri tri,
                             @RequestParam(defaultValue = "0") int nombre,
                             @RequestParam(required = false) Long vue,
                             @RequestParam(required = false) Long basculer,
                             @RequestHeader(value = CarteController.HX, required = false) String htmx,
                             @RequestHeader(value = CarteController.HX_RESTAURATION, required = false) String restauration,
                             HttpServletResponse reponse,
                             Model model) {
        List<Long> choisies = zone == null ? List.of() : zone;

        if (basculer != null && zones.trouver(basculer).isPresent()) {
            choisies = perimetre.basculer(choisies, basculer);
            // la carte descend dans la zone choisie pour qu'on puisse affiner
            if (choisies.contains(basculer) && zones.trouver(basculer).map(Zone::aEnfants).orElse(false)) {
                vue = basculer;
            }
            Criteres apres = new Criteres(texte, annee, prixMin, prixMax, couleur, choisies, tri, nombre);
            String adresse = adresse(apres, vue);
            if (htmx == null) {
                return "redirect:" + adresse;          // accès direct : une URL propre, sans « basculer »
            }
            reponse.setHeader("HX-Push-Url", adresse);  // HTMX : l'adresse suit le nouveau périmètre
        }

        Criteres criteres = new Criteres(texte, annee, prixMin, prixMax, couleur, choisies, tri, nombre);
        Zone zoneVue = vue == null ? null : zones.trouver(vue).orElse(null);

        model.addAttribute("recherche", criteres);
        model.addAttribute("resultats", recherche.chercher(criteres));
        model.addAttribute("millesimes", recherche.millesimes());
        model.addAttribute("appellations", recherche.appellations());
        model.addAttribute("tris", Criteres.Tri.values());
        model.addAttribute("perimetre", perimetre.zonesChoisies(criteres.zones()));
        model.addAttribute("zoneVue", zoneVue);
        model.addAttribute("filVue", zoneVue == null ? List.of() : zones.filAriane(zoneVue.id()));
        model.addAttribute("vueIncluse", zoneVue != null && perimetre.couvre(criteres.zones(), zoneVue.id()));
        model.addAttribute("adressePlus", adresse(new Criteres(texte, annee, prixMin, prixMax, couleur,
                criteres.zones(), tri, criteres.nombre() + Criteres.PAR_PAGE), vue));
        model.addAttribute("fil", List.of());
        model.addAttribute("adresseCarte", zoneVue == null ? "/api/zones/racines.geojson"
                : "/api/zones/" + zoneVue.id() + "/carte.geojson");
        return CarteController.vue(htmx, restauration);
    }

    /** L'URL canonique d'une recherche : seuls les critères remplis y figurent. */
    static String adresse(Criteres c, Long vue) {
        UriComponentsBuilder u = UriComponentsBuilder.fromPath("/recherche");
        if (c.texte() != null) u.queryParam("texte", c.texte());
        if (c.annee() != null) u.queryParam("annee", c.annee());
        if (c.prixMin() != null) u.queryParam("prixMin", c.prixMin().toPlainString());
        if (c.prixMax() != null) u.queryParam("prixMax", c.prixMax().toPlainString());
        if (c.couleur() != null) u.queryParam("couleur", c.couleur());
        c.zones().forEach(z -> u.queryParam("zone", z));
        if (c.tri() != Criteres.Tri.PRIX_CROISSANT) u.queryParam("tri", c.tri().name());
        if (c.nombre() != Criteres.PAR_PAGE) u.queryParam("nombre", c.nombre());
        if (vue != null) u.queryParam("vue", vue);
        return u.encode().build().toUriString();
    }
}
