-- =====================================================================
-- V6 — Index, vues de prix et vue matérialisée de recherche
-- C'est ici que se joue l'exigence 5.5 : « rapidité d'accès aux bases ».
-- =====================================================================

-- ---------------------------------------------------------------------
-- Index spatiaux (GiST) : « quelles parcelles sont visibles à l'écran ? »
-- ---------------------------------------------------------------------
CREATE INDEX appellation_aire_gist   ON appellation USING gist (aire);
CREATE INDEX terroir_geom_gist       ON terroir     USING gist (geom);
CREATE INDEX parcelle_geom_gist      ON parcelle    USING gist (geom);
CREATE INDEX zone_nav_geom_gist      ON zone_nav    USING gist (geom_simple);
CREATE INDEX domaine_position_gist   ON domaine     USING gist (position);

-- ---------------------------------------------------------------------
-- Index sur les clés étrangères
-- (PostgreSQL ne les crée pas automatiquement, contrairement aux clés primaires)
-- ---------------------------------------------------------------------
CREATE INDEX parcelle_terroir_idx             ON parcelle (terroir_id);
CREATE INDEX parcelle_appellation_app_idx     ON parcelle_appellation (appellation_id);
CREATE INDEX zone_nav_parent_idx              ON zone_nav (parent_id, ordre);
CREATE INDEX zone_nav_appellation_idx         ON zone_nav (appellation_id);
CREATE INDEX zone_nav_terroir_idx             ON zone_nav (terroir_id);
CREATE INDEX exploitation_parcelle_idx        ON exploitation (parcelle_id);
CREATE INDEX exploitation_en_cours_idx        ON exploitation (parcelle_id) WHERE jusqua IS NULL;
CREATE INDEX cuvee_appellation_idx            ON cuvee (appellation_id);
CREATE INDEX composition_parcelle_idx         ON composition_cuvee (parcelle_id);
CREATE INDEX observation_millesime_date_idx   ON observation_prix (millesime_id, observe_le DESC);
CREATE INDEX classement_terroir_idx           ON classement (terroir_id);
CREATE INDEX classement_domaine_idx           ON classement (domaine_id);
CREATE INDEX media_cuvee_idx                  ON media (cuvee_id, ordre);
CREATE INDEX utilisateur_domaine_idx          ON utilisateur (domaine_id);
CREATE INDEX favori_cuvee_idx                 ON favori (cuvee_id);
CREATE INDEX avis_cuvee_idx                   ON avis_accord (cuvee_id);

-- ---------------------------------------------------------------------
-- Recherche par nom, sans accents et tolérante aux fautes (trigrammes)
-- Exemple : WHERE normaliser(nom) % normaliser('cote rotie')
-- ---------------------------------------------------------------------
CREATE INDEX appellation_nom_trgm  ON appellation USING gin (normaliser(nom) gin_trgm_ops);
CREATE INDEX terroir_nom_trgm      ON terroir     USING gin (normaliser(nom) gin_trgm_ops);
CREATE INDEX domaine_nom_trgm      ON domaine     USING gin (normaliser(nom) gin_trgm_ops);
CREATE INDEX cuvee_nom_trgm        ON cuvee       USING gin (normaliser(nom) gin_trgm_ops);

-- ---------------------------------------------------------------------
-- Prix courant : la dernière observation d'une bouteille pour chaque millésime
-- ---------------------------------------------------------------------
CREATE VIEW v_prix_courant AS
SELECT DISTINCT ON (o.millesime_id)
       o.millesime_id,
       o.prix,
       o.source,
       o.observe_le
FROM observation_prix o
WHERE o.format = 'BOUTEILLE'
ORDER BY o.millesime_id, o.observe_le DESC, o.source;

