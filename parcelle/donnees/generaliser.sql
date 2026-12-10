-- =====================================================================
-- Généralisation cartographique des contours affichés (zone_nav.geom_simple)
--
-- Les aires INAO sont des assemblages de milliers de fragments à l'échelle de la parcelle.
-- Simplifier ne suffit pas : une région garderait ~10 000 morceaux (15 Mo de GeoJSON).
-- On généralise comme un cartographe, à une échelle adaptée à chaque niveau :
--   1. on couvre la zone d'une grille de carrés (2 km pour une région, 100 m pour une appellation) ;
--   2. on fusionne les carrés touchés : les fragments voisins forment une seule tache ;
--   3. on retire les îlots trop petits et les trous, on simplifie puis on adoucit le tracé.
-- Rapide (quelques minutes) : chaque fragment ne regarde que les quelques carrés qui le couvrent.
-- Seule la géométrie d'AFFICHAGE change : appellation.aire garde le tracé précis
-- (requêtes spatiales, rattachement des parcelles).
-- =====================================================================
\timing on
SET client_min_messages = warning;

-- cote : taille des carrés (m) ; aire_min : surface minimale d'un îlot conservé (m²)
CREATE FUNCTION pg_temp.generaliser(g geometry, cote float, aire_min float) RETURNS geometry
LANGUAGE sql STABLE AS $$
    WITH morceaux AS (
        SELECT ST_Subdivide(ST_Transform(g, 2154), 64) AS m
    ), cellules AS (
        -- ST_SquareGrid est aligné sur l'origine : deux morceaux voisins tombent sur les mêmes carrés
        SELECT DISTINCT ON (c.i, c.j) c.geom
        FROM morceaux, ST_SquareGrid(cote, morceaux.m) c
        WHERE ST_Intersects(c.geom, morceaux.m)
    ), tache AS (
        SELECT (ST_Dump(ST_Union(geom))).geom AS p FROM cellules
    ), gardes AS (
        SELECT ST_MakePolygon(ST_ExteriorRing(p)) AS p      -- sans les trous
        FROM tache
        WHERE ST_Area(p) >= aire_min
    )
    SELECT ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_Transform(
               ST_ChaikinSmoothing(ST_SimplifyPreserveTopology(ST_Union(p), cote * 0.6), 2),
           4326)), 3))
    FROM gardes
$$;

BEGIN;

-- Régions : carrés de 2 km, îlots de moins de 12 km² retirés
UPDATE zone_nav SET geom_simple = COALESCE(pg_temp.generaliser(geom_simple, 2000, 12e6), geom_simple)
WHERE niveau = 'REGION';

-- Sous-régions : carrés de 500 m
UPDATE zone_nav SET geom_simple = COALESCE(pg_temp.generaliser(geom_simple, 500, 1e6), geom_simple)
WHERE niveau = 'SOUS_REGION';

-- Appellations : carrés de 100 m sur le tracé précis, îlots de moins de 3 ha retirés
UPDATE zone_nav z SET geom_simple = COALESCE(pg_temp.generaliser(a.aire, 100, 3e4), z.geom_simple)
FROM appellation a
WHERE z.appellation_id = a.id AND z.niveau = 'APPELLATION';

-- (COALESCE : une zone faite uniquement de tout petits îlots garde son ancienne géométrie)
COMMIT;

\timing off
SELECT niveau, count(*) AS zones, count(*) FILTER (WHERE geom_simple IS NULL OR ST_IsEmpty(geom_simple)) AS vides,
       sum(ST_NPoints(geom_simple)) AS points, round(avg(ST_NumGeometries(geom_simple))) AS morceaux_moyens
FROM zone_nav GROUP BY niveau ORDER BY 1;
