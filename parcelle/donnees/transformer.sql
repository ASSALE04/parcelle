-- =====================================================================
-- Transformation : schéma « import » (fichiers bruts) → référentiel géographique
--
--   import.inao_aoc            → appellation, zone_nav (régions, sous-régions, appellations),
--                                zone_appellation
--   import.cadastre_lieux_dits → terroir, zone_nav (niveau TERROIR)
--   import.cadastre_parcelles  → parcelle, parcelle_appellation
--
-- Les calculs se font en Lambert 93 (EPSG:2154, en mètres) puis sont convertis en WGS 84.
-- Rejouable : vide le référentiel (et donc les données commerciales qui en dépendent).
-- Lancer : psql -v ON_ERROR_STOP=1 -f transformer.sql   (voir donnees/importer.ps1)
-- =====================================================================
\timing on
SET client_min_messages = warning;
-- Fusion des contours par dénomination : l'étape la plus longue (~8 min), mise en cache.
-- Le cache est vidé par charger_brut.sh à chaque nouveau chargement des fichiers INAO.
CREATE TABLE IF NOT EXISTS import.denom_geom AS
SELECT id_denom,
       ST_Multi(ST_CollectionExtract(ST_MakeValid(
           ST_Union(ST_MakeValid(ST_SimplifyPreserveTopology(geom, 3)), 0.5)), 3)) AS geom
FROM import.inao_aoc
GROUP BY id_denom;

BEGIN;

TRUNCATE zone_nav, zone_appellation, appellation, terroir, parcelle, domaine RESTART IDENTITY CASCADE;

-- ---------------------------------------------------------------------
-- 0. Listes de référence (connaissance métier, à compléter au besoin)
-- ---------------------------------------------------------------------
-- Communes détaillées jusqu'à la parcelle (données cadastrales téléchargées)
CREATE TEMP TABLE commune_detaillee (insee text PRIMARY KEY, nom text);
INSERT INTO commune_detaillee VALUES
 ('21295','Gevrey-Chambertin'), ('21442','Morey-Saint-Denis'), ('21133','Chambolle-Musigny'),
 ('21716','Vougeot'), ('21267','Flagey-Echézeaux'), ('21714','Vosne-Romanée'),
 ('21464','Nuits-Saint-Georges'), ('33314','Pauillac');

