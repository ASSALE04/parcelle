package fr.parcelle.admin;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Un millésime et le prix d'une bouteille, tel que le domaine le pratique aujourd'hui. */
public record FormulairePrix(
        @NotNull(message = "Année ?")
        @Min(value = 1900, message = "Entre 1900 et l'an prochain")
        @Max(value = 2100, message = "Entre 1900 et l'an prochain")
        Integer annee,
        @NotNull(message = "Prix ?")
        @DecimalMin(value = "0.01", message = "Prix positif")
        @DecimalMax(value = "100000", message = "100 000 € au plus")
        @Digits(integer = 6, fraction = 2, message = "Deux décimales au plus")
        BigDecimal prix) {
}
