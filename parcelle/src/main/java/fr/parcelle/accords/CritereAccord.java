package fr.parcelle.accords;

import java.util.Optional;

/**
 * Un critère d'accord (patron Stratégie) : il regarde un vin et un plat, et dit s'il a quelque chose
 * à en dire. Les critères simples viennent de la table regle_accord ; ceux qui comparent un attribut
 * du vin à un attribut du plat (corps ≈ intensité…) sont des classes Java.
 */
public interface CritereAccord {
    Optional<Raison> evaluer(ProfilVin vin, ProfilPlat plat);
}