-- Grands crus de Bourgogne (l'INAO ne les distingue pas des appellations communales)
CREATE TEMP TABLE grand_cru_bourgogne (nom text);
INSERT INTO grand_cru_bourgogne SELECT normaliser(unnest(ARRAY[
 'Chambertin', 'Chambertin-Clos de Bèze', 'Chapelle-Chambertin', 'Charmes-Chambertin', 'Griotte-Chambertin',
 'Latricières-Chambertin', 'Mazis-Chambertin', 'Mazoyères-Chambertin', 'Ruchottes-Chambertin',
 'Clos de la Roche', 'Clos Saint-Denis', 'Clos des Lambrays', 'Clos de Tart', 'Bonnes-Mares', 'Musigny',
 'Clos de Vougeot', 'Échezeaux', 'Grands-Échezeaux', 'Richebourg', 'Romanée-Conti', 'La Romanée', 'La Tâche',
 'Romanée-Saint-Vivant', 'La Grande Rue', 'Corton', 'Corton-Charlemagne', 'Charlemagne', 'Montrachet',
 'Bâtard-Montrachet', 'Bienvenues-Bâtard-Montrachet', 'Chevalier-Montrachet', 'Criots-Bâtard-Montrachet']));

CREATE TEMP TABLE cru_beaujolais (nom text);
INSERT INTO cru_beaujolais SELECT normaliser(unnest(ARRAY[
 'Beaujolais', 'Brouilly', 'Côte de Brouilly', 'Chénas', 'Chiroubles', 'Fleurie', 'Juliénas', 'Morgon',
 'Moulin-à-Vent', 'Régnié', 'Saint-Amour']));

CREATE TEMP TABLE region_def (slug text PRIMARY KEY, libelle text, ordre int);
INSERT INTO region_def VALUES
 ('alsace','Alsace',1), ('bourgogne','Bourgogne',2), ('jura','Jura',3), ('savoie-bugey','Savoie et Bugey',4),
 ('beaujolais','Beaujolais',5), ('rhone','Vallée du Rhône',6), ('provence','Provence',7), ('corse','Corse',8),
 ('languedoc-roussillon','Languedoc-Roussillon',9), ('sud-ouest','Sud-Ouest',10), ('bordeaux','Bordeaux',11),
 ('loire','Val de Loire',12);

-- Sous-régions : motifs sur le nom normalisé de l'appellation (le premier qui correspond gagne)
CREATE TEMP TABLE sous_region_def (region text, slug text, libelle text, ordre int, motifs text[]);
INSERT INTO sous_region_def VALUES
 ('bourgogne','chablis-auxerrois','Chablis et Grand Auxerrois',1, NULL),               -- Yonne (règle ci-dessous)
 ('bourgogne','cote-de-nuits','Côte de Nuits',2, NULL),                                -- communes (règle ci-dessous)
 ('bourgogne','cote-de-beaune','Côte de Beaune',3, NULL),
 ('bourgogne','cote-chalonnaise','Côte Chalonnaise',4,
     ARRAY['bouzeron%','rully%','mercurey%','givry%','montagny%']),
 ('bourgogne','maconnais','Mâconnais',5,
     ARRAY['macon%','pouilly-fuisse%','pouilly-loche%','pouilly-vinzelles%','saint-veran%','vire-clesse%']),
 ('bordeaux','medoc','Médoc',1,
     ARRAY['medoc%','haut-medoc%','listrac%','moulis%','margaux%','saint-julien%','pauillac%','saint-estephe%']),
 ('bordeaux','graves-sauternais','Graves et Sauternais',2,
     ARRAY['graves%','pessac%','sauternes%','barsac%','cerons%']),
 ('bordeaux','libournais','Libournais',3,
     ARRAY['saint-emilion%','pomerol%','lalande%','fronsac%','canon fronsac%','montagne%','lussac%',
           'puisseguin%','saint-georges%']),
 ('bordeaux','entre-deux-mers','Entre-deux-Mers',4,
     ARRAY['entre-deux-mers%','cadillac%','loupiac%','sainte-croix%','sainte-foy%','premieres cotes%']),
 ('bordeaux','blaye-bourg','Blaye et Bourg',5, ARRAY['blaye%','cotes de bourg%','bourg%','cotes de blaye%']);

CREATE TEMP TABLE commune_cote_de_nuits (nom text);
INSERT INTO commune_cote_de_nuits SELECT normaliser(unnest(ARRAY[
 'Marsannay-la-Côte','Couchey','Chenôve','Fixin','Brochon','Gevrey-Chambertin','Morey-Saint-Denis',
 'Chambolle-Musigny','Vougeot','Flagey-Echézeaux','Vosne-Romanée','Nuits-Saint-Georges','Premeaux-Prissey',
 'Comblanchien','Corgoloin']));

-- ---------------------------------------------------------------------
-- 1. Une ligne par dénomination INAO, géométrie fusionnée (Lambert 93)
-- ---------------------------------------------------------------------
CREATE TEMP TABLE denom AS
SELECT d.id_denom,
       min(d.id_app)                                    AS id_app,
       min(d.app)                                       AS app,
       min(d.denom)                                     AS denom,
       min(d.type_denom)                                AS type_denom,
       min(d.dt)                                        AS dt,
       mode() WITHIN GROUP (ORDER BY left(COALESCE(d.insee, d.insee2011), 2)) AS dep,   -- INSEE 2011 si commune fusionnée
       count(DISTINCT COALESCE(d.insee, d.insee2011))   AS nb_communes,
       bool_and(normaliser(d.nomcom) IN (SELECT nom FROM commune_cote_de_nuits)) AS en_cote_de_nuits,
       (SELECT g.geom FROM import.denom_geom g WHERE g.id_denom = d.id_denom) AS geom
FROM import.inao_aoc d
GROUP BY d.id_denom;

ALTER TABLE denom ADD COLUMN nom text, ADD COLUMN cle text, ADD COLUMN type text, ADD COLUMN region text;

-- nom : « Clos de Vougeot ou Clos Vougeot » → « Clos de Vougeot »
UPDATE denom SET nom = split_part(denom, ' ou ', 1);
UPDATE denom SET cle = normaliser(nom);

UPDATE denom SET type = CASE
    WHEN cle LIKE '%premier cru%' OR cle LIKE '%1er cru%'                  THEN 'PREMIER_CRU'
    WHEN cle LIKE 'saint-emilion grand cru%'                               THEN 'COMMUNALE'
    WHEN cle LIKE '%grand cru%' OR cle IN (SELECT nom FROM grand_cru_bourgogne) THEN 'GRAND_CRU'
    WHEN type_denom <> 'appellation'                                       THEN 'SOUS_REGIONALE'
    WHEN nb_communes >= 100                                                THEN 'REGIONALE'
    WHEN nb_communes >= 8                                                  THEN 'SOUS_REGIONALE'
    ELSE 'COMMUNALE'
END;

UPDATE denom SET region = CASE
    WHEN dt = 'Colmar'                                        THEN 'alsace'
    WHEN dt = 'Dijon' AND dep = '39'                          THEN 'jura'
    WHEN dt = 'Dijon'                                         THEN 'bourgogne'
    WHEN dt = 'Mâcon' AND dep IN ('01','38','73','74')        THEN 'savoie-bugey'
    WHEN dt = 'Mâcon' AND (dep = '69' OR split_part(cle, ' ', 1) IN (SELECT nom FROM cru_beaujolais)
                           OR cle IN (SELECT nom FROM cru_beaujolais)) THEN 'beaujolais'
    WHEN dt = 'Mâcon'                                         THEN 'bourgogne'
    WHEN dt IN ('Avignon','Valence')                          THEN 'rhone'
    WHEN dt = 'La Valette du Var'                             THEN 'provence'
    WHEN dt = 'Corse'                                         THEN 'corse'
    WHEN dt IN ('Montpellier','Narbonne')                     THEN 'languedoc-roussillon'
    WHEN dt = 'Bordeaux' AND dep = '33'                       THEN 'bordeaux'
    WHEN dt IN ('Bordeaux','Gaillac','Pau')                   THEN 'sud-ouest'
    WHEN dt IN ('Angers','Tours')                             THEN 'loire'
END;

-- Deux dénominations peuvent porter le même nom une fois « ou … » retiré : on les distingue
UPDATE denom d SET nom = d.nom || ' (' || d.id_denom || ')'
WHERE EXISTS (SELECT 1 FROM denom e WHERE e.nom = d.nom AND e.id_denom < d.id_denom);

-- ---------------------------------------------------------------------
-- 2. Appellations
-- ---------------------------------------------------------------------
INSERT INTO appellation (nom, code_inao, type, aire)
SELECT nom, id_denom::text, type, ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_Transform(geom, 4326)), 3))
FROM denom
ORDER BY id_denom;

