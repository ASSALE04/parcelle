package fr.parcelle.accords;

import java.util.Optional;

import fr.parcelle.accords.AvisDao.Bilan;

/**
 * Ce que les visiteurs pensent d'un accord pèse sur le score, avec mesure :
 * rien sous trois avis, au plus 1,5 point dans un sens ou dans l'autre, et rien si les avis sont partagés.
 */
public final class AvisDesVisiteurs {

    public static final int MINIMUM = 3;
    public static final double POIDS_MAX = 1.5;

    private AvisDesVisiteurs() {
    }

    public static Optional<Raison> raison(Bilan bilan) {
        if (bilan == null || bilan.total() < MINIMUM) return Optional.empty();
        double tendance = (double) (bilan.pour() - bilan.contre()) / bilan.total();   // de -1 à 1
        if (Math.abs(tendance) < 1.0 / 3) return Optional.empty();
        String compte = " (" + bilan.pour() + " pour, " + bilan.contre() + " contre).";
        return Optional.of(tendance > 0
                ? new Raison("Les visiteurs approuvent cet accord" + compte, POIDS_MAX * tendance)
                : new Raison("Les visiteurs sont réservés sur cet accord" + compte, POIDS_MAX * tendance));
    }
}
