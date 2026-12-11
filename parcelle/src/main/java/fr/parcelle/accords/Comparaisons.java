package fr.parcelle.accords;

import java.util.List;
import java.util.Optional;

/** Critères qui comparent un attribut du vin à un attribut du plat. */
public final class Comparaisons {

    private Comparaisons() {
    }

    public static List<CritereAccord> toutes() {
        return List.of(new CorpsEtIntensite(), new SucreEtDessert(), new AciditeEtGras(), new MemeTerroir());
    }

    /** L'accord de terroir : un plat régional et un vin de la même région ont grandi ensemble. */
    static final class MemeTerroir implements CritereAccord {
        @Override
        public Optional<Raison> evaluer(ProfilVin vin, ProfilPlat plat) {
            if (plat.regionSlug() == null || !plat.regionSlug().equals(vin.region())) return Optional.empty();
            return Optional.of(new Raison("Accord de terroir : le plat et le vin viennent de la même région.", 2.5));
        }
    }

    /** Le principe de base : un vin aussi puissant que le plat, ni plus ni moins. */
    static final class CorpsEtIntensite implements CritereAccord {
        @Override
        public Optional<Raison> evaluer(ProfilVin vin, ProfilPlat plat) {
            if ("DESSERT".equals(plat.categorie())) return Optional.empty();   // le sucre décide (SucreEtDessert)
            int ecart = vin.corps() - plat.intensite();
            if (ecart == 0) return Optional.of(new Raison("Le vin et le plat ont la même puissance : aucun n’écrase l’autre.", 2));
            if (Math.abs(ecart) == 1) return Optional.of(new Raison("Puissances voisines : l’équilibre tient.", 1));
            if (ecart >= 2) return Optional.of(new Raison("Le vin est plus puissant que le plat et risque de l’écraser.", -1.5 * (ecart - 1)));
            return Optional.of(new Raison("Le plat est plus puissant que le vin, qui risque de s’effacer.", -1.5 * (-ecart - 1)));
        }
    }

    /**
     * Au dessert, le vin doit être au moins aussi doux que le plat. Hors dessert, un vin doux
     * écrase un plat salé, sauf les entrées et fromages très riches (foie gras, bleus) que la
     * règle DOUX_FOIE_GRAS, en base, récompense.
     */
    static final class SucreEtDessert implements CritereAccord {
        @Override
        public Optional<Raison> evaluer(ProfilVin vin, ProfilPlat plat) {
            if (plat.sucre() < 3) {
                boolean richeEtSale = plat.gras() >= 5
                        && ("ENTREE".equals(plat.categorie()) || "FROMAGE".equals(plat.categorie()));
                // −6 : un veto. Terroir commun (+2,5), règle DOUX_FOIE_GRAS (+2), puissance (+2) et
                // acidité (+1) réunis ne doivent pas faire conseiller un Monbazillac avec un cassoulet.
                return vin.sucre() >= 4 && !richeEtSale
                        ? Optional.of(new Raison("Le sucre du vin écrase un plat salé.", -6))
                        : Optional.empty();
            }
            return vin.sucre() >= plat.sucre()
                    ? Optional.of(new Raison("Le vin est au moins aussi doux que le dessert.", 2))
                    : Optional.of(new Raison("Moins sucré que le dessert, le vin paraîtrait acide et maigre.", -3));
        }
    }

    /** Un plat riche demande de la fraîcheur. */
    static final class AciditeEtGras implements CritereAccord {
        @Override
        public Optional<Raison> evaluer(ProfilVin vin, ProfilPlat plat) {
            if (plat.gras() < 4 || plat.sucre() >= 3) return Optional.empty();
            if (vin.acidite() >= 4) return Optional.of(new Raison("L’acidité du vin rafraîchit un plat riche.", 1));
            if (vin.acidite() <= 2) return Optional.of(new Raison("Peu acide, le vin alourdit un plat déjà riche.", -1));
            return Optional.empty();
        }
    }
}