-- ---------------------------------------------------------------------
-- 3. Arbre de navigation
-- ---------------------------------------------------------------------
-- Géométrie allégée pour la carte (tolérance en mètres), convertie en WGS 84
CREATE FUNCTION pg_temp.allegee(g geometry, tolerance float) RETURNS geometry
LANGUAGE sql IMMUTABLE AS $$
    SELECT ST_Multi(ST_CollectionExtract(ST_MakeValid(
               ST_Transform(ST_SimplifyPreserveTopology(g, tolerance), 4326)), 3))
$$;

CREATE FUNCTION pg_temp.slug(t text) RETURNS text
LANGUAGE sql IMMUTABLE AS $$ SELECT trim(both '-' FROM regexp_replace(normaliser(t), '[^a-z0-9]+', '-', 'g')) $$;

-- 3a. Régions : union de leurs appellations régionales et sous-régionales (qui englobent les autres)
INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, geom_simple)
SELECT NULL, 'REGION', r.libelle, r.slug, r.ordre,
       pg_temp.allegee(ST_Union(ST_MakeValid(ST_SimplifyPreserveTopology(d.geom, 200)), 1), 500)
FROM region_def r
JOIN denom d ON d.region = r.slug AND d.type IN ('REGIONALE','SOUS_REGIONALE')
GROUP BY r.slug, r.libelle, r.ordre;

