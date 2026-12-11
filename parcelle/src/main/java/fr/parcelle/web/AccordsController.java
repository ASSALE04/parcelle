package fr.parcelle.web;

import static fr.parcelle.web.CarteController.HX;
import static fr.parcelle.web.CarteController.HX_RESTAURATION;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import java.time.Duration;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import fr.parcelle.accords.AccordDao;
import fr.parcelle.accords.AvisDao;
import fr.parcelle.accords.ProfilPlat;
import fr.parcelle.accords.Sommelier;

/**
 * Accords mets et vins (étape iii) : on choisit un plat, le sommelier conseille des styles de vin
 * et des cuvées du catalogue, en disant pourquoi. Les régions des vins conseillés s'allument sur la carte.
 */
@Controller
@RequestMapping("/accords")
public class AccordsController {

    /** Cookie du jeton anonyme qui identifie le navigateur d'un votant. */
    static final String VOTANT = "parcelle_votant";

    private static final Set<String> COULEURS = Set.of("ROUGE", "BLANC", "ROSE", "DOUX");
    private static final Map<String, String> CATEGORIES = new LinkedHashMap<>();

    static {
        CATEGORIES.put("ENTREE", "Entrées");
        CATEGORIES.put("PLAT", "Plats");
        CATEGORIES.put("FROMAGE", "Fromages");
        CATEGORIES.put("DESSERT", "Desserts");
    }

    private final AccordDao dao;
    private final Sommelier sommelier;
    private final AvisDao avis;

    public AccordsController(AccordDao dao, Sommelier sommelier, AvisDao avis) {
        this.dao = dao;
        this.sommelier = sommelier;
        this.avis = avis;
    }

    @ModelAttribute("espaceAccords")
    boolean espaceAccords() {
        return true;
    }

    @GetMapping
    public String plats(@RequestHeader(value = HX, required = false) String htmx,
                        @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                        Model model) {
        Map<String, List<ProfilPlat>> parCategorie = new LinkedHashMap<>();
        CATEGORIES.keySet().forEach(c -> parCategorie.put(c, new java.util.ArrayList<>()));
        dao.plats().forEach(p -> parCategorie.get(p.categorie()).add(p));
        model.addAttribute("vue", "plats");
        model.addAttribute("parCategorie", parCategorie);
        model.addAttribute("categories", CATEGORIES);
        model.addAttribute("regions", "");
        return vue(htmx, restauration);
    }

    @GetMapping("/plats/{id}")
    public String plat(@PathVariable long id,
                       @RequestParam(required = false) String couleur,
                       @RequestParam(required = false) BigDecimal prixMax,
                       @CookieValue(value = VOTANT, required = false) String votant,
                       @RequestHeader(value = HX, required = false) String htmx,
                       @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                       Model model) {
        ProfilPlat plat = dao.plat(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plat introuvable"));
        String c = couleur != null && COULEURS.contains(couleur) ? couleur : null;
        BigDecimal max = prixMax != null && prixMax.signum() > 0 ? prixMax : null;
        Map<Long, AvisDao.Bilan> bilans = avis.bilans(id);
        Sommelier.Conseil conseil = sommelier.conseiller(plat, c, max, 12, bilans);
        model.addAttribute("bilans", bilans);
        model.addAttribute("mesAvis", avis.avisDuVotant(id, jeton(votant)));
        model.addAttribute("vue", "plat");
        model.addAttribute("conseil", conseil);
        model.addAttribute("couleur", c);
        model.addAttribute("prixMax", max);
        model.addAttribute("categories", CATEGORIES);
        model.addAttribute("regions", conseil.regions().stream().map(String::valueOf).collect(Collectors.joining(",")));
        return vue(htmx, restauration);
    }

    /**
     * Avis d'un visiteur sur un accord : 1 (il approuve), -1 (non) ; recliquer le même bouton retire l'avis.
     * Le visiteur n'a pas de compte : un jeton aléatoire, en cookie, identifie son navigateur.
     */
    @PostMapping("/plats/{id}/avis")
    public String donnerSonAvis(@PathVariable long id, @RequestParam long cuvee, @RequestParam int note,
                                @CookieValue(value = VOTANT, required = false) String votant,
                                @RequestHeader(value = HX, required = false) String htmx,
                                HttpServletResponse reponse, Model model) {
        if (note != 1 && note != -1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Avis attendu : 1 ou -1");
        if (dao.plat(id).isEmpty() || !avis.cuveeExiste(cuvee)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        UUID jeton = jeton(votant);
        if (jeton == null) {
            jeton = UUID.randomUUID();
            reponse.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(VOTANT, jeton.toString())
                    .path("/accords").httpOnly(true).sameSite("Lax").maxAge(Duration.ofDays(365)).build().toString());
        }
        Integer actuel = avis.avisDuVotant(id, jeton).get(cuvee);
        int nouveau = actuel != null && actuel == note ? 0 : note;
        avis.enregistrer(id, cuvee, jeton, nouveau);
        if (htmx == null) return "redirect:/accords/plats/" + id + "#cuvees-conseillees";
        model.addAttribute("platId", id);
        model.addAttribute("cuveeId", cuvee);
        model.addAttribute("bilan", avis.bilan(id, cuvee));
        model.addAttribute("monAvis", nouveau == 0 ? null : nouveau);
        return "accords :: vote";
    }

    private static UUID jeton(String valeur) {
        if (valeur == null) return null;
        try {
            return UUID.fromString(valeur);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String vue(String htmx, String restauration) {
        return htmx != null && restauration == null ? "accords :: panneau" : "accords";
    }
}
