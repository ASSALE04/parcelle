package fr.parcelle.admin;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lectures et écritures de l'administration. Requêtes paramétrées uniquement ;
 * les règles de cohérence sont d'abord dans le schéma (contraintes, exclusion de chevauchement).
 */
@Repository
public class AdminDao {

    /** Référence cadastrale courte : 21133000AB0405 → « AB-405 ». */
    private static final String REFERENCE =
            "ltrim(substr(p.ref_cadastre, 9, 2), '0') || '-' || substr(p.ref_cadastre, 11)::int";

    /** Exploitation en cours aujourd'hui. */
    private static final String EN_COURS = "(e.jusqua IS NULL OR e.jusqua > current_date)";

    private final JdbcClient jdbc;

    public AdminDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ tableau de bord

    public Lignes.Chiffres chiffres() {
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM domaine) AS domaines,
                               (SELECT count(*) FROM cuvee) AS cuvees,
                               (SELECT count(*) FROM millesime) AS millesimes,
                               (SELECT count(DISTINCT parcelle_id) FROM exploitation e WHERE %s) AS parcelles_exploitees
                        """.formatted(EN_COURS))
                .query(Lignes.Chiffres.class).single();
    }

    public List<Lignes.Domaine> domaines(String filtre) {
        return jdbc.sql("""
                        SELECT d.id, d.nom, d.commune,
                               (SELECT count(*) FROM cuvee c WHERE c.domaine_id = d.id) AS cuvees,
                               (SELECT count(*) FROM exploitation e WHERE e.domaine_id = d.id AND %s) AS parcelles
                        FROM domaine d
                        WHERE CAST(:filtre AS text) IS NULL
                           OR normaliser(d.nom || ' ' || coalesce(d.commune, '')) LIKE '%%' || normaliser(:filtre) || '%%'
                        ORDER BY normaliser(d.nom)
                        """.formatted(EN_COURS))
                .param("filtre", filtre == null || filtre.isBlank() ? null : filtre.strip())
                .query(Lignes.Domaine.class).list();
    }

    public long domainesSansPosition() {
        return jdbc.sql("SELECT count(*) FROM domaine WHERE position IS NULL").query(Long.class).single();
    }

    /** Domaines placés sur la carte (points), avec leur emprise pour cadrer la vue. */
    public String domainesGeoJson() {
        return jdbc.sql("""
                        SELECT json_build_object(
                            'type', 'FeatureCollection',
                            'bbox', json_build_array(ST_XMin(ST_Extent(position)), ST_YMin(ST_Extent(position)),
                                                     ST_XMax(ST_Extent(position)), ST_YMax(ST_Extent(position))),
                            'features', COALESCE(json_agg(json_build_object(
                                'type', 'Feature', 'id', id,
                                'geometry', ST_AsGeoJSON(position, 6)::json,
                                'properties', json_build_object('id', id, 'nom', nom)
                            ) ORDER BY nom), '[]'::json)
                        )::text
                        FROM domaine WHERE position IS NOT NULL
                        """)
                .query(String.class).single();
    }

    // ------------------------------------------------------------------ domaines

    public Optional<String> nomDuDomaine(long id) {
        return jdbc.sql("SELECT nom FROM domaine WHERE id = :id").param("id", id).query(String.class).optional();
    }

    public Optional<FormulaireDomaine> domaine(long id) {
        return jdbc.sql("""
                        SELECT id, version, nom, adresse, code_postal, commune, site_web,
                               ST_X(position) AS longitude, ST_Y(position) AS latitude
                        FROM domaine WHERE id = :id
                        """)
                .param("id", id).query(FormulaireDomaine.class).optional();
    }

    public boolean slugPris(String slug) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM domaine WHERE slug = :slug)")
                .param("slug", slug).query(Boolean.class).single();
    }

    /** « Château Roc-Sauvagnac » → « chateau-roc-sauvagnac » (même normalisation que la recherche). */
    public String slugDe(String nom) {
        return jdbc.sql("SELECT trim(BOTH '-' FROM regexp_replace(normaliser(:nom), '[^a-z0-9]+', '-', 'g'))")
                .param("nom", nom).query(String.class).single();
    }

    public long creerDomaine(FormulaireDomaine f, String slug) {
        return jdbc.sql("""
                        INSERT INTO domaine (nom, slug, adresse, code_postal, commune, site_web, position)
                        VALUES (:nom, :slug, :adresse, :cp, :commune, :site,
                                CASE WHEN CAST(:lon AS float8) IS NULL THEN NULL
                                     ELSE ST_SetSRID(ST_MakePoint(:lon, :lat), 4326) END)
                        RETURNING id
                        """)
                .param("nom", f.nom()).param("slug", slug).param("adresse", f.adresse())
                .param("cp", f.codePostal()).param("commune", f.commune()).param("site", f.siteWeb())
                .param("lon", f.longitude()).param("lat", f.latitude())
                .query(Long.class).single();
    }

    /** @return false si la version ne correspond plus (fiche modifiée entre-temps) */
    public boolean modifierDomaine(FormulaireDomaine f) {
        return jdbc.sql("""
                        UPDATE domaine SET nom = :nom, adresse = :adresse, code_postal = :cp, commune = :commune,
                               site_web = :site,
                               position = CASE WHEN CAST(:lon AS float8) IS NULL THEN NULL
                                               ELSE ST_SetSRID(ST_MakePoint(:lon, :lat), 4326) END,
                               version = version + 1, modifie_le = now()
                        WHERE id = :id AND version = :version
                        """)
                .param("id", f.id()).param("version", f.version())
                .param("nom", f.nom()).param("adresse", f.adresse())
                .param("cp", f.codePostal()).param("commune", f.commune()).param("site", f.siteWeb())
                .param("lon", f.longitude()).param("lat", f.latitude())
                .update() == 1;
    }

    public long nombreDeCuvees(long domaineId) {
        return jdbc.sql("SELECT count(*) FROM cuvee WHERE domaine_id = :id")
                .param("id", domaineId).query(Long.class).single();
    }

    public void supprimerDomaine(long id) {
        jdbc.sql("DELETE FROM domaine WHERE id = :id").param("id", id).update();
    }

    // ------------------------------------------------------------------ cuvées

    public List<Lignes.Cuvee> cuveesDuDomaine(long domaineId) {
        return jdbc.sql("""
                        SELECT c.id, c.nom, c.couleur, a.nom AS appellation, count(m.id) AS millesimes,
                               min(pc.prix) AS prix_min, max(pc.prix) AS prix_max
                        FROM cuvee c
                        JOIN appellation a ON a.id = c.appellation_id
                        LEFT JOIN millesime m ON m.cuvee_id = c.id
                        LEFT JOIN v_prix_courant pc ON pc.millesime_id = m.id
                        WHERE c.domaine_id = :id
                        GROUP BY c.id, c.nom, c.couleur, a.nom
                        ORDER BY c.nom
                        """)
                .param("id", domaineId).query(Lignes.Cuvee.class).list();
    }

    public Optional<FormulaireCuvee> cuvee(long id) {
        return jdbc.sql("""
                        SELECT c.id, c.version, c.domaine_id, a.nom AS appellation, c.nom, c.couleur, c.description
                        FROM cuvee c JOIN appellation a ON a.id = c.appellation_id
                        WHERE c.id = :id
                        """)
                .param("id", id).query(FormulaireCuvee.class).optional();
    }

    public Optional<Long> appellationNommee(String nom) {
        return jdbc.sql("SELECT id FROM appellation WHERE lower(nom) = lower(:nom)")
                .param("nom", nom).query(Long.class).optional();
    }

    /** Toutes les appellations, pour les suggestions du champ de saisie. */
    public List<String> nomsDAppellations() {
        return jdbc.sql("SELECT nom FROM appellation ORDER BY normaliser(nom)").query(String.class).list();
    }

    public long creerCuvee(FormulaireCuvee f, long appellationId) {
        return jdbc.sql("""
                        INSERT INTO cuvee (domaine_id, appellation_id, nom, couleur, description)
                        VALUES (:domaine, :appellation, :nom, :couleur, :description)
                        RETURNING id
                        """)
                .param("domaine", f.domaineId()).param("appellation", appellationId)
                .param("nom", f.nom()).param("couleur", f.couleur()).param("description", f.description())
                .query(Long.class).single();
    }

    public boolean modifierCuvee(FormulaireCuvee f, long appellationId) {
        return jdbc.sql("""
                        UPDATE cuvee SET appellation_id = :appellation, nom = :nom, couleur = :couleur,
                               description = :description, version = version + 1, modifie_le = now()
                        WHERE id = :id AND version = :version
                        """)
                .param("id", f.id()).param("version", f.version()).param("appellation", appellationId)
                .param("nom", f.nom()).param("couleur", f.couleur()).param("description", f.description())
                .update() == 1;
    }

    public void supprimerCuvee(long id) {
        jdbc.sql("DELETE FROM cuvee WHERE id = :id").param("id", id).update();
    }

    // ------------------------------------------------------------------ millésimes et prix

    public List<Lignes.Millesime> millesimes(long cuveeId) {
        return jdbc.sql("""
                        SELECT m.id, m.annee, pc.prix, pc.observe_le, pc.source
                        FROM millesime m LEFT JOIN v_prix_courant pc ON pc.millesime_id = m.id
                        WHERE m.cuvee_id = :id
                        ORDER BY m.annee DESC
                        """)
                .param("id", cuveeId).query(Lignes.Millesime.class).list();
    }

    /**
     * Prix du jour pratiqué par le domaine. Les observations précédentes sont conservées :
     * elles forment la courbe d'évolution de la fiche publique.
     */
    public void enregistrerPrix(long cuveeId, int annee, BigDecimal prix) {
        long millesimeId = jdbc.sql("""
                        INSERT INTO millesime (cuvee_id, annee) VALUES (:cuvee, :annee)
                        ON CONFLICT (cuvee_id, annee) DO UPDATE SET annee = EXCLUDED.annee
                        RETURNING id
                        """)
                .param("cuvee", cuveeId).param("annee", annee).query(Long.class).single();
        jdbc.sql("""
                        INSERT INTO observation_prix (millesime_id, prix, format, source, observe_le)
                        VALUES (:millesime, :prix, 'BOUTEILLE', 'DOMAINE', current_date)
                        ON CONFLICT (millesime_id, format, source, observe_le) DO UPDATE SET prix = EXCLUDED.prix
                        """)
                .param("millesime", millesimeId).param("prix", prix).update();
    }

    public int supprimerMillesime(long cuveeId, long millesimeId) {
        return jdbc.sql("DELETE FROM millesime WHERE id = :id AND cuvee_id = :cuvee")
                .param("id", millesimeId).param("cuvee", cuveeId).update();
    }

    // ------------------------------------------------------------------ exploitations (carte)

    /** Appellations dont on a le cadastre, pour choisir où placer les parcelles d'un domaine. */
    public List<Lignes.Choix> appellationsCadastrees() {
        return jdbc.sql("""
                        SELECT a.id, a.nom AS libelle,
                               CASE a.type WHEN 'GRAND_CRU' THEN 'Grands crus' WHEN 'PREMIER_CRU' THEN 'Premiers crus'
                                           ELSE 'Appellations communales' END AS groupe
                        FROM appellation a
                        WHERE a.type IN ('COMMUNALE', 'PREMIER_CRU', 'GRAND_CRU')
                          AND EXISTS (SELECT 1 FROM parcelle_appellation pa WHERE pa.appellation_id = a.id)
                        ORDER BY CASE a.type WHEN 'COMMUNALE' THEN 0 WHEN 'GRAND_CRU' THEN 1 ELSE 2 END, normaliser(a.nom)
                        """)
                .query(Lignes.Choix.class).list();
    }

    public Optional<String> nomDAppellation(long id) {
        return jdbc.sql("SELECT nom FROM appellation WHERE id = :id").param("id", id).query(String.class).optional();
    }

    /** Parcelles exploitées aujourd'hui par le domaine ; toutes, ou seulement celles d'une appellation. */
    public List<Lignes.Exploitation> exploitations(long domaineId, Long appellationId) {
        return jdbc.sql("""
                        SELECT p.id AS parcelle_id, %s AS reference, t.commune, t.nom AS lieu_dit,
                               e.surface_ha, e.depuis
                        FROM exploitation e
                        JOIN parcelle p ON p.id = e.parcelle_id
                        LEFT JOIN terroir t ON t.id = p.terroir_id
                        WHERE e.domaine_id = :domaine AND %s
                          AND (CAST(:appellation AS bigint) IS NULL OR EXISTS (
                                SELECT 1 FROM parcelle_appellation pa
                                WHERE pa.parcelle_id = p.id AND pa.appellation_id = :appellation))
                        ORDER BY t.commune, t.nom, p.ref_cadastre
                        """.formatted(REFERENCE, EN_COURS))
                .param("domaine", domaineId).param("appellation", appellationId)
                .query(Lignes.Exploitation.class).list();
    }

    /**
     * Parcelles d'une appellation pour la carte d'administration :
     * « exploitee » = par CE domaine ; « autres » = nombre d'autres domaines qui l'exploitent.
     */
    public String parcellesGeoJson(long domaineId, long appellationId) {
        return jdbc.sql("""
                        WITH p AS (
                            SELECT p.id, %s AS reference, t.nom AS lieu_dit, p.geom,
                                   EXISTS (SELECT 1 FROM exploitation e WHERE e.parcelle_id = p.id
                                           AND e.domaine_id = :domaine AND %s) AS exploitee,
                                   (SELECT count(*) FROM exploitation e WHERE e.parcelle_id = p.id
                                           AND e.domaine_id <> :domaine AND %s) AS autres
                            FROM parcelle p
                            JOIN parcelle_appellation pa ON pa.parcelle_id = p.id AND pa.appellation_id = :appellation
                            LEFT JOIN terroir t ON t.id = p.terroir_id
                        )
                        SELECT json_build_object(
                            'type', 'FeatureCollection',
                            'bbox', (SELECT json_build_array(ST_XMin(x), ST_YMin(x), ST_XMax(x), ST_YMax(x))
                                     FROM (SELECT ST_Extent(geom) AS x FROM p) b),
                            'features', COALESCE(json_agg(json_build_object(
                                'type', 'Feature',
                                'id', id,
                                'geometry', ST_AsGeoJSON(geom, 6)::json,
                                'properties', json_build_object('id', id, 'reference', reference,
                                                                'lieuDit', lieu_dit,
                                                                'exploitee', exploitee, 'autres', autres)
                            )), '[]'::json)
                        )::text
                        FROM p
                        """.formatted(REFERENCE, EN_COURS, EN_COURS))
                .param("domaine", domaineId).param("appellation", appellationId)
                .query(String.class).single();
    }

    public boolean exploiteAujourdhui(long domaineId, long parcelleId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM exploitation e WHERE domaine_id = :d AND parcelle_id = :p AND %s)"
                        .formatted(EN_COURS))
                .param("d", domaineId).param("p", parcelleId).query(Boolean.class).single();
    }

    /** Le domaine commence à exploiter la parcelle aujourd'hui, sur toute sa surface cadastrale. */
    public void commencerExploitation(long domaineId, long parcelleId) {
        jdbc.sql("""
                        INSERT INTO exploitation (domaine_id, parcelle_id, surface_ha, depuis)
                        SELECT :d, p.id, p.surface_ha, current_date FROM parcelle p WHERE p.id = :p
                        """)
                .param("d", domaineId).param("p", parcelleId).update();
    }

    /**
     * Fin d'exploitation : l'historique est gardé (jusqua = aujourd'hui).
     * Une exploitation commencée aujourd'hui même est une erreur de saisie : on l'efface.
     */
    public void terminerExploitation(long domaineId, long parcelleId) {
        jdbc.sql("""
                        DELETE FROM exploitation e
                        WHERE domaine_id = :d AND parcelle_id = :p AND depuis >= current_date AND %s
                        """.formatted(EN_COURS))
                .param("d", domaineId).param("p", parcelleId).update();
        jdbc.sql("UPDATE exploitation e SET jusqua = current_date WHERE domaine_id = :d AND parcelle_id = :p AND %s"
                        .formatted(EN_COURS))
                .param("d", domaineId).param("p", parcelleId).update();
    }

    public boolean parcelleExiste(long parcelleId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM parcelle WHERE id = :id)")
                .param("id", parcelleId).query(Boolean.class).single();
    }

    // ------------------------------------------------------------------ assemblage

    public List<Lignes.Part> parts(long cuveeId) {
        return jdbc.sql("""
                        SELECT p.id AS parcelle_id, %s AS reference, t.commune, t.nom AS lieu_dit, cc.part_pct
                        FROM composition_cuvee cc
                        JOIN parcelle p ON p.id = cc.parcelle_id
                        LEFT JOIN terroir t ON t.id = p.terroir_id
                        WHERE cc.cuvee_id = :id
                        ORDER BY cc.part_pct DESC, p.ref_cadastre
                        """.formatted(REFERENCE))
                .param("id", cuveeId).query(Lignes.Part.class).list();
    }

    public BigDecimal totalDesParts(long cuveeId, long saufParcelle) {
        return jdbc.sql("SELECT coalesce(sum(part_pct), 0) FROM composition_cuvee WHERE cuvee_id = :c AND parcelle_id <> :p")
                .param("c", cuveeId).param("p", saufParcelle).query(BigDecimal.class).single();
    }

    public void enregistrerPart(long cuveeId, long parcelleId, BigDecimal part) {
        jdbc.sql("""
                        INSERT INTO composition_cuvee (cuvee_id, parcelle_id, part_pct) VALUES (:c, :p, :part)
                        ON CONFLICT (cuvee_id, parcelle_id) DO UPDATE SET part_pct = EXCLUDED.part_pct
                        """)
                .param("c", cuveeId).param("p", parcelleId).param("part", part).update();
    }

    public void retirerPart(long cuveeId, long parcelleId) {
        jdbc.sql("DELETE FROM composition_cuvee WHERE cuvee_id = :c AND parcelle_id = :p")
                .param("c", cuveeId).param("p", parcelleId).update();
    }

    /** Parcelles que le domaine exploite, proposées pour l'assemblage de ses cuvées. */
    public List<Lignes.Choix> parcellesDuDomaine(long domaineId) {
        return jdbc.sql("""
                        SELECT p.id, %s || coalesce(' · ' || t.nom, '') AS libelle, coalesce(t.commune, '') AS groupe
                        FROM exploitation e
                        JOIN parcelle p ON p.id = e.parcelle_id
                        LEFT JOIN terroir t ON t.id = p.terroir_id
                        WHERE e.domaine_id = :d AND %s
                        ORDER BY t.commune, t.nom, p.ref_cadastre
                        """.formatted(REFERENCE, EN_COURS))
                .param("d", domaineId).query(Lignes.Choix.class).list();
    }

    // ------------------------------------------------------------------ recherche

    /** La recherche lit une vue matérialisée : on la recalcule après chaque modification du catalogue. */
    public void rafraichirLaRecherche() {
        jdbc.sql("REFRESH MATERIALIZED VIEW CONCURRENTLY mv_recherche").update();
    }

    // ------------------------------------------------------------------ règles d'accord

    public java.util.List<RegleLisible> regles() {
        return jdbc.sql("""
                        SELECT id, version, code, vin_attribut, vin_operateur, vin_valeur, plat_attribut, plat_operateur,
                               plat_valeur, poids, explication, active, modifiee_le
                        FROM regle_accord
                        ORDER BY active DESC, poids DESC, id
                        """)
                .query(RegleLisible.class).list();
    }

    public java.util.Optional<RegleLisible> regle(long id) {
        return regles().stream().filter(r -> r.id() == id).findFirst();
    }

    /** Verrou optimiste : faux si quelqu'un a modifié la règle entre-temps. */
    public boolean modifierRegle(FormulaireRegle f) {
        return jdbc.sql("""
                        UPDATE regle_accord SET poids = :poids, explication = :explication, active = :active,
                               version = version + 1, modifiee_le = now()
                        WHERE id = :id AND version = :version
                        """)
                .param("id", f.id()).param("version", f.version()).param("poids", f.poids())
                .param("explication", f.explication().strip()).param("active", f.estActive())
                .update() == 1;
    }
}
