package fr.parcelle.admin;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

/** Une règle d'accord telle que l'administration la montre : sa condition en clair, son poids, sa phrase. */
public record RegleLisible(long id, int version, String code, String vinAttribut, String vinOperateur, String vinValeur,
                           String platAttribut, String platOperateur, String platValeur, BigDecimal poids,
                           String explication, boolean active, OffsetDateTime modifieeLe) {

    private static final Map<String, String> ATTRIBUTS = Map.ofEntries(
            Map.entry("COULEUR", "couleur"), Map.entry("SUCRE", "sucre"), Map.entry("ACIDITE", "acidité"),
            Map.entry("TANINS", "tanins"), Map.entry("CORPS", "corps"), Map.entry("AROME", "arômes"),
            Map.entry("CATEGORIE", "catégorie"), Map.entry("PROTEINE", "protéine"), Map.entry("CUISSON", "cuisson"),
            Map.entry("GRAS", "gras"), Map.entry("INTENSITE", "intensité"));

    private static final Map<String, String> VALEURS = Map.ofEntries(
            Map.entry("ROUGE", "rouge"), Map.entry("BLANC", "blanc"), Map.entry("ROSE", "rosé"),
            Map.entry("EFFERVESCENT", "effervescent"), Map.entry("MOELLEUX", "moelleux"), Map.entry("LIQUOREUX", "liquoreux"),
            Map.entry("ENTREE", "entrée"), Map.entry("PLAT", "plat"), Map.entry("FROMAGE", "fromage"), Map.entry("DESSERT", "dessert"),
            Map.entry("VIANDE_ROUGE", "viande rouge"), Map.entry("VIANDE_BLANCHE", "viande blanche"), Map.entry("GIBIER", "gibier"),
            Map.entry("POISSON", "poisson"), Map.entry("CRUSTACE", "fruits de mer"), Map.entry("VEGETAL", "légumes"),
            Map.entry("AUCUNE", "aucune"), Map.entry("CRU", "cru"), Map.entry("VAPEUR", "vapeur"), Map.entry("POCHE", "poché"),
            Map.entry("GRILLE", "grillé"), Map.entry("ROTI", "rôti"), Map.entry("MIJOTE", "mijoté"), Map.entry("FRIT", "frit"));

    /** « tanins ≥ 4 » */
    public String conditionVin() {
        return condition(vinAttribut, vinOperateur, vinValeur);
    }

    /** « protéine : poisson » */
    public String conditionPlat() {
        return condition(platAttribut, platOperateur, platValeur);
    }

    public boolean favorable() {
        return poids.signum() > 0;
    }

    private static String condition(String attribut, String operateur, String valeur) {
        String a = ATTRIBUTS.getOrDefault(attribut, attribut.toLowerCase());
        String v = VALEURS.getOrDefault(valeur, valeur);
        return switch (operateur) {
            case ">=" -> a + " ≥ " + v;
            case "<=" -> a + " ≤ " + v;
            case "CONTIENT" -> a + " : " + v;
            default -> a + " : " + v;
        };
    }
}