-- ---------------------------------------------------------------------
-- Vue matérialisée de recherche : une ligne = un millésime avec son prix courant
-- et la liste de TOUTES les zones de la carte qui le contiennent
-- (sa zone directe et tous ses ancêtres : appellation → sous-région → région).
--
-- Le « périmètre de requête » de l'énoncé devient alors une seule condition :
--     WHERE zones && ?::bigint[]          (chevauchement de tableaux, index GIN)
--
-- À rafraîchir après chaque modification de la gestion graphique :
--     REFRESH MATERIALIZED VIEW CONCURRENTLY mv_recherche;
-- ---------------------------------------------------------------------
CREATE MATERIALIZED VIEW mv_recherche AS
WITH RECURSIVE ancetres AS (
    -- point de départ : chaque zone qui représente une appellation ou un terroir
    SELECT z.id AS zone_id, z.id AS ancetre_id, z.appellation_id, z.terroir_id
    FROM zone_nav z
    WHERE z.appellation_id IS NOT NULL OR z.terroir_id IS NOT NULL
    UNION ALL
    -- on remonte d'un niveau dans l'arbre
    SELECT a.zone_id, p.parent_id, a.appellation_id, a.terroir_id
    FROM ancetres a
    JOIN zone_nav p ON p.id = a.ancetre_id
    WHERE p.parent_id IS NOT NULL
),
zones_par_cuvee AS (
    -- zones atteintes par l'appellation revendiquée
    SELECT c.id AS cuvee_id, a.ancetre_id AS zone_id
    FROM cuvee c
    JOIN ancetres a ON a.appellation_id = c.appellation_id
    UNION
    -- zones atteintes par les terroirs des parcelles qui composent la cuvée
    SELECT cc.cuvee_id, a.ancetre_id
    FROM composition_cuvee cc
    JOIN parcelle p ON p.id = cc.parcelle_id
    JOIN ancetres a ON a.terroir_id = p.terroir_id
),
zones_agregees AS (
    SELECT cuvee_id, array_agg(zone_id ORDER BY zone_id) AS zones
    FROM zones_par_cuvee
    GROUP BY cuvee_id
)
SELECT m.id                         AS millesime_id,
       m.annee,
       c.id                         AS cuvee_id,
       c.nom                        AS cuvee_nom,
       c.couleur,
       d.id                         AS domaine_id,
       d.nom                        AS domaine_nom,
       ap.id                        AS appellation_id,
       ap.nom                       AS appellation_nom,
       pc.prix,
       pc.observe_le                AS prix_observe_le,
       COALESCE(za.zones, '{}')     AS zones,
       normaliser(c.nom || ' ' || d.nom || ' ' || ap.nom) AS texte
FROM millesime m
JOIN cuvee c        ON c.id = m.cuvee_id
JOIN domaine d      ON d.id = c.domaine_id
JOIN appellation ap ON ap.id = c.appellation_id
LEFT JOIN v_prix_courant pc ON pc.millesime_id = m.id
LEFT JOIN zones_agregees za ON za.cuvee_id = c.id;

-- index unique : obligatoire pour REFRESH … CONCURRENTLY (pas de blocage des lectures)
CREATE UNIQUE INDEX mv_recherche_pk          ON mv_recherche (millesime_id);
CREATE INDEX mv_recherche_zones_gin          ON mv_recherche USING gin (zones);
CREATE INDEX mv_recherche_texte_trgm         ON mv_recherche USING gin (texte gin_trgm_ops);
CREATE INDEX mv_recherche_prix_idx           ON mv_recherche (prix);
CREATE INDEX mv_recherche_annee_idx          ON mv_recherche (annee);
CREATE INDEX mv_recherche_appellation_idx    ON mv_recherche (appellation_id);
CREATE INDEX mv_recherche_domaine_idx        ON mv_recherche (domaine_id);
CREATE INDEX mv_recherche_couleur_idx        ON mv_recherche (couleur);

COMMENT ON MATERIALIZED VIEW mv_recherche IS
    'Résultats de recherche précalculés : une ligne par millésime (cuvée × année × prix courant).';
