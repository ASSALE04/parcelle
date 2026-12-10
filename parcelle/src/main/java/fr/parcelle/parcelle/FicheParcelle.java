package fr.parcelle.parcelle;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Ce qu'affiche un clic sur une parcelle (étape ii de l'énoncé) :
 * où elle est, sous quelles appellations, qui l'exploite et quels vins en sont issus.
 */
public record FicheParcelle(long id, String refCadastre, BigDecimal surfaceHa, String terroir, String commune,
                            List<AppellationDeParcelle> appellations,
                            List<Exploitant> exploitants,
                            List<CuveeDeParcelle> cuvees) {

    public record AppellationDeParcelle(long id, String nom, String type) {
        public String typeLisible() {
            return switch (type) {
                case "REGIONALE" -> "régionale";
                case "SOUS_REGIONALE" -> "sous-régionale";
                case "COMMUNALE" -> "communale";
                case "PREMIER_CRU" -> "premier cru";
                case "GRAND_CRU" -> "grand cru";
                default -> type;
            };
        }
    }

    public record Exploitant(long domaineId, String nom, String adresse, String codePostal, String commune,
                             BigDecimal surfaceHa, LocalDate depuis) {
    }

    public record CuveeDeParcelle(long cuveeId, String nom, String domaineNom, String couleur, BigDecimal partPct,
                                  BigDecimal prixMin, BigDecimal prixMax, Integer dernierMillesime) {
    }

    /** Référence cadastrale lisible : « 21716 000 AB 0123 » → « section AB n° 123 ». */
    /** L'appellation la plus précise, puis les autres appellations non régionales. */
    public List<AppellationDeParcelle> appellationsEssentielles() {
        return java.util.stream.IntStream.range(0, appellations.size())
                .filter(i -> i == 0 || !"REGIONALE".equals(appellations.get(i).type()))
                .mapToObj(appellations::get).toList();
    }

    /** Les replis régionaux (Bourgogne, Crémant de Bourgogne…), affichés repliés. */
    public List<AppellationDeParcelle> appellationsRegionales() {
        return appellations.stream().skip(1).filter(a -> "REGIONALE".equals(a.type())).toList();
    }

    /** Référence courte, « A-43 » : section et numéro. */
    public String referenceCourte() {
        if (refCadastre == null || refCadastre.length() != 14) {
            return refCadastre;
        }
        return refCadastre.substring(8, 10).replaceFirst("^0+", "") + "-" + Integer.parseInt(refCadastre.substring(10));
    }

    public String referenceLisible() {
        if (refCadastre == null || refCadastre.length() != 14) {
            return refCadastre;
        }
        return "section " + refCadastre.substring(8, 10).replaceFirst("^0+", "")
                + " n° " + Integer.parseInt(refCadastre.substring(10));
    }

    FicheParcelle avec(List<AppellationDeParcelle> a, List<Exploitant> e, List<CuveeDeParcelle> c) {
        return new FicheParcelle(id, refCadastre, surfaceHa, terroir, commune, a, e, c);
    }
}
