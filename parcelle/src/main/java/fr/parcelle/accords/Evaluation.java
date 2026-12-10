package fr.parcelle.accords;

import java.util.Comparator;
import java.util.List;

/** Le verdict sur un couple vin-plat : score total et raisons, les plus fortes d'abord. */
public record Evaluation(double score, List<Raison> raisons) {

    public static final double SEUIL_BON = 2;

    public Evaluation {
        raisons = raisons.stream().sorted(Comparator.comparingDouble((Raison r) -> -Math.abs(r.poids()))).toList();
    }

    /** La même évaluation, avec une raison de plus (l'avis des visiteurs, par exemple). */
    public Evaluation avec(java.util.Optional<Raison> raison) {
        if (raison.isEmpty()) return this;
        List<Raison> toutes = new java.util.ArrayList<>(raisons);
        toutes.add(raison.get());
        return new Evaluation(score + raison.get().poids(), toutes);
    }

    public String niveau() {
        if (score >= 6) return "Accord remarquable";
        if (score >= 4) return "Très bon accord";
        if (score >= SEUIL_BON) return "Bon accord";
        if (score >= 0) return "Accord possible";
        return "À éviter";
    }

    /** 1 à 3, pour l'affichage (trois points). */
    public int points() {
        return score >= 6 ? 3 : score >= 4 ? 2 : 1;
    }

    public List<Raison> pour() {
        return raisons.stream().filter(Raison::favorable).toList();
    }

    public List<Raison> contre() {
        return raisons.stream().filter(r -> !r.favorable()).toList();
    }
}
