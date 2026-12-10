package fr.parcelle.recherche;

import java.util.List;

/** Une page de résultats et le nombre total de bouteilles correspondantes. */
public record Resultats(List<Resultat> lignes, long total) {

    public boolean aUneSuite() {
        return total > lignes.size();
    }
}
