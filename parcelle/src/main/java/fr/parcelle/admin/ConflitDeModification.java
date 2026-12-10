package fr.parcelle.admin;

/** La fiche a changé depuis son ouverture (verrou optimiste) : on ne l'écrase pas. */
public class ConflitDeModification extends RuntimeException {
    public ConflitDeModification() {
        super("Cette fiche a été modifiée entre-temps, dans un autre onglet ou par un autre administrateur.");
    }
}
