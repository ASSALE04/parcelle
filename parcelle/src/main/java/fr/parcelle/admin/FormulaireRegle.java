package fr.parcelle.admin;

import java.math.BigDecimal;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Ce que l'administration peut changer d'une règle d'accord : son poids, sa phrase, son activation.
 * La condition (« si le vin… et le plat… ») reste celle de la migration : la changer, c'est écrire une autre règle.
 */
public record FormulaireRegle(
        Long id,
        Integer version,
        @NotNull(message = "Poids ?")
        @DecimalMin(value = "-5", message = "Entre −5 et 5")
        @DecimalMax(value = "5", message = "Entre −5 et 5")
        @Digits(integer = 1, fraction = 2, message = "Deux décimales au plus")
        BigDecimal poids,
        @NotBlank(message = "La phrase montrée au visiteur ?")
        @Size(max = 240, message = "240 caractères au plus")
        String explication,
        Boolean active) {

    /** Une case décochée n'envoie rien : absent veut dire inactive. */
    public boolean estActive() {
        return Boolean.TRUE.equals(active);
    }

    @AssertTrue(message = "Un poids nul ne dit rien : désactivez plutôt la règle")
    public boolean isPoidsNonNul() {
        return poids == null || poids.signum() != 0;
    }
}
