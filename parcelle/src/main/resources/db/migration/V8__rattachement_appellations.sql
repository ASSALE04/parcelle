-- =====================================================================
-- V8 — Rattacher une appellation à une zone sans en faire une case de la carte
--
-- Les appellations régionales (« Bourgogne », « Bordeaux », « Crémant de Loire »…)
-- couvrent toute une région : dessinées comme sous-zones, elles masqueraient tout.
-- Elles ne sont donc pas des nœuds de zone_nav, mais on doit quand même retrouver
-- un « Bourgogne » quand le périmètre de requête est la région Bourgogne.
-- =====================================================================

CREATE TABLE zone_appellation (
    zone_id        bigint NOT NULL REFERENCES zone_nav (id) ON DELETE CASCADE,
    appellation_id bigint NOT NULL REFERENCES appellation (id) ON DELETE CASCADE,
    PRIMARY KEY (zone_id, appellation_id)
);
CREATE INDEX zone_appellation_appellation_idx ON zone_appellation (appellation_id);

COMMENT ON TABLE zone_appellation IS
    'Appellation rattachée à une zone de la carte sans y être dessinée (ex. « Bourgogne » rattachée à la région Bourgogne).';

-- La vue de recherche part désormais aussi de ces rattachements
DROP MATERIALIZED VIEW mv_recherche;

CREATE MATERIALIZED VIEW mv_recherche AS
WITH RECURSIVE ancetres AS (
    -- points de départ : zones qui représentent une appellation ou un terroir…
    SELECT z.id AS zone_id, z.id AS ancetre_id, z.appellation_id, z.terroir_id
    FROM zone_nav z
    WHERE z.appellation_id IS NOT NULL OR z.terroir_id IS NOT NULL
    UNION ALL
    -- …et appellations simplement rattachées à une zone
    SELECT za.zone_id, za.zone_id, za.appellation_id, NULL::bigint
    FROM zone_appellation za
    UNION ALL
    SELECT a.zone_id, p.parent_id, a.appellation_id, a.terroir_id
    FROM ancetres a
    JOIN zone_nav p ON p.id = a.ancetre_id
    WHERE p.parent_id IS NOT NULL
),
zones_par_cuvee AS (
    SELECT c.id AS cuvee_id, a.ancetre_id AS zone_id
    FROM cuvee c
    JOIN ancetres a ON a.appellation_id = c.appellation_id
    UNION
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

CREATE UNIQUE INDEX mv_recherche_pk          ON mv_recherche (millesime_id);
CREATE INDEX mv_recherche_zones_gin          ON mv_recherche USING gin (zones);
CREATE INDEX mv_recherche_texte_trgm         ON mv_recherche USING gin (texte gin_trgm_ops);
CREATE INDEX mv_recherche_prix_idx           ON mv_recherche (prix);
CREATE INDEX mv_recherche_annee_idx          ON mv_recherche (annee);
CREATE INDEX mv_recherche_appellation_idx    ON mv_recherche (appellation_id);
CREATE INDEX mv_recherche_domaine_idx        ON mv_recherche (domaine_id);
CREATE INDEX mv_recherche_couleur_idx        ON mv_recherche (couleur);
