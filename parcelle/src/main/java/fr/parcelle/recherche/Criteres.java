package fr.parcelle.recherche;

import java.math.BigDecimal;
import java.util.List;

/**
 * Critères d'une recherche (énoncé, étape ii) : texte (appellation, domaine ou cuvée), millésime,
 * fourchette de prix, couleur et périmètre (zones choisies sur la carte).
 * Tous facultatifs : sans critère, on obtient tous les vins.
 */
public record Criteres(String texte, Integer annee, BigDecimal prixMin, BigDecimal prixMax,
                       String couleur, List<Long> zones, Tri tri, int nombre) {

    public static final int PAR_PAGE = 30;
    public static final int MAXIMUM = 300;

    public enum Tri {
        PRIX_CROISSANT("Prix croissant"),
        PRIX_DECROISSANT("Prix décroissant"),
        MILLESIME_RECENT("Millésime le plus récent"),
        NOM("Nom de la cuvée");

        private final String libelle;

        Tri(String libelle) {
            this.libelle = libelle;
        }

        public String libelle() {
            return libelle;
        }
    }

    /** Valeur du filtre qui regroupe les vins sucrés : moelleux et liquoreux. */
    public static final String DOUX = "DOUX";

    /** Les couleurs en base que désigne le filtre : « DOUX » en recouvre deux. */
    public List<String> couleurs() {
        if (couleur == null) return List.of();
        return DOUX.equals(couleur) ? List.of("MOELLEUX", "LIQUOREUX") : List.of(couleur);
    }

    /** Remet les critères en forme : espaces superflus, bornes de prix inversées, nombre borné. */
    public Criteres {
        texte = texte == null || texte.isBlank() ? null : texte.strip();
        couleur = couleur == null || couleur.isBlank() ? null : couleur;
        zones = zones == null ? List.of() : zones.stream().distinct().toList();
        tri = tri == null ? Tri.PRIX_CROISSANT : tri;
        if (prixMin != null && prixMax != null && prixMin.compareTo(prixMax) > 0) {
            BigDecimal echange = prixMin;    // l'utilisateur a saisi les bornes à l'envers : on les remet dans l'ordre
            prixMin = prixMax;
            prixMax = echange;
        }
        nombre = Math.clamp(nombre <= 0 ? PAR_PAGE : nombre, PAR_PAGE, MAXIMUM);
    }

    public boolean maximumAtteint() {
        return nombre >= MAXIMUM;
    }

    public boolean aDesFiltres() {
        return texte != null || annee != null || prixMin != null || prixMax != null || couleur != null || !zones.isEmpty();
    }
}
