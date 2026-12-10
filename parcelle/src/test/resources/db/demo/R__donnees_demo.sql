-- =====================================================================
-- Données de démonstration PROVISOIRES (profil « dev » uniquement)
--
-- • Les contours sont des tracés grossiers, pas les vraies limites :
--   ils seront remplacés par l'import INAO / IGN (docs/strategie-donnees.md).
-- • Domaines, cuvées et prix sont FICTIFS.
--
-- Migration « répétable » (R__) : Flyway la rejoue dès que ce fichier change.
-- Elle vide donc d'abord les tables puis recharge tout.
-- =====================================================================

TRUNCATE zone_nav, appellation, terroir, parcelle, domaine, utilisateur
    RESTART IDENTITY CASCADE;

-- Les tracés sont saisis dans un repère simple (x de 0 à 500, y de 0 à 490, vers le bas)
-- puis convertis en longitude / latitude approximatives de la France.
CREATE FUNCTION pg_temp.vers_wgs(g geometry) RETURNS geometry
LANGUAGE sql IMMUTABLE AS $$
    SELECT ST_Multi(ST_SetSRID(ST_Affine(ST_CollectionExtract(g, 3), 0.029, 0, 0, -0.02, -5, 51.1), 4326))
$$;

CREATE FUNCTION pg_temp.zone(contour text, x1 float, y1 float, x2 float, y2 float) RETURNS geometry
LANGUAGE sql IMMUTABLE AS $$
    SELECT pg_temp.vers_wgs(ST_Intersection(ST_GeomFromText(contour), ST_MakeEnvelope(x1, y1, x2, y2)))
$$;

-- ---------------------------------------------------------------------
-- Régions (niveau 1)
-- ---------------------------------------------------------------------
CREATE TEMP TABLE trace_region (slug text, libelle text, ordre int, contour text);
INSERT INTO trace_region VALUES
 ('champagne',  'Champagne',       1, 'POLYGON((300 95,350 90,362 140,322 166,288 140,300 95))'),
 ('alsace',     'Alsace',          2, 'POLYGON((419 114,438 114,429 196,410 190,419 114))'),
 ('bourgogne',  'Bourgogne',       3, 'POLYGON((310 170,352 166,362 250,330 270,304 230,310 170))'),
 ('beaujolais', 'Beaujolais',      4, 'POLYGON((324 272,352 266,350 298,327 301,324 272))'),
 ('rhone',      'Vallée du Rhône', 5, 'POLYGON((330 305,362 300,372 380,346 394,328 350,330 305))'),
 ('provence',   'Provence',        6, 'POLYGON((366 386,420 378,422 404,370 414,366 386))'),
 ('languedoc',  'Languedoc',       7, 'POLYGON((240 394,330 386,332 414,262 440,234 430,240 394))'),
 ('sud-ouest',  'Sud-Ouest',       8, 'POLYGON((140 360,222 350,238 398,180 440,130 425,140 360))'),
 ('bordeaux',   'Bordeaux',        9, 'POLYGON((105 285,180 283,186 350,132 360,100 330,105 285))'),
 ('loire',      'Val de Loire',   10, 'POLYGON((82 226,150 214,250 208,256 246,150 256,92 246,82 226))');

INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, geom_simple)
SELECT NULL, 'REGION', libelle, slug, ordre, pg_temp.vers_wgs(ST_GeomFromText(contour))
FROM trace_region;

-- ---------------------------------------------------------------------
-- Sous-régions et appellations (Bourgogne et Bordeaux seulement, pour la démo)
-- ---------------------------------------------------------------------
CREATE TEMP TABLE trace_sous_zone (parent text, niveau text, slug text, libelle text, ordre int,
                                   x1 float, y1 float, x2 float, y2 float);
INSERT INTO trace_sous_zone VALUES
 -- Bourgogne : bandes du nord au sud
 ('bourgogne', 'SOUS_REGION', 'chablis',          'Chablis',          1, 280, 160, 380, 196),
 ('bourgogne', 'SOUS_REGION', 'cote-de-nuits',    'Côte de Nuits',    2, 280, 196, 380, 214),
 ('bourgogne', 'SOUS_REGION', 'cote-de-beaune',   'Côte de Beaune',   3, 280, 214, 380, 232),
 ('bourgogne', 'SOUS_REGION', 'cote-chalonnaise', 'Côte Chalonnaise', 4, 280, 232, 380, 248),
 ('bourgogne', 'SOUS_REGION', 'maconnais',        'Mâconnais',        5, 280, 248, 380, 280),
 -- Bordeaux : rive gauche / rive droite
 ('bordeaux',  'SOUS_REGION', 'medoc',            'Médoc',            1,  90, 270, 142, 370),
 ('bordeaux',  'SOUS_REGION', 'libournais',       'Libournais',       2, 142, 270, 200, 370);

INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, geom_simple)
SELECT p.id, t.niveau, t.libelle, t.slug, t.ordre, pg_temp.zone(r.contour, t.x1, t.y1, t.x2, t.y2)
FROM trace_sous_zone t
JOIN zone_nav p ON p.slug = t.parent
JOIN trace_region r ON r.slug = t.parent;

CREATE TEMP TABLE trace_appellation (region text, parent text, slug text, nom text, type text, ordre int,
                                     x1 float, y1 float, x2 float, y2 float);
INSERT INTO trace_appellation VALUES
 ('bourgogne', 'cote-de-nuits', 'gevrey-chambertin',   'Gevrey-Chambertin',       'COMMUNALE', 1, 300, 196, 316, 214),
 ('bourgogne', 'cote-de-nuits', 'clos-de-vougeot',     'Clos de Vougeot',         'GRAND_CRU', 2, 316, 196, 328, 214),
 ('bourgogne', 'cote-de-nuits', 'vosne-romanee',       'Vosne-Romanée',           'COMMUNALE', 3, 328, 196, 342, 214),
 ('bourgogne', 'cote-de-nuits', 'nuits-saint-georges', 'Nuits-Saint-Georges',     'COMMUNALE', 4, 342, 196, 370, 214),
 ('bordeaux',  'medoc',         'pauillac',            'Pauillac',                'COMMUNALE', 1,  90, 290, 142, 318),
 ('bordeaux',  'libournais',    'saint-emilion-gc',    'Saint-Émilion Grand Cru', 'COMMUNALE', 1, 142, 300, 200, 332);

INSERT INTO appellation (nom, type, aire)
SELECT t.nom, t.type, pg_temp.zone(r.contour, t.x1, t.y1, t.x2, t.y2)
FROM trace_appellation t JOIN trace_region r ON r.slug = t.region;

INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, appellation_id, geom_simple)
SELECT p.id, 'APPELLATION', t.nom, t.slug, t.ordre, a.id, a.aire
FROM trace_appellation t
JOIN zone_nav p ON p.slug = t.parent
JOIN appellation a ON a.nom = t.nom;

-- ---------------------------------------------------------------------
-- Domaines et cuvées FICTIFS
-- ---------------------------------------------------------------------
INSERT INTO domaine (nom, slug, code_postal, commune) VALUES
 ('Domaine Berthet-Rocault',     'berthet-rocault',     '21220', 'Gevrey-Chambertin'),
 ('Domaine Vernoux-Dalbret',     'vernoux-dalbret',     '21640', 'Vougeot'),
 ('Domaine Morin-Escoffier',     'morin-escoffier',     '21700', 'Nuits-Saint-Georges'),
 ('Château Peyrol-Saint-Aubin',  'peyrol-saint-aubin',  '33250', 'Pauillac'),
 ('Château Roc-Sauvagnac',       'roc-sauvagnac',       '33330', 'Saint-Émilion');

CREATE TEMP TABLE demo_cuvee (domaine text, appellation text, nom text, couleur text, prix_base numeric);
INSERT INTO demo_cuvee VALUES
 ('berthet-rocault',    'Gevrey-Chambertin',       'Gevrey-Chambertin Vieilles Vignes', 'ROUGE',  62),
 ('berthet-rocault',    'Clos de Vougeot',         'Clos de Vougeot Grand Cru',         'ROUGE', 210),
 ('vernoux-dalbret',    'Clos de Vougeot',         'Clos de Vougeot Grand Cru',         'ROUGE', 195),
 ('vernoux-dalbret',    'Vosne-Romanée',           'Vosne-Romanée',                     'ROUGE',  88),
 ('morin-escoffier',    'Nuits-Saint-Georges',     'Nuits-Saint-Georges',               'ROUGE',  54),
 ('peyrol-saint-aubin', 'Pauillac',                'Château Peyrol-Saint-Aubin',        'ROUGE',  86),
 ('peyrol-saint-aubin', 'Pauillac',                'Les Allées de Peyrol',              'ROUGE',  34),
 ('roc-sauvagnac',      'Saint-Émilion Grand Cru', 'Château Roc-Sauvagnac',             'ROUGE',  47);

