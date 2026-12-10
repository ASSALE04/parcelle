package fr.parcelle.accords;

import java.math.BigDecimal;

/** Une cuvée du catalogue, avec son profil effectif (le sien, celui de son appellation ou de son style). */
public record VinCandidat(long cuveeId, String nom, String couleur, String domaineNom, long appellationId,
                          String appellationNom, BigDecimal prixMin, BigDecimal prixMax, Integer dernierMillesime,
                          String style, String cepages, ProfilVin profil, Long[] regions) {
}
