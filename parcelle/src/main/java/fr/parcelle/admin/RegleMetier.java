package fr.parcelle.admin;

/**
 * Une opération refusée par une règle du métier (cuvée en double, assemblage au-delà de 100 %…).
 * champ : le champ du formulaire concerné, ou null si le message vaut pour tout l'écran.
 */
public class RegleMetier extends RuntimeException {

    private final String champ;

    public RegleMetier(String champ, String message) {
        super(message);
        this.champ = champ;
    }

    public String champ() {
        return champ;
    }
}
