package fr.parcelle.admin;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Saisie d'un domaine. La position (longitude, latitude) se place d'un clic sur la carte.
 * version : verrou optimiste (deux administrateurs ne s'écrasent pas sans le savoir).
 */
public record FormulaireDomaine(
        Long id,
        Integer version,
        @NotBlank(message = "Le nom est obligatoire")
        @Size(max = 120, message = "120 caractères au plus")
        String nom,
        @Size(max = 200, message = "200 caractères au plus")
        String adresse,
        @Pattern(regexp = "[0-9]{5}", message = "Cinq chiffres, par exemple 21640")
        String codePostal,
        @Size(max = 80, message = "80 caractères au plus")
        String commune,
        @Pattern(regexp = "https?://[^\\s]+", message = "Adresse complète, commençant par https://")
        @Size(max = 200, message = "200 caractères au plus")
        String siteWeb,
        @DecimalMin(value = "-5.5", message = "Hors de la France métropolitaine")
        @DecimalMax(value = "10", message = "Hors de la France métropolitaine")
        Double longitude,
        @DecimalMin(value = "41", message = "Hors de la France métropolitaine")
        @DecimalMax(value = "51.5", message = "Hors de la France métropolitaine")
        Double latitude) {

    public FormulaireDomaine {
        nom = propre(nom);
        adresse = propre(adresse);
        codePostal = propre(codePostal);
        commune = propre(commune);
        siteWeb = propre(siteWeb);
    }

    public static FormulaireDomaine vide() {
        return new FormulaireDomaine(null, null, "", null, null, null, null, null, null);
    }

    public boolean estNouveau() {
        return id == null;
    }

    @AssertTrue(message = "Cliquez sur la carte pour placer le domaine, ou laissez la position vide")
    public boolean isPositionComplete() {
        return (longitude == null) == (latitude == null);
    }

    static String propre(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
