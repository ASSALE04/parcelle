package fr.parcelle.admin;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Lignes affichées par les écrans d'administration (lecture seule). */
public final class Lignes {

    private Lignes() {
    }

    public record Chiffres(long domaines, long cuvees, long millesimes, long parcellesExploitees) {
    }

    public record Domaine(long id, String nom, String commune, long cuvees, long parcelles) {
    }

    public record Cuvee(long id, String nom, String couleur, String appellation, long millesimes,
                        BigDecimal prixMin, BigDecimal prixMax) {
    }

    /** prixDuJour : vrai si le prix courant a été saisi aujourd'hui (il remplace alors celui du jour). */
    public record Millesime(long id, int annee, BigDecimal prix, LocalDate observeLe, String source) {
        public boolean prixDuJour() {
            return LocalDate.now().equals(observeLe);
        }
    }

    public record Exploitation(long parcelleId, String reference, String commune, String lieuDit,
                               BigDecimal surfaceHa, LocalDate depuis) {
    }

    public record Part(long parcelleId, String reference, String commune, String lieuDit, BigDecimal partPct) {
    }

    /** Une entrée de liste déroulante ; groupe : intitulé de l'optgroup. */
    public record Choix(long id, String libelle, String groupe) {
    }
}
