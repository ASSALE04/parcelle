package fr.parcelle;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Lance l'application entière sur une vraie base PostGIS jetable (Testcontainers),
 * avec les migrations Flyway et un petit jeu de données fictif (src/test/resources/db/demo).
 */
@SpringBootTest(properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/demo",
        // compte administrateur créé au démarrage du test (valeur de test, sans usage ailleurs)
        "parcelle.admin.email=admin@parcelle.test",
        "parcelle.admin.mot-de-passe=essai-administration"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class CarteIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgis = new PostgreSQLContainer(
            DockerImageName.parse("postgis/postgis:17-3.5").asCompatibleSubstituteFor("postgres"));

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    private long idZone(String slug) {
        return jdbc.sql("SELECT id FROM zone_nav WHERE slug = ?").param(slug).query(Long.class).single();
    }

    @Test
    void la_page_d_accueil_liste_les_dix_regions() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bourgogne")))
                .andExpect(content().string(containsString("Val de Loire")));
    }

    @Test
    void le_geojson_des_regions_contient_dix_zones_et_une_emprise() throws Exception {
        mvc.perform(get("/api/zones/racines.geojson"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.features.length()").value(10))
                .andExpect(jsonPath("$.bbox.length()").value(4));
    }

    @Test
    void une_region_affiche_ses_sous_regions_et_tous_ses_vins() throws Exception {
        mvc.perform(get("/zones/{id}", idZone("bourgogne")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Côte de Nuits")))
                .andExpect(content().string(containsString("Clos de Vougeot Grand Cru")))
                .andExpect(content().string(not(containsString("Pauillac"))));
    }

    @Test
    void une_requete_htmx_ne_renvoie_que_le_panneau() throws Exception {
        mvc.perform(get("/zones/{id}", idZone("bordeaux")).header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"panneau\"")))
                .andExpect(content().string(not(containsString("<html"))));
    }

    @Test
    void une_restauration_d_historique_htmx_recoit_la_page_entiere() throws Exception {
        mvc.perform(get("/zones/{id}", idZone("bordeaux"))
                        .header("HX-Request", "true")
                        .header("HX-History-Restore-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<html")));
    }

    @Test
    void la_fiche_d_une_cuvee_donne_ses_prix_par_millesime() throws Exception {
        long cuvee = jdbc.sql("SELECT id FROM cuvee WHERE nom = 'Château Peyrol-Saint-Aubin'")
                .query(Long.class).single();
        mvc.perform(get("/cuvees/{id}", cuvee))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("2016")))
                .andExpect(content().string(containsString("€")));
    }

    @Test
    void une_appellation_detaillee_propose_ses_parcelles() throws Exception {
        long zone = idZone("clos-de-vougeot");
        mvc.perform(get("/zones/{id}", zone))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/zones/" + zone + "/parcelles.geojson")));
        mvc.perform(get("/api/zones/{id}/parcelles.geojson", zone))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.features.length()").value(3))
                .andExpect(jsonPath("$.features[?(@.properties.exploitee == true)]", hasSize(2)));
    }

    @Test
    void le_clic_sur_une_parcelle_donne_exploitant_et_vins() throws Exception {
        long parcelle = jdbc.sql("SELECT min(id) FROM parcelle").query(Long.class).single();
        mvc.perform(get("/parcelles/{id}", parcelle).header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Le Grand Maupertuis")))
                .andExpect(content().string(containsString("Domaine Berthet-Rocault")))
                .andExpect(content().string(containsString("Clos de Vougeot Grand Cru")))
                .andExpect(content().string(containsString("grand cru")));
    }

    @Test
    void une_zone_inconnue_renvoie_404() throws Exception {
        mvc.perform(get("/zones/999999")).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------
    // Recherche (étape ii) : appellation, millésime, fourchette de prix, périmètre
    // ------------------------------------------------------------------

    @Test
    void la_recherche_sans_critere_trouve_toutes_les_bouteilles() throws Exception {
        long total = jdbc.sql("SELECT count(*) FROM mv_recherche").query(Long.class).single();
        mvc.perform(get("/recherche"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rechercher un vin")))
                .andExpect(content().string(containsString(total + "</span>")));
    }

    @Test
    void la_recherche_par_texte_ignore_accents_et_majuscules() throws Exception {
        mvc.perform(get("/recherche").param("texte", "VOSNE romanee"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Domaine Vernoux-Dalbret")))
                .andExpect(content().string(not(containsString("Château Peyrol-Saint-Aubin"))));
    }

    @Test
    void la_recherche_filtre_par_millesime_et_fourchette_de_prix() throws Exception {
        long attendu = jdbc.sql("SELECT count(*) FROM mv_recherche WHERE annee = 2019 AND prix BETWEEN 50 AND 120")
                .query(Long.class).single();
        mvc.perform(get("/recherche").param("annee", "2019").param("prixMin", "50").param("prixMax", "120"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(attendu + "</span>")));
        // bornes saisies à l'envers : même résultat
        mvc.perform(get("/recherche").param("annee", "2019").param("prixMin", "120").param("prixMax", "50"))
                .andExpect(content().string(containsString(attendu + "</span>")));
    }

    @Test
    void le_filtre_doux_trouve_moelleux_et_liquoreux() throws Exception {
        // les données de démonstration n'ont pas de vin doux : on en fait un le temps du test
        long cuvee = jdbc.sql("SELECT min(id) FROM cuvee").query(Long.class).single();
        String couleur = jdbc.sql("SELECT couleur FROM cuvee WHERE id = ?").param(cuvee).query(String.class).single();
        try {
            jdbc.sql("UPDATE cuvee SET couleur = 'LIQUOREUX' WHERE id = ?").param(cuvee).update();
            jdbc.sql("REFRESH MATERIALIZED VIEW mv_recherche").update();
            long attendu = jdbc.sql("SELECT count(*) FROM mv_recherche WHERE couleur IN ('MOELLEUX', 'LIQUOREUX')")
                    .query(Long.class).single();
            assertTrue(attendu > 0);
            mvc.perform(get("/recherche").param("couleur", "DOUX"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(attendu + "</span>")))
                    .andExpect(content().string(containsString("robe robe-liquoreux")));
        } finally {
            jdbc.sql("UPDATE cuvee SET couleur = ? WHERE id = ?").params(couleur, cuvee).update();
            jdbc.sql("REFRESH MATERIALIZED VIEW mv_recherche").update();
        }
    }

    @Test
    void le_perimetre_limite_la_recherche_aux_zones_choisies() throws Exception {
        mvc.perform(get("/recherche").param("zone", String.valueOf(idZone("bordeaux"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Château Roc-Sauvagnac")))
                .andExpect(content().string(not(containsString("Clos de Vougeot Grand Cru"))));
    }

    @Test
    void cliquer_une_zone_sans_htmx_redirige_vers_une_adresse_propre() throws Exception {
        long bourgogne = idZone("bourgogne");
        mvc.perform(get("/recherche").param("basculer", String.valueOf(bourgogne)))
                .andExpect(redirectedUrl("/recherche?zone=" + bourgogne + "&vue=" + bourgogne));
    }

    @Test
    void cliquer_une_sous_zone_restreint_le_perimetre() throws Exception {
        long bourgogne = idZone("bourgogne");
        long coteDeNuits = idZone("cote-de-nuits");
        mvc.perform(get("/recherche").header("HX-Request", "true")
                        .param("zone", String.valueOf(bourgogne)).param("vue", String.valueOf(bourgogne))
                        .param("basculer", String.valueOf(coteDeNuits)))
                .andExpect(status().isOk())
                // la Bourgogne est remplacée par la Côte de Nuits, qu'elle contenait ; la carte y descend
                // pour qu'on puisse affiner encore
                .andExpect(header().string("HX-Push-Url", "/recherche?zone=" + coteDeNuits + "&vue=" + coteDeNuits))
                .andExpect(content().string(not(containsString("<html"))))
                .andExpect(content().string(containsString("Retirer Côte de Nuits du périmètre")))
                .andExpect(content().string(not(containsString("Retirer Bourgogne du périmètre"))))
                .andExpect(content().string(containsString("Clos de Vougeot Grand Cru")));
    }

    @Test
    void une_saisie_hostile_est_traitee_comme_du_texte() throws Exception {
        mvc.perform(get("/recherche").param("texte", "'; DROP TABLE cuvee; --"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Aucun vin ne correspond")));
        long cuvees = jdbc.sql("SELECT count(*) FROM cuvee").query(Long.class).single();
        org.junit.jupiter.api.Assertions.assertTrue(cuvees > 0);
    }

    // ------------------------------------------------------------------
    // Administration (étape ii) : connexion, domaines, cuvées, prix, parcelles
    // ------------------------------------------------------------------

    private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return user("admin@parcelle.test").roles("ADMIN");
    }

    private long idDomaine(String slug) {
        return jdbc.sql("SELECT id FROM domaine WHERE slug = ?").param(slug).query(Long.class).single();
    }

    @Test
    void l_administration_demande_une_connexion() throws Exception {
        mvc.perform(get("/admin")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/connexion"));
        mvc.perform(get("/connexion")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Se connecter")));
    }

    @Test
    void le_compte_cree_au_demarrage_permet_de_se_connecter() throws Exception {
        String empreinte = jdbc.sql("SELECT mot_de_passe_hash FROM utilisateur WHERE email = 'admin@parcelle.test'")
                .query(String.class).single();
        org.junit.jupiter.api.Assertions.assertTrue(empreinte.startsWith("{bcrypt}"), "mot de passe stocké en BCrypt");

        mvc.perform(formLogin("/connexion").userParameter("email").passwordParam("motDePasse")
                        .user("ADMIN@parcelle.test").password("essai-administration"))
                .andExpect(redirectedUrl("/admin"));
        mvc.perform(formLogin("/connexion").userParameter("email").passwordParam("motDePasse")
                        .user("admin@parcelle.test").password("mauvais"))
                .andExpect(redirectedUrl("/connexion?erreur"));
    }

    @Test
    void une_modification_sans_jeton_csrf_est_refusee() throws Exception {
        mvc.perform(post("/admin/domaines").with(admin()).param("nom", "Domaine pirate"))
                .andExpect(status().isForbidden());
    }

    @Test
    void le_tableau_de_bord_liste_et_filtre_les_domaines() throws Exception {
        mvc.perform(get("/admin").with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Domaine Vernoux-Dalbret")))
                .andExpect(content().string(containsString("Château Roc-Sauvagnac")));
        mvc.perform(get("/admin").with(admin()).param("filtre", "VOUGEOT"))   // commune, sans majuscules
                .andExpect(content().string(containsString("Domaine Vernoux-Dalbret")))
                .andExpect(content().string(not(containsString("Château Roc-Sauvagnac"))));
    }

    @Test
    void un_domaine_mal_saisi_est_renvoye_avec_ses_erreurs() throws Exception {
        mvc.perform(post("/admin/domaines").with(admin()).with(csrf())
                        .param("nom", " ").param("codePostal", "216").param("longitude", "4.95"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Le nom est obligatoire")))
                .andExpect(content().string(containsString("Cinq chiffres")))
                .andExpect(content().string(containsString("Cliquez sur la carte pour placer le domaine")));
    }

    @Test
    void creer_puis_modifier_un_domaine_avec_verrou_optimiste() throws Exception {
        mvc.perform(post("/admin/domaines").with(admin()).with(csrf())
                        .param("nom", "Domaine des Essais Été").param("codePostal", "21700")
                        .param("commune", "Nuits-Saint-Georges").param("longitude", "4.95").param("latitude", "47.13"))
                .andExpect(status().is3xxRedirection());
        long id = idDomaine("domaine-des-essais-ete");
        assertEquals(47.13, jdbc.sql("SELECT ST_Y(position) FROM domaine WHERE id = ?").param(id)
                .query(Double.class).single(), 1e-9);

        mvc.perform(post("/admin/domaines/" + id).with(admin()).with(csrf())
                        .param("id", String.valueOf(id)).param("version", "0").param("nom", "Domaine des Essais"))
                .andExpect(redirectedUrl("/admin/domaines/" + id));
        // un second onglet resté sur la version 0 ne doit pas écraser la modification
        mvc.perform(post("/admin/domaines/" + id).with(admin()).with(csrf())
                        .param("id", String.valueOf(id)).param("version", "0").param("nom", "Ancien nom"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("modifiée entre-temps")));
        assertEquals("Domaine des Essais", jdbc.sql("SELECT nom FROM domaine WHERE id = ?").param(id)
                .query(String.class).single());

        mvc.perform(post("/admin/domaines/" + id + "/supprimer").with(admin()).with(csrf()))
                .andExpect(redirectedUrl("/admin"));
    }

    @Test
    void une_cuvee_creee_et_tarifee_apparait_dans_la_recherche() throws Exception {
        long domaine = idDomaine("morin-escoffier");
        mvc.perform(post("/admin/cuvees").with(admin()).with(csrf())
                        .param("domaineId", String.valueOf(domaine)).param("nom", "Cuvée Témoin Zéphyr")
                        .param("appellation", "nuits-saint-georges").param("couleur", "BLANC"))
                .andExpect(status().is3xxRedirection());
        long cuvee = jdbc.sql("SELECT id FROM cuvee WHERE nom = 'Cuvée Témoin Zéphyr'").query(Long.class).single();

        mvc.perform(post("/admin/cuvees/" + cuvee + "/prix").with(admin()).with(csrf())
                        .param("annee", "2021").param("prix", "47.50"))
                .andExpect(redirectedUrl("/admin/cuvees/" + cuvee + "#millesimes"));
        // la vue de recherche a été recalculée après validation
        mvc.perform(get("/recherche").param("texte", "temoin zephyr"))
                .andExpect(content().string(containsString("Cuvée Témoin Zéphyr")))
                .andExpect(content().string(containsString("48 €")));   // la recherche arrondit à l'euro

        // même nom dans le même domaine : refusé
        mvc.perform(post("/admin/cuvees").with(admin()).with(csrf())
                        .param("domaineId", String.valueOf(domaine)).param("nom", "Cuvée Témoin Zéphyr")
                        .param("appellation", "Nuits-Saint-Georges").param("couleur", "ROUGE"))
                .andExpect(content().string(containsString("déjà une cuvée de ce nom")));
        // un domaine qui a des cuvées ne se supprime pas
        mvc.perform(post("/admin/domaines/" + domaine + "/supprimer").with(admin()).with(csrf()))
                .andExpect(redirectedUrl("/admin/domaines/" + domaine));

        mvc.perform(post("/admin/cuvees/" + cuvee + "/supprimer").with(admin()).with(csrf()))
                .andExpect(redirectedUrl("/admin/domaines/" + domaine));
        mvc.perform(get("/recherche").param("texte", "temoin zephyr"))
                .andExpect(content().string(containsString("Aucun vin ne correspond")));
    }

    @Test
    void une_appellation_inconnue_est_signalee() throws Exception {
        mvc.perform(post("/admin/cuvees").with(admin()).with(csrf())
                        .param("domaineId", String.valueOf(idDomaine("morin-escoffier"))).param("nom", "Cuvée X")
                        .param("appellation", "Côte d'Azur Grand Cru").param("couleur", "ROUGE"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Appellation inconnue")));
    }

    @Test
    void cliquer_une_parcelle_l_ajoute_au_domaine_puis_la_retire() throws Exception {
        long domaine = idDomaine("morin-escoffier");
        long appellation = jdbc.sql("SELECT id FROM appellation WHERE nom = 'Clos de Vougeot'").query(Long.class).single();
        long libre = jdbc.sql("SELECT max(id) FROM parcelle").query(Long.class).single();
        String adresse = "/admin/domaines/" + domaine + "/parcelles/" + libre + "/basculer";
        String compter = "SELECT count(*) FROM exploitation WHERE domaine_id = ? AND parcelle_id = ? AND jusqua IS NULL";

        mvc.perform(post(adresse).with(admin()).with(csrf()).header("HX-Request", "true")
                        .param("appellation", String.valueOf(appellation)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Parcelle ajoutée")))
                .andExpect(content().string(not(containsString("<html"))));
        assertEquals(1L, jdbc.sql(compter).params(domaine, libre).query(Long.class).single());

        mvc.perform(get("/admin/domaines/" + domaine + "/parcelles.geojson").with(admin())
                        .param("appellation", String.valueOf(appellation)))
                .andExpect(jsonPath("$.features[?(@.id == " + libre + ")].properties.exploitee").value(true));

        // retirée le jour même : erreur de saisie, l'exploitation disparaît sans laisser d'historique
        mvc.perform(post(adresse).with(admin()).with(csrf()).header("HX-Request", "true")
                        .param("appellation", String.valueOf(appellation)))
                .andExpect(content().string(containsString("Parcelle retirée")));
        assertEquals(0L, jdbc.sql("SELECT count(*) FROM exploitation WHERE domaine_id = ? AND parcelle_id = ?")
                .params(domaine, libre).query(Long.class).single());
    }

    @Test
    void un_assemblage_ne_depasse_pas_cent_pour_cent() throws Exception {
        long domaine = idDomaine("vernoux-dalbret");
        long cuvee = jdbc.sql("SELECT id FROM cuvee WHERE domaine_id = ? AND nom = 'Clos de Vougeot Grand Cru'")
                .param(domaine).query(Long.class).single();
        long parcelle = jdbc.sql("SELECT parcelle_id FROM exploitation WHERE domaine_id = ?").param(domaine)
                .query(Long.class).single();
        mvc.perform(post("/admin/cuvees/" + cuvee + "/parts").with(admin()).with(csrf())
                        .param("parcelleId", String.valueOf(parcelle)).param("partPct", "100.5"))
                .andExpect(content().string(containsString("100 % au plus")));
        // une parcelle que le domaine n'exploite pas n'entre pas dans son assemblage
        long autre = jdbc.sql("SELECT max(id) FROM parcelle").query(Long.class).single();
        mvc.perform(post("/admin/cuvees/" + cuvee + "/parts").with(admin()).with(csrf())
                        .param("parcelleId", String.valueOf(autre)).param("partPct", "10"))
                .andExpect(content().string(containsString("n&#39;exploite pas cette parcelle")));
    }

    @Test
    void les_pages_publiques_ne_creent_pas_de_session() throws Exception {
        for (String page : new String[] {"/recherche", "/accords", "/accords/plats/" + idPlat("Huîtres")}) {
            mvc.perform(get(page))
                    .andExpect(result -> org.junit.jupiter.api.Assertions.assertNull(result.getRequest().getSession(false), page));
        }
    }

    @Test
    void chaque_ecran_d_administration_s_affiche() throws Exception {
        long domaine = idDomaine("vernoux-dalbret");
        long cuvee = jdbc.sql("SELECT id FROM cuvee WHERE domaine_id = ? ORDER BY id LIMIT 1").param(domaine)
                .query(Long.class).single();
        long appellation = jdbc.sql("SELECT id FROM appellation WHERE nom = 'Clos de Vougeot'").query(Long.class).single();

        mvc.perform(get("/admin/domaines/" + domaine).with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Parcelles exploitées")))
                .andExpect(content().string(containsString("data-mode=\"admin-position\"")));
        mvc.perform(get("/admin/domaines/" + domaine + "/parcelles").with(admin()).param("appellation", String.valueOf(appellation)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Parcelles en <span>Clos de Vougeot</span>")))
                .andExpect(content().string(containsString("parcelles.geojson?appellation=" + appellation)));
        mvc.perform(get("/admin/cuvees/" + cuvee).with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Millésimes et prix")))
                .andExpect(content().string(containsString("Assemblage")));
        mvc.perform(get("/admin/domaines/nouveau").with(admin())).andExpect(status().isOk());
        mvc.perform(get("/admin/domaines/" + domaine + "/cuvees/nouvelle").with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Créer la cuvée")));
        mvc.perform(get("/admin/domaines/999999").with(admin())).andExpect(status().isNotFound());
        // fragment HTMX : le panneau seul
        mvc.perform(get("/admin").with(admin()).header("HX-Request", "true"))
                .andExpect(content().string(not(containsString("<html"))));
    }

    @Test
    void les_fichiers_statiques_restent_en_cache_et_l_administration_jamais() throws Exception {
        mvc.perform(get("/css/parcelle.css")).andExpect(header().string("Cache-Control", "max-age=31536000, public"));
        mvc.perform(get("/admin").with(admin())).andExpect(header().string("Cache-Control", "no-store"));
    }

    // ===================== Accords mets et vins =====================

    private long idPlat(String nom) {
        return jdbc.sql("SELECT id FROM plat WHERE nom = ?").param(nom).query(Long.class).single();
    }

    @Test
    void la_page_des_accords_range_les_plats_par_categorie() throws Exception {
        mvc.perform(get("/accords"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Que servez-vous")))
                .andExpect(content().string(containsString("Entrées")))
                .andExpect(content().string(containsString("Fromages")))
                .andExpect(content().string(containsString("Bœuf bourguignon")))
                .andExpect(content().string(containsString("data-mode=\"accords\"")));
    }

    @Test
    void des_huitres_appellent_un_blanc_et_ecartent_les_rouges_tanniques() throws Exception {
        String page = mvc.perform(get("/accords/plats/{id}", idPlat("Huîtres")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Blanc de Chablis")))
                .andExpect(content().string(containsString("À éviter")))
                .andExpect(content().string(containsString("Les tanins durcissent")))
                .andReturn().getResponse().getContentAsString();
        int conseilles = page.indexOf("styles-conseilles"), eviter = page.indexOf("a-eviter");
        assertEquals(-1, page.substring(conseilles, eviter).indexOf("Rouge du Médoc"));
    }

    @Test
    void un_dessert_au_chocolat_demande_un_vin_doux_meme_hors_catalogue() throws Exception {
        mvc.perform(get("/accords/plats/{id}", idPlat("Fondant au chocolat")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Blanc liquoreux")))
                .andExpect(content().string(containsString("Aucune cuvée du catalogue ne convient")));
    }

    @Test
    void une_viande_rouge_trouve_des_cuvees_du_catalogue_et_allume_leurs_regions() throws Exception {
        mvc.perform(get("/accords/plats/{id}", idPlat("Entrecôte grillée")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"vins vins-accord\"")))
                .andExpect(content().string(containsString("niveau-accord")))
                .andExpect(content().string(not(containsString("data-zones=\"\""))));
        // filtre de couleur : plus aucune cuvée rouge conseillée
        mvc.perform(get("/accords/plats/{id}", idPlat("Entrecôte grillée")).param("couleur", "BLANC")
                        .header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<html"))))
                .andExpect(content().string(not(containsString("robe robe-rouge\" aria-hidden"))));
        mvc.perform(get("/accords/plats/999999")).andExpect(status().isNotFound());
    }

    @Test
    void la_fiche_d_une_cuvee_propose_des_plats() throws Exception {
        long cuvee = jdbc.sql("SELECT id FROM cuvee WHERE nom = 'Château Peyrol-Saint-Aubin'").query(Long.class).single();
        mvc.perform(get("/cuvees/{id}", cuvee))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("À table")))
                .andExpect(content().string(containsString("/accords/plats/")));
    }

    // ===================== Avis des visiteurs =====================

    private long premiereCuveeConseillee(long plat) throws Exception {
        String page = mvc.perform(get("/accords/plats/{id}", plat)).andReturn().getResponse().getContentAsString();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("name=\"cuvee\" value=\"(\\d+)\"").matcher(page);
        org.junit.jupiter.api.Assertions.assertTrue(m.find(), "aucune cuvée conseillée");
        return Long.parseLong(m.group(1));
    }

    @Test
    void un_visiteur_sans_compte_donne_change_et_retire_son_avis() throws Exception {
        long plat = idPlat("Entrecôte grillée");
        long cuvee = premiereCuveeConseillee(plat);
        try {
            // premier avis : sans jeton CSRF ni session, un cookie anonyme est posé
            var premier = mvc.perform(post("/accords/plats/{id}/avis", plat).header("HX-Request", "true")
                            .param("cuvee", String.valueOf(cuvee)).param("note", "1"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
                    .andExpect(content().string(containsString("aria-pressed=\"true\"")))
                    .andExpect(result -> org.junit.jupiter.api.Assertions.assertNull(result.getRequest().getSession(false)))
                    .andReturn();
            jakarta.servlet.http.Cookie jeton = premier.getResponse().getCookie("parcelle_votant");
            // il change d'avis : toujours un seul avis pour lui
            mvc.perform(post("/accords/plats/{id}/avis", plat).cookie(jeton).header("HX-Request", "true")
                    .param("cuvee", String.valueOf(cuvee)).param("note", "-1")).andExpect(status().isOk());
            assertEquals(-1, jdbc.sql("SELECT sum(note) FROM avis_accord WHERE plat_id = ? AND cuvee_id = ?")
                    .param(plat).param(cuvee).query(Integer.class).single());
            // il reclique « non » : l'avis est retiré
            mvc.perform(post("/accords/plats/{id}/avis", plat).cookie(jeton)
                            .param("cuvee", String.valueOf(cuvee)).param("note", "-1"))
                    .andExpect(redirectedUrl("/accords/plats/" + plat + "#cuvees-conseillees"));
            assertEquals(0, jdbc.sql("SELECT count(*) FROM avis_accord WHERE plat_id = ?").param(plat).query(Integer.class).single());

            mvc.perform(post("/accords/plats/{id}/avis", plat).param("cuvee", String.valueOf(cuvee)).param("note", "3"))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/accords/plats/{id}/avis", plat).param("cuvee", "999999").param("note", "1"))
                    .andExpect(status().isNotFound());
            // aucune autre écriture publique
            mvc.perform(post("/accords/plats/{id}", plat)).andExpect(status().isForbidden());
        } finally {
            jdbc.sql("DELETE FROM avis_accord WHERE plat_id = ?").param(plat).update();
        }
    }

    @Test
    void trois_avis_concordants_comptent_dans_le_conseil() throws Exception {
        long plat = idPlat("Entrecôte grillée");
        long cuvee = premiereCuveeConseillee(plat);
        try {
            for (int i = 0; i < 3; i++) {
                mvc.perform(post("/accords/plats/{id}/avis", plat).param("cuvee", String.valueOf(cuvee)).param("note", "-1"));
            }
            assertEquals(3, jdbc.sql("SELECT count(*) FROM avis_accord WHERE plat_id = ?").param(plat).query(Integer.class).single());
            String page = mvc.perform(get("/accords/plats/{id}", plat)).andReturn().getResponse().getContentAsString();
            org.junit.jupiter.api.Assertions.assertTrue(page.contains("vote-compte\">3</span>"), "le décompte des avis s'affiche");
        } finally {
            jdbc.sql("DELETE FROM avis_accord WHERE plat_id = ?").param(plat).update();
        }
    }

    // ===================== Règles d'accord (administration) =====================

    private record Regle(long id, int version, java.math.BigDecimal poids, String explication) {
    }

    private Regle regle(String code) {
        return jdbc.sql("SELECT id, version, poids, explication FROM regle_accord WHERE code = ?").param(code)
                .query(Regle.class).single();
    }

    @Test
    void l_administrateur_modifie_une_regle_et_le_conseil_en_tient_compte() throws Exception {
        Regle avant = regle("TANINS_CRUSTACE");
        long huitres = idPlat("Huîtres");
        try {
            mvc.perform(get("/admin/regles").with(admin()))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Règles d’accord")))
                    .andExpect(content().string(containsString("tanins ≥ 3")))
                    .andExpect(content().string(containsString("protéine : fruits de mer")));
            mvc.perform(get("/admin/regles")).andExpect(status().is3xxRedirection());     // pas connecté

            // désactivée (case décochée : le paramètre « active » est absent)
            mvc.perform(post("/admin/regles/{id}", avant.id()).with(admin()).with(csrf())
                            .param("id", String.valueOf(avant.id())).param("version", String.valueOf(avant.version()))
                            .param("poids", "-2.5").param("explication", "  Tanins et iode : non.  "))
                    .andExpect(redirectedUrl("/admin/regles#regle-" + avant.id()));
            Regle apres = regle("TANINS_CRUSTACE");
            assertEquals(0, new java.math.BigDecimal("-2.5").compareTo(apres.poids()));
            assertEquals("Tanins et iode : non.", apres.explication());
            assertEquals(Boolean.FALSE, jdbc.sql("SELECT active FROM regle_accord WHERE id = ?").param(avant.id()).query(Boolean.class).single());
            mvc.perform(get("/accords/plats/{id}", huitres))
                    .andExpect(content().string(not(containsString("Tanins et iode"))));

            // réactivée : sa nouvelle phrase s'affiche aussitôt
            mvc.perform(post("/admin/regles/{id}", avant.id()).with(admin()).with(csrf())
                    .param("id", String.valueOf(avant.id())).param("version", String.valueOf(apres.version()))
                    .param("poids", "-2.5").param("explication", "Tanins et iode : non.").param("active", "true"));
            mvc.perform(get("/accords/plats/{id}", huitres))
                    .andExpect(content().string(containsString("Tanins et iode : non.")));

            // version périmée : refus, rien n'est écrasé
            mvc.perform(post("/admin/regles/{id}", avant.id()).with(admin()).with(csrf())
                            .param("id", String.valueOf(avant.id())).param("version", String.valueOf(avant.version()))
                            .param("poids", "4").param("explication", "Écrasement").param("active", "true"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("avis-alerte")));
            assertEquals("Tanins et iode : non.", regle("TANINS_CRUSTACE").explication());
        } finally {
            jdbc.sql("UPDATE regle_accord SET poids = ?, explication = ?, active = true WHERE id = ?")
                    .param(avant.poids()).param(avant.explication()).param(avant.id()).update();
        }
    }

    @Test
    void une_regle_mal_saisie_est_refusee_avec_le_motif() throws Exception {
        Regle r = regle("BLANC_POISSON");
        mvc.perform(post("/admin/regles/{id}", r.id()).with(admin()).with(csrf())
                        .param("id", String.valueOf(r.id())).param("version", String.valueOf(r.version()))
                        .param("poids", "0").param("explication", "").param("active", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("désactivez plutôt la règle")))
                .andExpect(content().string(containsString("La phrase montrée au visiteur ?")));
        mvc.perform(post("/admin/regles/{id}", r.id()).with(admin()).with(csrf())
                        .param("id", String.valueOf(r.id())).param("version", String.valueOf(r.version()))
                        .param("poids", "9").param("explication", "x").param("active", "true"))
                .andExpect(content().string(containsString("Entre −5 et 5")));
        mvc.perform(post("/admin/regles/{id}", r.id()).with(admin())        // sans jeton CSRF
                        .param("id", String.valueOf(r.id())).param("version", String.valueOf(r.version()))
                        .param("poids", "1").param("explication", "x"))
                .andExpect(status().isForbidden());
        assertEquals(r, regle("BLANC_POISSON"));
    }
}
