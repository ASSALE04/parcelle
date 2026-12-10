package fr.parcelle.geo;

/**
 * Une zone de la carte (région, sous-région, appellation, terroir…), telle que la navigation l'affiche.
 *
 * @param aEnfants      vrai si la zone peut être « descendue » (elle a des sous-zones)
 * @param appellationId appellation représentée par la zone, s'il y en a une
 * @param terroirId     terroir (lieu-dit) représenté par la zone, s'il y en a un
 */
public record Zone(long id, Long parentId, String niveau, String libelle, String slug, boolean aEnfants,
                   Long appellationId, Long terroirId) {

    /** Libellé lisible du niveau, pour l'interface. */
    public String niveauLisible() {
        return switch (niveau) {
            case "REGION" -> "Région";
            case "SOUS_REGION" -> "Sous-région";
            case "APPELLATION" -> "Appellation";
            case "VILLAGE" -> "Village";
            case "TERROIR" -> "Lieu-dit";
            default -> niveau;
        };
    }
}
