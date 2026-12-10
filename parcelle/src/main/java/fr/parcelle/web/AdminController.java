package fr.parcelle.web;

import static fr.parcelle.web.CarteController.HX;
import static fr.parcelle.web.CarteController.HX_RESTAURATION;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.parcelle.admin.AdminDao;
import fr.parcelle.admin.Administration;
import fr.parcelle.admin.ConflitDeModification;
import fr.parcelle.admin.FormulaireRegle;
import fr.parcelle.admin.RegleLisible;
import fr.parcelle.admin.FormulaireCuvee;
import fr.parcelle.admin.FormulaireDomaine;
import fr.parcelle.admin.FormulairePart;
import fr.parcelle.admin.FormulairePrix;
import fr.parcelle.admin.Lignes;
import fr.parcelle.admin.RegleMetier;

/**
 * Gestion graphique de la base (étape ii) : domaines, position sur la carte, parcelles exploitées
 * (au clic sur le cadastre), cuvées, millésimes et prix, assemblage.
 *
 * Même principe que la consultation : la carte à gauche, le panneau à droite, et chaque URL rend
 * la page entière ou le seul panneau (HTMX). Les formulaires suivent le schéma POST → redirection → GET.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final String PAGE = "admin";
    private static final String PANNEAU = "admin :: panneau";

    private final AdminDao dao;
    private final Administration administration;

    public AdminController(AdminDao dao, Administration administration) {
        this.dao = dao;
        this.administration = administration;
    }

    /** Étape du fil d'Ariane. */
    public record Etape(String libelle, String adresse) {
    }

    // ================================================================== tableau de bord

    @GetMapping
    public String tableau(@RequestParam(required = false) String filtre,
                          @RequestHeader(value = HX, required = false) String htmx,
                          @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                          Model model) {
        model.addAttribute("vue", "tableau");
        model.addAttribute("mode", "admin-domaines");
        model.addAttribute("fil", List.of());
        model.addAttribute("chiffres", dao.chiffres());
        model.addAttribute("sansPosition", dao.domainesSansPosition());
        model.addAttribute("filtre", filtre);
        model.addAttribute("domaines", dao.domaines(filtre));
        return vue(htmx, restauration);
    }

    @GetMapping(value = "/domaines.geojson", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public String domainesGeoJson() {
        return dao.domainesGeoJson();
    }

    // ================================================================== domaines

    @GetMapping("/domaines/nouveau")
    public String nouveauDomaine(@RequestHeader(value = HX, required = false) String htmx,
                                 @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                                 Model model) {
        ficheDomaine(FormulaireDomaine.vide(), model);
        return vue(htmx, restauration);
    }

    @GetMapping("/domaines/{id}")
    public String domaine(@PathVariable long id,
                          @RequestHeader(value = HX, required = false) String htmx,
                          @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                          Model model) {
        ficheDomaine(dao.domaine(id).orElseThrow(() -> introuvable("Domaine")), model);
        return vue(htmx, restauration);
    }

    @PostMapping({"/domaines", "/domaines/{id}"})
    public String enregistrerDomaine(@PathVariable(required = false) Long id,
                                     @Validated @ModelAttribute("formulaire") FormulaireDomaine f, BindingResult controle,
                                     @RequestHeader(value = HX, required = false) String htmx,
                                     Model model, RedirectAttributes suite) {
        if (id != null && !id.equals(f.id())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (!controle.hasErrors()) {
            try {
                long enregistre = administration.enregistrerDomaine(f);
                suite.addFlashAttribute("message", f.estNouveau() ? "Domaine créé." : "Modifications enregistrées.");
                return "redirect:/admin/domaines/" + enregistre;
            } catch (ConflitDeModification e) {
                model.addAttribute("alerte", e.getMessage());
            } catch (RegleMetier e) {
                model.addAttribute("erreurs", Map.of(e.champ() == null ? "global" : e.champ(), e.getMessage()));
            }
        }
        model.addAttribute("erreurs", model.containsAttribute("erreurs") ? model.getAttribute("erreurs") : erreurs(controle));
        ficheDomaine(f, model);
        return vue(htmx, null);
    }

    @PostMapping("/domaines/{id}/supprimer")
    public String supprimerDomaine(@PathVariable long id, RedirectAttributes suite) {
        String nom = dao.nomDuDomaine(id).orElseThrow(() -> introuvable("Domaine"));
        try {
            administration.supprimerDomaine(id);
            suite.addFlashAttribute("message", nom + " a été supprimé.");
            return "redirect:/admin";
        } catch (RegleMetier e) {
            suite.addFlashAttribute("alerte", e.getMessage());
            return "redirect:/admin/domaines/" + id;
        }
    }

    private void ficheDomaine(FormulaireDomaine f, Model model) {
        model.addAttribute("vue", "domaine");
        model.addAttribute("mode", "admin-position");
        model.addAttribute("formulaire", f);
        model.addAttribute("fil", List.of(new Etape("Administration", "/admin")));
        if (f.longitude() != null && f.latitude() != null) {
            model.addAttribute("repere", f.longitude() + "," + f.latitude());
        }
        if (!f.estNouveau()) {
            model.addAttribute("cuvees", dao.cuveesDuDomaine(f.id()));
            model.addAttribute("exploitations", dao.exploitations(f.id(), null));
            model.addAttribute("appellationsParGroupe", parGroupe(dao.appellationsCadastrees()));
        }
        if (!model.containsAttribute("erreurs")) model.addAttribute("erreurs", Map.of());
    }

    // ================================================================== parcelles exploitées (sur la carte)

    @GetMapping("/domaines/{id}/parcelles")
    public String parcelles(@PathVariable long id, @RequestParam long appellation,
                            @RequestHeader(value = HX, required = false) String htmx,
                            @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                            Model model) {
        String nom = dao.nomDuDomaine(id).orElseThrow(() -> introuvable("Domaine"));
        String nomAppellation = dao.nomDAppellation(appellation).orElseThrow(() -> introuvable("Appellation"));
        List<Lignes.Exploitation> exploitations = dao.exploitations(id, appellation);

        model.addAttribute("vue", "parcelles");
        model.addAttribute("mode", "admin-parcelles");
        model.addAttribute("domaineId", id);
        model.addAttribute("domaineNom", nom);
        model.addAttribute("appellationId", appellation);
        model.addAttribute("appellationNom", nomAppellation);
        model.addAttribute("appellationsParGroupe", parGroupe(dao.appellationsCadastrees()));
        model.addAttribute("exploitations", exploitations);
        model.addAttribute("surfaceTotale", exploitations.stream()
                .map(Lignes.Exploitation::surfaceHa).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
        model.addAttribute("fil", List.of(new Etape("Administration", "/admin"), new Etape(nom, "/admin/domaines/" + id)));
        // le fragment (#…) change à chaque ajout ou retrait : la carte recharge les couleurs sans recadrer
        model.addAttribute("coucheParcelles", "/admin/domaines/%d/parcelles.geojson?appellation=%d#%d"
                .formatted(id, appellation, exploitations.hashCode()));
        model.addAttribute("adresseBasculer", "/admin/domaines/%d/parcelles/{parcelle}/basculer?appellation=%d"
                .formatted(id, appellation));
        return vue(htmx, restauration);
    }

    @GetMapping(value = "/domaines/{id}/parcelles.geojson", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<String> parcellesGeoJson(@PathVariable long id, @RequestParam long appellation) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(dao.parcellesGeoJson(id, appellation));
    }

    /** Clic sur une parcelle de la carte : renvoie le panneau à jour (la carte suit). */
    @PostMapping("/domaines/{id}/parcelles/{parcelle}/basculer")
    public String basculer(@PathVariable long id, @PathVariable long parcelle, @RequestParam long appellation,
                           Model model) {
        boolean ajoutee = administration.basculerExploitation(id, parcelle);
        model.addAttribute("message", ajoutee ? "Parcelle ajoutée." : "Parcelle retirée.");
        return parcelles(id, appellation, "true", null, model);
    }

    @PostMapping("/domaines/{id}/parcelles/{parcelle}/terminer")
    public String terminer(@PathVariable long id, @PathVariable long parcelle,
                           @RequestParam(required = false) Long appellation, RedirectAttributes suite) {
        administration.terminerExploitation(id, parcelle);
        suite.addFlashAttribute("message", "Parcelle retirée.");
        return appellation == null
                ? "redirect:/admin/domaines/" + id + "#parcelles"
                : "redirect:/admin/domaines/" + id + "/parcelles?appellation=" + appellation;
    }

    // ================================================================== cuvées

    @GetMapping("/domaines/{id}/cuvees/nouvelle")
    public String nouvelleCuvee(@PathVariable long id,
                                @RequestHeader(value = HX, required = false) String htmx,
                                @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                                Model model) {
        dao.nomDuDomaine(id).orElseThrow(() -> introuvable("Domaine"));
        ficheCuvee(FormulaireCuvee.pour(id), model);
        return vue(htmx, restauration);
    }

    @GetMapping("/cuvees/{id}")
    public String cuvee(@PathVariable long id,
                        @RequestHeader(value = HX, required = false) String htmx,
                        @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                        Model model) {
        ficheCuvee(dao.cuvee(id).orElseThrow(() -> introuvable("Cuvée")), model);
        return vue(htmx, restauration);
    }

    @PostMapping({"/cuvees", "/cuvees/{id}"})
    public String enregistrerCuvee(@PathVariable(required = false) Long id,
                                   @Validated @ModelAttribute("formulaire") FormulaireCuvee f, BindingResult controle,
                                   @RequestHeader(value = HX, required = false) String htmx,
                                   Model model, RedirectAttributes suite) {
        if (id != null && !id.equals(f.id())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (f.domaineId() == null || dao.nomDuDomaine(f.domaineId()).isEmpty()) throw introuvable("Domaine");
        if (!controle.hasErrors()) {
            try {
                long enregistree = administration.enregistrerCuvee(f);
                suite.addFlashAttribute("message", f.estNouvelle()
                        ? "Cuvée créée. Ajoutez maintenant ses millésimes et leurs prix." : "Modifications enregistrées.");
                return "redirect:/admin/cuvees/" + enregistree;
            } catch (ConflitDeModification e) {
                model.addAttribute("alerte", e.getMessage());
            } catch (RegleMetier e) {
                model.addAttribute("erreurs", Map.of(e.champ() == null ? "global" : e.champ(), e.getMessage()));
            }
        }
        model.addAttribute("erreurs", model.containsAttribute("erreurs") ? model.getAttribute("erreurs") : erreurs(controle));
        ficheCuvee(f, model);
        return vue(htmx, null);
    }

    @PostMapping("/cuvees/{id}/supprimer")
    public String supprimerCuvee(@PathVariable long id, RedirectAttributes suite) {
        FormulaireCuvee c = dao.cuvee(id).orElseThrow(() -> introuvable("Cuvée"));
        administration.supprimerCuvee(id);
        suite.addFlashAttribute("message", "« " + c.nom() + " » a été supprimée, avec ses millésimes et ses prix.");
        return "redirect:/admin/domaines/" + c.domaineId();
    }

    @PostMapping("/cuvees/{id}/prix")
    public String enregistrerPrix(@PathVariable long id,
                                  @Validated @ModelAttribute("nouveauPrix") FormulairePrix f, BindingResult controle,
                                  @RequestHeader(value = HX, required = false) String htmx,
                                  Model model, RedirectAttributes suite) {
        FormulaireCuvee cuvee = dao.cuvee(id).orElseThrow(() -> introuvable("Cuvée"));
        if (!controle.hasErrors()) {
            try {
                administration.enregistrerPrix(id, f);
                suite.addFlashAttribute("message", "Millésime " + f.annee() + " : prix enregistré.");
                return "redirect:/admin/cuvees/" + id + "#millesimes";
            } catch (RegleMetier e) {
                model.addAttribute("erreursPrix", Map.of(e.champ(), e.getMessage()));
            }
        }
        if (!model.containsAttribute("erreursPrix")) model.addAttribute("erreursPrix", erreurs(controle));
        ficheCuvee(cuvee, model);
        return vue(htmx, null);
    }

    @PostMapping("/cuvees/{id}/millesimes/{millesime}/supprimer")
    public String supprimerMillesime(@PathVariable long id, @PathVariable long millesime, RedirectAttributes suite) {
        administration.supprimerMillesime(id, millesime);
        suite.addFlashAttribute("message", "Millésime supprimé.");
        return "redirect:/admin/cuvees/" + id + "#millesimes";
    }

    @PostMapping("/cuvees/{id}/parts")
    public String enregistrerPart(@PathVariable long id,
                                  @Validated @ModelAttribute("nouvellePart") FormulairePart f, BindingResult controle,
                                  @RequestHeader(value = HX, required = false) String htmx,
                                  Model model, RedirectAttributes suite) {
        FormulaireCuvee cuvee = dao.cuvee(id).orElseThrow(() -> introuvable("Cuvée"));
        if (!controle.hasErrors()) {
            boolean exploitee = dao.parcellesDuDomaine(cuvee.domaineId()).stream()
                    .anyMatch(p -> p.id() == f.parcelleId());
            try {
                if (!exploitee) throw new RegleMetier("parcelleId", "Ce domaine n'exploite pas cette parcelle");
                administration.enregistrerPart(id, f);
                suite.addFlashAttribute("message", "Assemblage mis à jour.");
                return "redirect:/admin/cuvees/" + id + "#assemblage";
            } catch (RegleMetier e) {
                model.addAttribute("erreursPart", Map.of(e.champ(), e.getMessage()));
            }
        }
        if (!model.containsAttribute("erreursPart")) model.addAttribute("erreursPart", erreurs(controle));
        ficheCuvee(cuvee, model);
        return vue(htmx, null);
    }

    @PostMapping("/cuvees/{id}/parts/{parcelle}/supprimer")
    public String retirerPart(@PathVariable long id, @PathVariable long parcelle, RedirectAttributes suite) {
        administration.retirerPart(id, parcelle);
        suite.addFlashAttribute("message", "Parcelle retirée de l'assemblage.");
        return "redirect:/admin/cuvees/" + id + "#assemblage";
    }

    private void ficheCuvee(FormulaireCuvee f, Model model) {
        String domaine = dao.nomDuDomaine(f.domaineId()).orElseThrow(() -> introuvable("Domaine"));
        model.addAttribute("vue", "cuvee");
        model.addAttribute("mode", "admin-cuvee");
        model.addAttribute("formulaire", f);
        model.addAttribute("domaineNom", domaine);
        model.addAttribute("appellations", dao.nomsDAppellations());
        // la carte montre où se trouve le domaine
        dao.domaine(f.domaineId())
                .filter(d -> d.longitude() != null)
                .ifPresent(d -> model.addAttribute("repere", d.longitude() + "," + d.latitude()));
        model.addAttribute("fil", List.of(new Etape("Administration", "/admin"),
                new Etape(domaine, "/admin/domaines/" + f.domaineId())));
        if (!f.estNouvelle()) {
            List<Lignes.Part> parts = dao.parts(f.id());
            model.addAttribute("millesimes", dao.millesimes(f.id()));
            model.addAttribute("parts", parts);
            model.addAttribute("totalParts", parts.stream()
                    .map(Lignes.Part::partPct).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
            List<Lignes.Choix> parcellesDuDomaine = dao.parcellesDuDomaine(f.domaineId());
            model.addAttribute("parcellesDuDomaine", parcellesDuDomaine);
            model.addAttribute("parcellesParCommune", parGroupe(parcellesDuDomaine));
        }
        if (!model.containsAttribute("erreurs")) model.addAttribute("erreurs", Map.of());
        if (!model.containsAttribute("erreursPrix")) model.addAttribute("erreursPrix", Map.of());
        if (!model.containsAttribute("erreursPart")) model.addAttribute("erreursPart", Map.of());
    }

    // ==================================================================

    /** Toutes les pages de l'administration : l'onglet « Administration » de l'en-tête est actif. */
    @ModelAttribute("espaceAdmin")
    boolean espaceAdmin(jakarta.servlet.http.HttpServletResponse reponse) {
        // pages privées : jamais gardées par le navigateur ni par un cache intermédiaire
        reponse.setHeader("Cache-Control", "no-store");
        return true;
    }

    /** Choix rangés par groupe, dans l'ordre reçu (pour les optgroup des listes déroulantes). */
    private static Map<String, List<Lignes.Choix>> parGroupe(List<Lignes.Choix> choix) {
        Map<String, List<Lignes.Choix>> groupes = new LinkedHashMap<>();
        for (Lignes.Choix c : choix) groupes.computeIfAbsent(c.groupe(), g -> new java.util.ArrayList<>()).add(c);
        return groupes;
    }

    /** Premier message de chaque champ en erreur ; les erreurs d'objet sont rangées sous « global ». */
    // ================================================================== règles d'accord

    @GetMapping("/regles")
    public String regles(@RequestHeader(value = HX, required = false) String htmx,
                         @RequestHeader(value = HX_RESTAURATION, required = false) String restauration,
                         Model model) {
        pageDesRegles(model);
        return vue(htmx, restauration);
    }

    /** Après un refus, l'adresse affichée est celle du POST : la recharger ramène à la règle. */
    @GetMapping("/regles/{id}")
    public String revenirALaRegle(@PathVariable long id) {
        return "redirect:/admin/regles#regle-" + id;
    }

    @PostMapping("/regles/{id}")
    public String modifierRegle(@PathVariable long id,
                                @Validated @ModelAttribute("saisieRegle") FormulaireRegle f, BindingResult controle,
                                @RequestHeader(value = HX, required = false) String htmx,
                                Model model, RedirectAttributes suite) {
        RegleLisible r = dao.regle(id).orElseThrow(() -> introuvable("Règle"));
        if (!idConcorde(id, f)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (!controle.hasErrors()) {
            try {
                administration.modifierRegle(f);
                suite.addFlashAttribute("message", "Règle « " + r.code() + " » enregistrée : elle s’applique dès maintenant.");
                return "redirect:/admin/regles#regle-" + id;
            } catch (ConflitDeModification e) {
                model.addAttribute("alerte", e.getMessage());
            }
        }
        model.addAttribute("regleEnErreur", id);
        model.addAttribute("erreursRegle", erreurs(controle));
        pageDesRegles(model);
        return vue(htmx, null);
    }

    private static boolean idConcorde(long id, FormulaireRegle f) {
        return f.id() != null && f.id() == id;
    }

    private void pageDesRegles(Model model) {
        model.addAttribute("vue", "regles");
        model.addAttribute("mode", "admin-regles");
        model.addAttribute("fil", List.of(new Etape("Administration", "/admin")));
        model.addAttribute("regles", dao.regles());
    }

    private static Map<String, String> erreurs(BindingResult controle) {
        Map<String, String> erreurs = new LinkedHashMap<>();
        for (FieldError e : controle.getFieldErrors()) {
            String champ = "positionComplete".equals(e.getField()) ? "position"
                    : "poidsNonNul".equals(e.getField()) ? "poids" : e.getField();
            String message = e.isBindingFailure() ? "Valeur non reconnue" : e.getDefaultMessage();
            erreurs.putIfAbsent(champ, message);
        }
        controle.getGlobalErrors().forEach(e -> erreurs.putIfAbsent("global", e.getDefaultMessage()));
        return erreurs;
    }

    private static String vue(String htmx, String restauration) {
        return htmx != null && restauration == null ? PANNEAU : PAGE;
    }

    private static ResponseStatusException introuvable(String quoi) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, quoi + " introuvable");
    }
}
