package fr.parcelle.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Saisie d'une cuvée ; version : verrou optimiste. */
public record FormulaireCuvee(
        Long id,
        Integer version,
        @NotNull(message = "Domaine inconnu")
        Long domaineId,
        @NotBlank(message = "Choisissez l'appellation dans la liste")
        String appellation,
        @NotBlank(message = "Le nom est obligatoire")
        @Size(max = 120, message = "120 caractères au plus")
        String nom,
        @NotNull(message = "Choisissez la couleur")
        @Pattern(regexp = "ROUGE|BLANC|ROSE|EFFERVESCENT|MOELLEUX|LIQUOREUX", message = "Couleur inconnue")
        String couleur,
        @Size(max = 2000, message = "2 000 caractères au plus")
        String description) {

    public FormulaireCuvee {
        nom = FormulaireDomaine.propre(nom);
        appellation = FormulaireDomaine.propre(appellation);
        description = FormulaireDomaine.propre(description);
    }

    public static FormulaireCuvee pour(long domaineId) {
        return new FormulaireCuvee(null, null, domaineId, "", "", "ROUGE", null);
    }

    public boolean estNouvelle() {
        return id == null;
    }
}
