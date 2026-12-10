package fr.parcelle.catalogue;

import java.math.BigDecimal;

/** Une cuvée dans une liste : de quoi la reconnaître et situer son prix. */
public record CuveeResume(long cuveeId, String cuveeNom, String domaineNom, String appellationNom,
                          String couleur, BigDecimal prixMin, BigDecimal prixMax, int nbMillesimes) {
}
