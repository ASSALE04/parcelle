package fr.parcelle.accords;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

/**
 * Conseille des vins pour un plat, et des plats pour un vin.
 * Chaque couple vin-plat passe par tous les critères ; le score est la somme de leurs poids.
 */
@Service
public class Sommelier {

    /** Au plus deux cuvées d'une même appellation : on conseille des vins variés. */
    private static final int PAR_APPELLATION = 2;

    private final AccordDao dao;

    public Sommelier(AccordDao dao) {
        this.dao = dao;
    }

    public record VinConseille(VinCandidat vin, Evaluation evaluation) {
    }

    public record StyleConseille(Style style, Evaluation evaluation) {
    }

    public record PlatConseille(ProfilPlat plat, Evaluation evaluation) {
    }

    /** Ce que le sommelier dit d'un plat : styles conseillés, cuvées du catalogue, styles à éviter. */
    public record Conseil(ProfilPlat plat, List<StyleConseille> styles, List<VinConseille> vins,
                          List<StyleConseille> aEviter, List<Long> regions) {
    }

    public Evaluation evaluer(ProfilVin vin, ProfilPlat plat, List<CritereAccord> criteres) {
        List<Raison> raisons = new ArrayList<>();
        for (CritereAccord c : criteres) c.evaluer(vin, plat).ifPresent(raisons::add);
        double score = raisons.stream().mapToDouble(Raison::poids).sum();
        return new Evaluation(score, raisons);
    }

    public Conseil conseiller(ProfilPlat plat, String couleur, BigDecimal prixMax, int nombre,
                              Map<Long, AvisDao.Bilan> avis) {
        List<CritereAccord> criteres = criteres();

        // Styles : les meilleurs (un par libellé), et ceux à éviter
        List<StyleConseille> styles = dao.styles().stream()
                .map(s -> new StyleConseille(s, evaluer(s.profil(), plat, criteres)))
                .sorted(Comparator.comparingDouble((StyleConseille s) -> -s.evaluation().score()))
                .toList();
        List<StyleConseille> conseilles = styles.stream()
                .filter(s -> s.evaluation().score() >= Evaluation.SEUIL_BON)
                .filter(unParRegion()).limit(4).toList();
        List<StyleConseille> aEviter = styles.stream()
                .filter(s -> s.evaluation().score() < 0)
                .sorted(Comparator.comparingDouble(s -> s.evaluation().score()))
                .limit(3).toList();

        // Cuvées du catalogue
        Map<Long, Integer> parAppellation = new HashMap<>();
        List<VinConseille> vins = new ArrayList<>();
        dao.vinsDuCatalogue().stream()
                .filter(v -> deLaCouleur(v.couleur(), couleur))
                .filter(v -> prixMax == null || v.prixMin().compareTo(prixMax) <= 0)
                .map(v -> new VinConseille(v, evaluer(v.profil(), plat, criteres)
                        .avec(AvisDesVisiteurs.raison(avis.get(v.cuveeId())))))
                .filter(v -> v.evaluation().score() >= Evaluation.SEUIL_BON)
                .sorted(Comparator.comparingDouble((VinConseille v) -> -v.evaluation().score())
                        .thenComparing(v -> v.vin().prixMin()))
                .forEach(v -> {
                    int deja = parAppellation.merge(v.vin().appellationId(), 1, Integer::sum);
                    if (deja <= PAR_APPELLATION && vins.size() < nombre) vins.add(v);
                });

        Set<Long> regions = new LinkedHashSet<>();
        vins.forEach(v -> regions.addAll(List.of(v.vin().regions())));
        return new Conseil(plat, conseilles, vins, aEviter, List.copyOf(regions));
    }

    /** Les plats qui vont le mieux avec un vin. */
    public List<PlatConseille> platsPour(ProfilVin vin, int nombre) {
        List<CritereAccord> criteres = criteres();
        return dao.plats().stream()
                .map(p -> new PlatConseille(p, evaluer(vin, p, criteres)))
                .filter(p -> p.evaluation().score() >= Evaluation.SEUIL_BON)
                .sorted(Comparator.comparingDouble((PlatConseille p) -> -p.evaluation().score()))
                .limit(nombre)
                .toList();
    }

    /** Un seul style par région (le meilleur) : Bordeaux, Médoc et Graves ne prennent pas trois places. */
    private static java.util.function.Predicate<StyleConseille> unParRegion() {
        Set<String> vues = new java.util.HashSet<>();
        return s -> vues.add(s.style().profil().region() != null ? s.style().profil().region() : s.style().libelle());
    }

    /** Le filtre « DOUX » retient moelleux et liquoreux ; sinon la couleur doit être exactement celle demandée. */
    static boolean deLaCouleur(String couleurDuVin, String filtre) {
        if (filtre == null) return true;
        if ("DOUX".equals(filtre)) return "MOELLEUX".equals(couleurDuVin) || "LIQUOREUX".equals(couleurDuVin);
        return filtre.equals(couleurDuVin);
    }

    private List<CritereAccord> criteres() {
        List<CritereAccord> criteres = new ArrayList<>(dao.reglesActives());
        criteres.addAll(Comparaisons.toutes());
        return criteres;
    }
}
