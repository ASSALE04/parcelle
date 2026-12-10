package fr.parcelle.admin;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/** Part d'une parcelle dans l'assemblage d'une cuvée. */
public record FormulairePart(
        @NotNull(message = "Choisissez la parcelle")
        Long parcelleId,
        @NotNull(message = "Part ?")
        @DecimalMin(value = "0.01", message = "Part positive")
        @DecimalMax(value = "100", message = "100 % au plus")
        @Digits(integer = 3, fraction = 2, message = "Deux décimales au plus")
        BigDecimal partPct) {
}