-- 3b. Rattachement de chaque dénomination à sa sous-région
ALTER TABLE denom ADD COLUMN sous_region text;
UPDATE denom d SET sous_region = s.slug
FROM sous_region_def s
WHERE s.region = d.region AND s.motifs IS NOT NULL AND d.cle LIKE ANY (s.motifs);
UPDATE denom SET sous_region = 'chablis-auxerrois'
WHERE region = 'bourgogne' AND sous_region IS NULL AND dep = '89' AND type <> 'REGIONALE';
UPDATE denom SET sous_region = 'cote-de-nuits'
WHERE region = 'bourgogne' AND sous_region IS NULL AND en_cote_de_nuits AND type <> 'REGIONALE';
UPDATE denom SET sous_region = 'cote-de-beaune'
WHERE region = 'bourgogne' AND sous_region IS NULL AND dt = 'Dijon' AND dep IN ('21','71')
  AND type IN ('COMMUNALE','GRAND_CRU','PREMIER_CRU');

-- 3c. Sous-régions : union de leurs appellations
INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, geom_simple)
SELECT r.id, 'SOUS_REGION', s.libelle, s.slug, s.ordre,
       pg_temp.allegee(ST_Union(ST_MakeValid(ST_SimplifyPreserveTopology(d.geom, 50)), 1), 150)
FROM sous_region_def s
JOIN zone_nav r ON r.slug = s.region
JOIN denom d ON d.sous_region = s.slug AND d.type <> 'PREMIER_CRU'
GROUP BY r.id, s.libelle, s.slug, s.ordre;

-- 3d. Appellations dessinées sur la carte.
--  • communales et grands crus : toujours ;
--  • sous-régionales : seulement dans les régions sans sous-régions (Corbières, Saumur…) ;
--  • régionales et premiers crus : rattachés (zone_appellation) plutôt que dessinés.
-- Les plus grandes d'abord : sur la carte, les petites sont dessinées par-dessus et restent cliquables.
CREATE TEMP TABLE appellation_dessinee AS
SELECT d.*, a.id AS appellation_id,
       COALESCE(sr.id, r.id) AS parent_id
FROM denom d
JOIN appellation a ON a.code_inao = d.id_denom::text
JOIN zone_nav r ON r.slug = d.region AND r.niveau = 'REGION'
LEFT JOIN zone_nav sr ON sr.slug = d.sous_region AND sr.niveau = 'SOUS_REGION'
WHERE d.type IN ('COMMUNALE','GRAND_CRU')
   OR (d.type = 'SOUS_REGIONALE' AND NOT EXISTS (SELECT 1 FROM sous_region_def s WHERE s.region = d.region));

INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, appellation_id, geom_simple)
SELECT parent_id, 'APPELLATION', nom, 'appellation-' || pg_temp.slug(nom),
       row_number() OVER (PARTITION BY parent_id ORDER BY ST_Area(geom) DESC)::int,
       appellation_id, pg_temp.allegee(geom, 20)
FROM appellation_dessinee;

