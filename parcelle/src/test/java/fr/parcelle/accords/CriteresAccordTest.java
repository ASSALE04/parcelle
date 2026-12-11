package fr.parcelle.accords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Le moteur d'accord sans base : chaque critère, puis le score d'ensemble. */
class CriteresAccordTest {

    private static final ProfilVin MEDOC = new ProfilVin("ROUGE", 1, 3, 5, 4, List.of("cassis"), "bordeaux");
    private static final ProfilVin CHABLIS = new ProfilVin("BLANC", 1, 5, 1, 2, List.of("iode"), "bourgogne");
    private static final ProfilVin BOURGOGNE = new ProfilVin("ROUGE", 1, 4, 3, 3, List.of("cerise"), "bourgogne");
    private static final ProfilVin LIQUOREUX = new ProfilVin("LIQUOREUX", 5, 4, 1, 4, List.of("miel"), null);

    private static final ProfilPlat HUITRES = new ProfilPlat(1, "Huîtres", "ENTREE", "CRUSTACE", "CRU", 1, 1, 2, null);
    private static final ProfilPlat BOURGUIGNON = new ProfilPlat(2, "Bœuf bourguignon", "PLAT", "VIANDE_ROUGE", "MIJOTE", 4, 1, 5, "bourgogne");
    private static final ProfilPlat FONDANT = new ProfilPlat(3, "Fondant au chocolat", "DESSERT", "AUCUNE", "AUCUNE", 4, 5, 5, null);

    private static final RegleParametree TANINS_CRUSTACE = new RegleParametree("TANINS_CRUSTACE", "TANINS", ">=", "3",
            "PROTEINE", "=", "CRUSTACE", -3, "Les tanins durcissent l’iode.");
    private static final RegleParametree BLANC_CRUSTACE = new RegleParametree("BLANC_CRUSTACE", "COULEUR", "=", "BLANC",
            "PROTEINE", "=", "CRUSTACE", 2.5, "Vivacité et iode.");
    private static final RegleParametree AROME = new RegleParametree("AROME_TEST", "AROME", "CONTIENT", "cassis",
            "PROTEINE", "=", "VIANDE_ROUGE", 0.5, "Arôme.");

    private final Sommelier sommelier = new Sommelier(null);

    private Evaluation evaluer(ProfilVin vin, ProfilPlat plat) {
        List<CritereAccord> criteres = new ArrayList<>(List.of(TANINS_CRUSTACE, BLANC_CRUSTACE, AROME));
        criteres.addAll(Comparaisons.toutes());
        return sommelier.evaluer(vin, plat, criteres);
    }

    @Test
    void une_regle_parametree_ne_joue_que_si_le_vin_et_le_plat_correspondent() {
        assertTrue(TANINS_CRUSTACE.evaluer(MEDOC, HUITRES).isPresent());
        assertTrue(TANINS_CRUSTACE.evaluer(CHABLIS, HUITRES).isEmpty());
        assertTrue(TANINS_CRUSTACE.evaluer(MEDOC, BOURGUIGNON).isEmpty());
        assertTrue(AROME.evaluer(MEDOC, BOURGUIGNON).isPresent());     // CONTIENT sur les arômes
    }

    @Test
    void un_blanc_vif_va_aux_huitres_et_un_rouge_tannique_non() {
        Evaluation chablis = evaluer(CHABLIS, HUITRES);
        Evaluation medoc = evaluer(MEDOC, HUITRES);
        assertTrue(chablis.score() >= Evaluation.SEUIL_BON, () -> "Chablis : " + chablis);
        assertEquals("À éviter", medoc.niveau());
        assertEquals("Les tanins durcissent l’iode.", medoc.contre().getFirst().texte());   // la raison la plus forte d'abord
    }

    @Test
    void un_vin_doux_n_est_jamais_conseille_avec_des_huitres() {
        // profil du style « Blanc moelleux » : celui d'un Macvin ou d'un Muscat du Cap Corse
        ProfilVin moelleux = new ProfilVin("MOELLEUX", 4, 4, 1, 3, List.of("miel"), null);
        for (ProfilVin doux : List.of(moelleux, LIQUOREUX)) {
            Evaluation e = evaluer(doux, HUITRES);
            assertTrue(e.score() < Evaluation.SEUIL_BON, () -> doux.couleur() + " avec des huîtres : " + e);
        }
        ProfilPlat saumon = new ProfilPlat(5, "Saumon fumé", "ENTREE", "POISSON", "FUME", 3, 1, 3, null);
        ProfilPlat foieGras = new ProfilPlat(6, "Foie gras mi-cuit", "ENTREE", "AUCUNE", "CRU", 5, 2, 4, null);
        assertTrue(evaluer(moelleux, saumon).contre().stream().anyMatch(r -> r.texte().contains("plat salé")));
        assertTrue(evaluer(LIQUOREUX, foieGras).contre().isEmpty(), "le foie gras accepte un liquoreux");
        // même du même terroir, un vin doux reste à écarter d'un plat salé et riche
        ProfilPlat cassoulet = new ProfilPlat(7, "Cassoulet", "PLAT", "VIANDE_BLANCHE", "MIJOTE", 5, 1, 4, "sud-ouest");
        ProfilVin monbazillac = new ProfilVin("LIQUOREUX", 5, 4, 1, 4, List.of("miel"), "sud-ouest");
        assertTrue(evaluer(monbazillac, cassoulet).score() < Evaluation.SEUIL_BON, () -> "cassoulet : " + evaluer(monbazillac, cassoulet));
        // au dessert, le vin doit être au moins aussi sucré : oui pour une tarte aux fruits, non pour un fondant
        ProfilPlat tarte = new ProfilPlat(4, "Tarte aux abricots", "DESSERT", "AUCUNE", "AUCUNE", 2, 4, 3, null);
        assertTrue(evaluer(moelleux, tarte).score() >= Evaluation.SEUIL_BON, () -> "moelleux et tarte : " + evaluer(moelleux, tarte));
        assertTrue(evaluer(moelleux, FONDANT).score() < Evaluation.SEUIL_BON, "moelleux moins sucré que le fondant");
    }