INSERT INTO cuvee (domaine_id, appellation_id, nom, couleur)
SELECT d.id, a.id, c.nom, c.couleur
FROM demo_cuvee c
JOIN domaine d ON d.slug = c.domaine
JOIN appellation a ON a.nom = c.appellation;

INSERT INTO millesime (cuvee_id, annee)
SELECT c.id, annee FROM cuvee c CROSS JOIN generate_series(2016, 2022) annee;

-- Prix fictifs : base × qualité du millésime (fictive) × vieillissement
CREATE TEMP TABLE qualite_millesime (annee int, coef numeric);
INSERT INTO qualite_millesime VALUES
 (2016, 1.10), (2017, 0.92), (2018, 1.08), (2019, 1.12), (2020, 1.06), (2021, 0.90), (2022, 1.04);

INSERT INTO observation_prix (millesime_id, prix, source, observe_le)
SELECT m.id,
       round(dc.prix_base * q.coef * (1 + (2022 - m.annee) * 0.06) * o.facteur, 2),
       o.source,
       o.jour
FROM millesime m
JOIN cuvee c       ON c.id = m.cuvee_id
JOIN domaine d     ON d.id = c.domaine_id
JOIN demo_cuvee dc ON dc.domaine = d.slug AND dc.nom = c.nom
JOIN qualite_millesime q ON q.annee = m.annee
CROSS JOIN (VALUES ('CAVISTE', DATE '2025-06-01', 0.94),
                   ('CAVISTE', DATE '2026-06-01', 1.00),
                   ('DOMAINE', DATE '2026-06-01', 0.85)) AS o(source, jour, facteur);

-- ---------------------------------------------------------------------
-- Un lieu-dit et trois parcelles dans le Clos de Vougeot (pour tester l'étape ii)
-- ---------------------------------------------------------------------
INSERT INTO terroir (nom, type, commune, geom)
SELECT 'Le Grand Maupertuis', 'LIEU_DIT', 'Vougeot', ST_Multi(ST_Buffer(ST_PointOnSurface(aire), 0.002, 'quad_segs=1'))
FROM appellation WHERE nom = 'Clos de Vougeot';

INSERT INTO zone_nav (parent_id, niveau, libelle, slug, ordre, terroir_id, geom_simple)
SELECT z.id, 'TERROIR', t.nom, 'vougeot-le-grand-maupertuis', 1, t.id, t.geom
FROM terroir t, zone_nav z WHERE z.slug = 'clos-de-vougeot';

INSERT INTO parcelle (ref_cadastre, terroir_id, surface_ha, geom)
SELECT '217160000A' || lpad(n::text, 4, '0'), t.id, 0.35,
       ST_Multi(ST_MakeEnvelope(ST_X(c) - 0.0015 + n * 0.001, ST_Y(c) - 0.0005,
                                ST_X(c) - 0.0006 + n * 0.001, ST_Y(c) + 0.0005, 4326))
FROM terroir t, ST_PointOnSurface(t.geom) c, generate_series(0, 2) n
WHERE t.nom = 'Le Grand Maupertuis';

INSERT INTO parcelle_appellation
SELECT p.id, a.id FROM parcelle p, appellation a WHERE a.nom = 'Clos de Vougeot';

-- deux domaines se partagent le climat : chacun exploite une parcelle (la troisième est libre)
INSERT INTO exploitation (domaine_id, parcelle_id, surface_ha, depuis)
SELECT d.id, p.id, 0.30, DATE '2012-01-01'
FROM (SELECT id, row_number() OVER (ORDER BY ref_cadastre) AS r FROM parcelle) p
JOIN (SELECT id, row_number() OVER (ORDER BY slug) AS r FROM domaine
      WHERE slug IN ('berthet-rocault', 'vernoux-dalbret')) d ON d.r = p.r;

INSERT INTO composition_cuvee (cuvee_id, parcelle_id, part_pct)
SELECT c.id, e.parcelle_id, 100
FROM exploitation e JOIN cuvee c ON c.domaine_id = e.domaine_id AND c.nom = 'Clos de Vougeot Grand Cru';

REFRESH MATERIALIZED VIEW mv_recherche;