-- 3e. Rattachements des appellations non dessinées
INSERT INTO zone_appellation (zone_id, appellation_id)
SELECT COALESCE(
           -- premier cru → la zone de son appellation communale (même id_app)
           (SELECT z.id FROM appellation_dessinee ad JOIN zone_nav z ON z.appellation_id = ad.appellation_id
            WHERE ad.id_app = d.id_app ORDER BY ad.nb_communes LIMIT 1),
           sr.id, r.id),
       a.id
FROM denom d
JOIN appellation a ON a.code_inao = d.id_denom::text
JOIN zone_nav r ON r.slug = d.region AND r.niveau = 'REGION'
LEFT JOIN zone_nav sr ON sr.slug = d.sous_region AND sr.niveau = 'SOUS_REGION'
WHERE NOT EXISTS (SELECT 1 FROM zone_nav z WHERE z.appellation_id = a.id)
ON CONFLICT DO NOTHING;

-- ---------------------------------------------------------------------
-- 4. Terroirs (lieux-dits cadastraux des communes détaillées)
-- ---------------------------------------------------------------------
-- « LES PETITS VOUGEOTS » → « Les Petits Vougeots » (les mots-outils sont remis en minuscules plus bas)
CREATE FUNCTION pg_temp.nom_propre(t text) RETURNS text
LANGUAGE sql IMMUTABLE AS $$ SELECT initcap(lower(trim(t))) $$;

INSERT INTO terroir (nom, type, commune, geom)
SELECT DISTINCT ON (pg_temp.nom_propre(l.nom), c.nom)
       pg_temp.nom_propre(l.nom), 'LIEU_DIT', c.nom,
       ST_Multi(ST_CollectionExtract(ST_MakeValid(l.geom), 3))
FROM import.cadastre_lieux_dits l
JOIN commune_detaillee c ON c.insee = l.commune
WHERE l.nom IS NOT NULL AND l.nom <> ''
ORDER BY pg_temp.nom_propre(l.nom), c.nom, ST_Area(l.geom::geography) DESC;

-- Mots-outils en minuscules (sauf en tête)
UPDATE terroir SET nom = replace(replace(replace(replace(replace(replace(replace(replace(nom,
       ' De ', ' de '), ' Du ', ' du '), ' Des ', ' des '), ' La ', ' la '), ' Le ', ' le '),
       ' Les ', ' les '), ' Aux ', ' aux '), ' Au ', ' au ');

-- Chaque lieu-dit devient une case de la carte, sous l'appellation dessinée la plus précise qui le contient
INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, terroir_id, geom_simple)
SELECT z.id, 'TERROIR', t.nom, pg_temp.slug(t.commune || '-' || t.nom),
       row_number() OVER (PARTITION BY z.id ORDER BY t.nom)::int, t.id, t.geom
FROM terroir t
CROSS JOIN LATERAL (
    SELECT z.id
    FROM zone_nav z
    JOIN appellation a ON a.id = z.appellation_id
    WHERE z.niveau = 'APPELLATION'
      AND ST_Contains(a.aire, ST_PointOnSurface(t.geom))
    ORDER BY CASE a.type WHEN 'GRAND_CRU' THEN 0 WHEN 'COMMUNALE' THEN 1 ELSE 2 END, ST_Area(a.aire)
    LIMIT 1
) z;

-- ---------------------------------------------------------------------
-- 5. Parcelles : celles du cadastre majoritairement dans une aire d'appellation
--    (hors régionales, qui débordent largement du vignoble)
-- ---------------------------------------------------------------------
-- Aires découpées en petits morceaux : les intersections restent rapides
CREATE TEMP TABLE aire_morceau AS
SELECT a.id AS appellation_id, a.type, ST_Subdivide(ST_Transform(a.aire, 2154), 256) AS geom
FROM appellation a
WHERE EXISTS (SELECT 1 FROM import.inao_aoc i JOIN commune_detaillee c ON c.insee = i.insee
              WHERE i.id_denom::text = a.code_inao);
CREATE INDEX ON aire_morceau USING gist (geom);
ANALYZE aire_morceau;

