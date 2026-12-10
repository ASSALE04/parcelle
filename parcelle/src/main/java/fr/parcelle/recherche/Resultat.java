package fr.parcelle.recherche;

import java.math.BigDecimal;

/** Une bouteille trouvée : une cuvée dans un millésime, avec son prix courant. */
public record Resultat(long millesimeId, int annee, long cuveeId, String cuveeNom, String couleur,
                       String domaineNom, String appellationNom, BigDecimal prix) {
}
