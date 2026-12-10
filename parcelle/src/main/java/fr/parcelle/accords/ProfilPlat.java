package fr.parcelle.accords;

/** Un plat et ce qui compte pour l'accord : protéine, cuisson, gras, sucre, intensité (1 à 5). */
public record ProfilPlat(long id, String nom, String categorie, String proteine, String cuisson,
                         int gras, int sucre, int intensite, String regionSlug) {

    /** « viande rouge · mijoté · riche », pour présenter le plat. */
    public String description() {
        String p = switch (proteine) {
            case "VIANDE_ROUGE" -> "viande rouge";
            case "VIANDE_BLANCHE" -> "viande blanche";
            case "GIBIER" -> "gibier";
            case "POISSON" -> "poisson";
            case "CRUSTACE" -> "fruits de mer";
            case "FROMAGE" -> "fromage";
            case "VEGETAL" -> "légumes";
            default -> null;
        };
        String c = switch (cuisson) {
            case "CRU" -> "cru";
            case "VAPEUR" -> "vapeur";
            case "POCHE" -> "poché";
            case "GRILLE" -> "grillé";
            case "ROTI" -> "rôti";
            case "MIJOTE" -> "mijoté";
            case "FRIT" -> "poêlé ou frit";
            default -> null;
        };
        String i = intensite >= 4 ? "puissant" : intensite <= 2 ? "délicat" : null;
        String g = gras >= 4 ? "riche" : null;
        String s = sucre >= 3 ? "sucré" : null;
        return java.util.stream.Stream.of(p, c, i, g, s).filter(java.util.Objects::nonNull)
                .reduce((a, b) -> a + " · " + b).orElse("");
    }
}
