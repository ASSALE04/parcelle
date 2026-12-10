package fr.parcelle.accords;

import java.util.Optional;

/** « SI le vin … ET le plat … ALORS poids », lue dans la table regle_accord. */
public record RegleParametree(String code, String vinAttribut, String vinOperateur, String vinValeur,
                              String platAttribut, String platOperateur, String platValeur,
                              double poids, String explication) implements CritereAccord {

    @Override
    public Optional<Raison> evaluer(ProfilVin vin, ProfilPlat plat) {
        boolean cote_vin = switch (vinAttribut) {
            case "COULEUR" -> comparer(vin.couleur(), vinOperateur, vinValeur);
            case "SUCRE" -> comparer(vin.sucre(), vinOperateur, vinValeur);
            case "ACIDITE" -> comparer(vin.acidite(), vinOperateur, vinValeur);
            case "TANINS" -> comparer(vin.tanins(), vinOperateur, vinValeur);
            case "CORPS" -> comparer(vin.corps(), vinOperateur, vinValeur);
            case "AROME" -> vin.aromes().stream().anyMatch(a -> a.equalsIgnoreCase(vinValeur));
            default -> false;
        };
        if (!cote_vin) return Optional.empty();
        boolean cote_plat = switch (platAttribut) {
            case "CATEGORIE" -> comparer(plat.categorie(), platOperateur, platValeur);
            case "PROTEINE" -> comparer(plat.proteine(), platOperateur, platValeur);
            case "CUISSON" -> comparer(plat.cuisson(), platOperateur, platValeur);
            case "GRAS" -> comparer(plat.gras(), platOperateur, platValeur);
            case "SUCRE" -> comparer(plat.sucre(), platOperateur, platValeur);
            case "INTENSITE" -> comparer(plat.intensite(), platOperateur, platValeur);
            default -> false;
        };
        return cote_plat ? Optional.of(new Raison(explication, poids)) : Optional.empty();
    }

    private static boolean comparer(String valeur, String operateur, String attendu) {
        return "=".equals(operateur) && attendu.equals(valeur);
    }

    private static boolean comparer(int valeur, String operateur, String attendu) {
        int a = Integer.parseInt(attendu);
        return switch (operateur) {
            case "=" -> valeur == a;
            case ">=" -> valeur >= a;
            case "<=" -> valeur <= a;
            default -> false;
        };
    }
}
