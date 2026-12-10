package fr.parcelle.accords;

/** Une raison de l'accord (poids positif) ou une réserve (poids négatif), en une phrase. */
public record Raison(String texte, double poids) {
    public boolean favorable() {
        return poids > 0;
    }
}
