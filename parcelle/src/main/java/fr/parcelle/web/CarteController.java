package fr.parcelle.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.server.ResponseStatusException;

import fr.parcelle.catalogue.CuveeDao;
import fr.parcelle.catalogue.FicheCuvee;
import fr.parcelle.geo.Zone;
import fr.parcelle.geo.ZoneDao;
import fr.parcelle.parcelle.FicheParcelle;
import fr.parcelle.parcelle.ParcelleDao;

/**
 * Pages de la carte.
 * Une même URL sert la page entière (lien direct, rechargement) ou seulement le panneau
 * quand la requête vient de HTMX : l'adresse reste partageable à chaque étape.
 */
@Controller
public class CarteController {

    private static final String PAGE = "carte";
    private static final String PANNEAU = "carte :: panneau";
    static final String HX = "HX-Request";
    static final String HX_RESTAURATION = "HX-History-Restore-Request";

    private final ZoneDao zones;
    private final CuveeDao cuvees;
    private final ParcelleDao parcelles;
    private final fr.parcelle.accords.AccordDao accords;
    private final fr.parcelle.accords.Sommelier sommelier;

    public CarteController(ZoneDao zones, CuveeDao cuvees, ParcelleDao parcelles,
                           fr.parcelle.accords.AccordDao accords, fr.parcelle.accords.Sommelier sommelier) {
        this.accords = accords;
        this.sommelier = sommelier;
        this.zones = zones;
        this.cuvees = cuvees;
        this.parcelles = parcelles;
    }

    @GetMapping("/")
    public String accueil(@RequestHeader(value = HX, required = false) String htmx,
                          @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                          Model model) {
        model.addAttribute("fil", List.of());
        model.addAttribute("enfants", zones.racines());
        model.addAttribute("chiffres", zones.chiffresFrance());
        model.addAttribute("cuvees", List.of());
        return vue(htmx, restauration);
    }

    @GetMapping("/zones/{id}")
    public String zone(@PathVariable long id,
                       @RequestHeader(value = HX, required = false) String htmx,
                       @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                       Model model) {
        Zone zone = zones.trouver(id).orElseThrow(() -> introuvable("Zone"));
        placerSurLaCarte(zone, model);
        model.addAttribute("enfants", zones.enfants(id));
        model.addAttribute("cuvees", cuvees.dansLaZone(id));
        return vue(htmx, restauration);
    }

    @GetMapping("/cuvees/{id}")
    public String cuvee(@PathVariable long id,
                        @RequestHeader(value = HX, required = false) String htmx,
                        @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                        Model model) {
        FicheCuvee fiche = cuvees.fiche(id).orElseThrow(() -> introuvable("Cuvée"));
        model.addAttribute("fiche", fiche);
        // étape (iii) : quatre plats pour ce vin
        model.addAttribute("platsConseilles", accords.vin(id)
                .map(v -> sommelier.platsPour(v.profil(), 4)).orElse(List.of()));
        zones.zoneDeLAppellation(fiche.appellationId())
                .flatMap(zones::trouver)
                .ifPresent(zone -> placerSurLaCarte(zone, model));
        return vue(htmx, restauration);
    }

    /** Étape (ii) : clic sur une parcelle → qui l'exploite, quels vins en sont issus, à quel prix. */
    @GetMapping("/parcelles/{id}")
    public String parcelle(@PathVariable long id,
                           @RequestHeader(value = HX, required = false) String htmx,
                           @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                           Model model) {
        FicheParcelle fiche = parcelles.fiche(id).orElseThrow(() -> introuvable("Parcelle"));
        model.addAttribute("ficheParcelle", fiche);
        model.addAttribute("parcelleSelectionnee", id);
        zones.zoneDeLaParcelle(id)
                .flatMap(zones::trouver)
                .ifPresent(zone -> placerSurLaCarte(zone, model));
        return vue(htmx, restauration);
    }

    /** Zone courante, fil d'Ariane et, si la zone en contient, la couche des parcelles. */
    private void placerSurLaCarte(Zone zone, Model model) {
        model.addAttribute("zone", zone);
        model.addAttribute("fil", zones.filAriane(zone.id()));
        long nbParcelles = parcelles.compter(zone.appellationId(), zone.terroirId());
        model.addAttribute("nbParcelles", nbParcelles);
        if (nbParcelles > 0) {
            model.addAttribute("coucheParcelles", "/api/zones/" + zone.id() + "/parcelles.geojson");
        }
    }

    /**
     * Panneau seul pour une navigation HTMX ; page entière pour un accès direct,
     * et aussi quand HTMX reconstruit une page sortie de son cache d'historique.
     */
    static String vue(String htmx, String restauration) {
        return htmx != null && restauration == null ? PANNEAU : PAGE;
    }

    private static ResponseStatusException introuvable(String quoi) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, quoi + " introuvable");
    }
}
