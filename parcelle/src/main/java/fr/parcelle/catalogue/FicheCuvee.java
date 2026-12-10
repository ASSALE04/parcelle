package fr.parcelle.catalogue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Tout ce que la fiche d'une cuvée affiche. */
public record FicheCuvee(long id, String nom, String couleur, String description,
                         long domaineId, String domaineNom, String adresse, String codePostal, String commune,
                         long appellationId, String appellationNom, String appellationType,
                         List<PrixMillesime> millesimes) {

    /** Prix courant d'un millésime (dernière observation, bouteille 75 cl). */
    public record PrixMillesime(int annee, BigDecimal prix, String source, LocalDate observeLe) {
    }

    public String typeAppellationLisible() {
        return switch (appellationType) {
            case "REGIONALE" -> "Appellation régionale";
            case "SOUS_REGIONALE" -> "Appellation sous-régionale";
            case "COMMUNALE" -> "Appellation communale";
            case "PREMIER_CRU" -> "Premier cru";
            case "GRAND_CRU" -> "Grand cru";
            default -> appellationType;
        };
    }

    public FicheCuvee avecMillesimes(List<PrixMillesime> liste) {
        return new FicheCuvee(id, nom, couleur, description, domaineId, domaineNom, adresse, codePostal, commune,
                appellationId, appellationNom, appellationType, liste);
    }

    /** Prix le plus bas et le plus haut parmi les millésimes (null si aucun prix connu). */
    public BigDecimal prixMin() {
        return millesimesAvecPrix().stream().map(PrixMillesime::prix).min(BigDecimal::compareTo).orElse(null);
    }

    public BigDecimal prixMax() {
        return millesimesAvecPrix().stream().map(PrixMillesime::prix).max(BigDecimal::compareTo).orElse(null);
    }

    private List<PrixMillesime> millesimesAvecPrix() {
        return millesimes == null ? List.of()
                : millesimes.stream().filter(m -> m.prix() != null).toList();
    }

    // ------------------------------------------------------------------
    // Courbe « prix par millésime », dessinée en SVG par le template
    // ------------------------------------------------------------------
    public static final int LARGEUR = 320;
    public static final int HAUTEUR = 120;
    private static final int MARGE_X = 10;
    private static final int MARGE_HAUT = 14;
    private static final int MARGE_BAS = 24;   // place des années sous la courbe

    /** Un point de la courbe, en coordonnées SVG. */
    public record Point(double x, double y, int annee, BigDecimal prix) {
    }

    /** trace : la ligne ; aire : la surface sous la ligne ; vide si moins de deux millésimes ont un prix. */
    public record Courbe(String trace, String aire, List<Point> points, double basY) {
        public int largeur() { return LARGEUR; }

        public int hauteur() { return HAUTEUR; }

        public boolean estVide() {
            return points.size() < 2;
        }
    }

    public Courbe courbe() {
        List<PrixMillesime> liste = millesimesAvecPrix().stream()
                .sorted(java.util.Comparator.comparingInt(PrixMillesime::annee))
                .toList();
        double basY = HAUTEUR - MARGE_BAS;
        if (liste.size() < 2) {
            return new Courbe("", "", List.of(), basY);
        }
        int anneeMin = liste.getFirst().annee();
        int anneeMax = liste.getLast().annee();
        double prixMin = prixMin().doubleValue();
        double prixMax = prixMax().doubleValue();
        double etendue = Math.max(prixMax - prixMin, 1);
        // un peu d'air au-dessus et au-dessous pour que la courbe ne touche pas les bords
        double bas = prixMin - etendue * 0.15;
        double haut = prixMax + etendue * 0.15;

        List<Point> points = liste.stream().map(m -> new Point(
                MARGE_X + (double) (m.annee() - anneeMin) / Math.max(anneeMax - anneeMin, 1) * (LARGEUR - 2 * MARGE_X),
                MARGE_HAUT + (haut - m.prix().doubleValue()) / (haut - bas) * (basY - MARGE_HAUT),
                m.annee(), m.prix())).toList();

        StringBuilder trace = new StringBuilder();
        for (Point p : points) {
            trace.append(trace.isEmpty() ? "M" : " L").append(arrondi(p.x())).append(' ').append(arrondi(p.y()));
        }
        String aire = trace + " L" + arrondi(points.getLast().x()) + ' ' + arrondi(basY)
                + " L" + arrondi(points.getFirst().x()) + ' ' + arrondi(basY) + " Z";
        return new Courbe(trace.toString(), aire, points, basY);
    }

    private static String arrondi(double v) {
        return String.valueOf(Math.round(v * 10) / 10.0);
    }
}
