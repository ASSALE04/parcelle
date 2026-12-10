package fr.parcelle.accords;

import java.util.List;

/** Ce qui compte d'un vin pour un accord : couleur, sucre, acidité, tanins, corps (1 à 5), arômes, région (slug). */
public record ProfilVin(String couleur, int sucre, int acidite, int tanins, int corps, List<String> aromes,
                        String region) {
    public ProfilVin {
        aromes = aromes == null ? List.of() : List.copyOf(aromes);
    }
}