    @Test
    void le_filtre_doux_regroupe_moelleux_et_liquoreux() {
        assertTrue(Sommelier.deLaCouleur("MOELLEUX", "DOUX"));
        assertTrue(Sommelier.deLaCouleur("LIQUOREUX", "DOUX"));
        assertTrue(Sommelier.deLaCouleur("BLANC", null));
        assertEquals(false, Sommelier.deLaCouleur("BLANC", "DOUX"));
        assertEquals(false, Sommelier.deLaCouleur("MOELLEUX", "BLANC"));
    }

    @Test
    void la_puissance_du_vin_doit_suivre_celle_du_plat() {
        var corps = new Comparaisons.CorpsEtIntensite();
        assertEquals(2, corps.evaluer(new ProfilVin("ROUGE", 1, 3, 3, 5, List.of(), null), BOURGUIGNON).orElseThrow().poids());
        assertTrue(corps.evaluer(CHABLIS, BOURGUIGNON).orElseThrow().poids() < 0);   // corps 2 face à intensité 5
        assertTrue(corps.evaluer(CHABLIS, FONDANT).isEmpty());                        // au dessert, le sucre décide
    }

    @Test
    void au_dessert_le_vin_doit_etre_au_moins_aussi_doux() {
        assertTrue(evaluer(LIQUOREUX, FONDANT).score() > 0);
        assertTrue(evaluer(BOURGOGNE, FONDANT).score() < 0);
    }

    @Test
    void l_accord_de_terroir_rapproche_un_plat_regional_et_un_vin_de_sa_region() {
        var terroir = new Comparaisons.MemeTerroir();
        assertTrue(terroir.evaluer(BOURGOGNE, BOURGUIGNON).isPresent());
        assertTrue(terroir.evaluer(MEDOC, BOURGUIGNON).isEmpty());
        assertTrue(terroir.evaluer(BOURGOGNE, HUITRES).isEmpty());                    // plat sans région
        ProfilVin memeProfilAilleurs = new ProfilVin("ROUGE", 1, 4, 3, 3, List.of("cerise"), "loire");
        assertTrue(evaluer(BOURGOGNE, BOURGUIGNON).score() > evaluer(memeProfilAilleurs, BOURGUIGNON).score());
    }

    @Test
    void l_avis_des_visiteurs_pese_avec_mesure() {
        assertTrue(AvisDesVisiteurs.raison(new AvisDao.Bilan(2, 0)).isEmpty());                // moins de trois avis
        assertTrue(AvisDesVisiteurs.raison(new AvisDao.Bilan(3, 3)).isEmpty());                // avis partagés
        Raison unanime = AvisDesVisiteurs.raison(new AvisDao.Bilan(8, 0)).orElseThrow();
        assertEquals(AvisDesVisiteurs.POIDS_MAX, unanime.poids());                               // plafonné
        assertEquals("Les visiteurs approuvent cet accord (8 pour, 0 contre).", unanime.texte());
        assertTrue(AvisDesVisiteurs.raison(new AvisDao.Bilan(1, 5)).orElseThrow().poids() < 0);
        Evaluation e = new Evaluation(3, List.of()).avec(AvisDesVisiteurs.raison(new AvisDao.Bilan(0, 4)));
        assertEquals(1.5, e.score());
        assertEquals("Les visiteurs sont réservés sur cet accord (0 pour, 4 contre).", e.contre().getFirst().texte());
    }

    @Test
    void le_niveau_suit_le_score() {
        assertEquals("Accord remarquable", new Evaluation(6, List.of()).niveau());
        assertEquals("Très bon accord", new Evaluation(4, List.of()).niveau());
        assertEquals("Bon accord", new Evaluation(2, List.of()).niveau());
        assertEquals("Accord possible", new Evaluation(0.5, List.of()).niveau());
        assertEquals("À éviter", new Evaluation(-0.5, List.of()).niveau());
    }
}