CREATE TEMP TABLE parcelle_l93 AS
SELECT p.id AS ref_cadastre, p.contenance,
       ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_Transform(p.geom, 2154)), 3)) AS geom
FROM import.cadastre_parcelles p
JOIN commune_detaillee c ON c.insee = p.commune;
CREATE INDEX ON parcelle_l93 USING gist (geom);
ANALYZE parcelle_l93;

CREATE TEMP TABLE couverture AS
SELECT p.ref_cadastre, m.appellation_id, m.type,
       sum(ST_Area(ST_Intersection(p.geom, m.geom))) / NULLIF(ST_Area(p.geom), 0) AS part
FROM parcelle_l93 p
JOIN aire_morceau m ON ST_Intersects(p.geom, m.geom)
GROUP BY p.ref_cadastre, p.geom, m.appellation_id, m.type;

INSERT INTO parcelle (ref_cadastre, surface_ha, geom)
SELECT p.ref_cadastre,
       round((COALESCE(NULLIF(p.contenance, 0), ST_Area(p.geom)) / 10000.0)::numeric, 4),
       ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_Transform(p.geom, 4326)), 3))
FROM parcelle_l93 p
WHERE EXISTS (SELECT 1 FROM couverture c
              WHERE c.ref_cadastre = p.ref_cadastre AND c.type <> 'REGIONALE' AND c.part >= 0.5)
  AND ST_Area(p.geom) > 0;

INSERT INTO parcelle_appellation (parcelle_id, appellation_id)
SELECT p.id, c.appellation_id
FROM couverture c
JOIN parcelle p ON p.ref_cadastre = c.ref_cadastre
WHERE c.part >= 0.5;

-- Un grand cru n'est pas premier cru : les contours INAO se chevauchent parfois en bordure.
-- (Les replis légaux — communale, régionales — sont conservés.)
DELETE FROM parcelle_appellation pa
USING appellation a
WHERE a.id = pa.appellation_id AND a.type = 'PREMIER_CRU'
  AND EXISTS (SELECT 1 FROM parcelle_appellation g JOIN appellation ga ON ga.id = g.appellation_id
              WHERE g.parcelle_id = pa.parcelle_id AND ga.type = 'GRAND_CRU');

-- Terroir d'une parcelle : le lieu-dit qui contient son point intérieur
UPDATE parcelle p SET terroir_id = t.id
FROM terroir t
WHERE ST_Contains(t.geom, ST_PointOnSurface(p.geom));

COMMIT;
ANALYZE;

-- ---------------------------------------------------------------------
-- Bilan
-- ---------------------------------------------------------------------
\timing off
SELECT 'appellations' AS quoi, count(*) FROM appellation
UNION ALL SELECT 'zones ' || niveau, count(*) FROM zone_nav GROUP BY niveau
UNION ALL SELECT 'rattachements', count(*) FROM zone_appellation
UNION ALL SELECT 'terroirs', count(*) FROM terroir
UNION ALL SELECT 'parcelles', count(*) FROM parcelle
UNION ALL SELECT 'parcelles avec terroir', count(terroir_id) FROM parcelle
UNION ALL SELECT 'liens parcelle-appellation', count(*) FROM parcelle_appellation;
SELECT 'dénominations sans région : ' || count(*) || ' ' || COALESCE(string_agg(DISTINCT dt, ', '), '')
FROM pg_temp.denom WHERE region IS NULL;

-- ---------------------------------------------------------------------
-- Fond de carte : régions administratives de métropole (contours Etalab simplifiés à ~1 km)
-- ---------------------------------------------------------------------
BEGIN;
TRUNCATE fond_carte RESTART IDENTITY;
INSERT INTO fond_carte (nom, geom)
SELECT nom, ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_Transform(
           ST_SimplifyPreserveTopology(ST_Transform(geom, 2154), 1000), 4326)), 3))
FROM import.admin_regions
WHERE code IN ('11','24','27','28','32','44','52','53','75','76','84','93','94');   -- métropole et Corse
COMMIT;
