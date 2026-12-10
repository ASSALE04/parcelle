-- =====================================================================
-- V10 — Accords mets et vins : données de référence
--
-- 1. Styles de vin : un profil type par couleur et par région (ou sous-région), établi d'après
--    les cépages principaux que fixent les cahiers des charges INAO. Les notes (1 à 5) sont des
--    repères de dégustation usuels pour ces cépages, pas des mesures : l'interface le dit.
-- 2. Plats : description objective (protéine, cuisson, gras, sucre, intensité).
-- 3. Règles d'accord : principes classiques de la sommellerie, chacun avec la phrase montrée
--    au visiteur. Les règles qui comparent vin et plat (corps ≈ intensité…) sont en Java.
-- =====================================================================

CREATE TABLE style_de_vin (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    couleur     text NOT NULL CHECK (couleur IN ('ROUGE', 'BLANC', 'ROSE', 'EFFERVESCENT', 'MOELLEUX', 'LIQUOREUX')),
    zone_slug   text,                          -- région ou sous-région ; NULL = style par défaut de la couleur
    libelle     text NOT NULL,
    cepages     text NOT NULL,
    sucre       smallint NOT NULL CHECK (sucre BETWEEN 1 AND 5),
    acidite     smallint NOT NULL CHECK (acidite BETWEEN 1 AND 5),
    tanins      smallint NOT NULL CHECK (tanins BETWEEN 1 AND 5),
    corps       smallint NOT NULL CHECK (corps BETWEEN 1 AND 5),
    aromes      text[] NOT NULL DEFAULT '{}',
    UNIQUE (couleur, zone_slug)
);

COMMENT ON TABLE style_de_vin IS
    'Profil type par couleur et zone, d''après les cépages principaux des cahiers des charges INAO. '
    'Repères de dégustation, pas des mesures.';

INSERT INTO style_de_vin (couleur, zone_slug, libelle, cepages, sucre, acidite, tanins, corps, aromes) VALUES
 -- Rouges
 ('ROUGE', NULL,                   'Rouge',                         'assemblages variés',                    1, 3, 3, 3, '{fruits rouges}'),
 ('ROUGE', 'alsace',               'Rouge d''Alsace',               'pinot noir',                            1, 4, 2, 2, '{fruits rouges,cerise}'),
 ('ROUGE', 'beaujolais',           'Rouge du Beaujolais',           'gamay',                                 1, 3, 2, 2, '{fruits rouges,framboise,pivoine}'),
 ('ROUGE', 'bordeaux',             'Rouge de Bordeaux',             'merlot, cabernet sauvignon, cabernet franc', 1, 3, 4, 4, '{fruits noirs,cassis,cèdre}'),
 ('ROUGE', 'medoc',                'Rouge du Médoc',                'cabernet sauvignon, merlot',            1, 3, 5, 4, '{cassis,cèdre,graphite}'),
 ('ROUGE', 'graves-sauternais',    'Rouge des Graves',              'cabernet sauvignon, merlot',            1, 3, 4, 4, '{fruits noirs,fumé}'),
 ('ROUGE', 'libournais',           'Rouge du Libournais',           'merlot, cabernet franc',                1, 3, 3, 4, '{prune,fruits noirs,truffe}'),
 ('ROUGE', 'bourgogne',            'Rouge de Bourgogne',            'pinot noir',                            1, 4, 3, 3, '{fruits rouges,cerise,sous-bois}'),
 ('ROUGE', 'corse',                'Rouge de Corse',                'nielluccio, sciaccarellu',              1, 3, 3, 3, '{fruits rouges,maquis,épices}'),
 ('ROUGE', 'jura',                 'Rouge du Jura',                 'poulsard, trousseau, pinot noir',       1, 4, 2, 2, '{fruits rouges,épices}'),
 ('ROUGE', 'languedoc-roussillon', 'Rouge du Languedoc-Roussillon', 'grenache, syrah, mourvèdre, carignan',  1, 3, 4, 4, '{fruits noirs,garrigue,épices}'),
 ('ROUGE', 'loire',                'Rouge de Loire',                'cabernet franc',                        1, 4, 3, 3, '{fruits rouges,poivron,violette}'),
 ('ROUGE', 'provence',             'Rouge de Provence',             'grenache, syrah, mourvèdre',            1, 3, 3, 3, '{fruits noirs,garrigue}'),
 ('ROUGE', 'rhone',                'Rouge de la vallée du Rhône',   'syrah, grenache',                       1, 3, 4, 4, '{fruits noirs,poivre,épices}'),
 ('ROUGE', 'savoie-bugey',         'Rouge de Savoie',               'mondeuse, gamay',                       1, 4, 3, 2, '{fruits rouges,poivre}'),
 ('ROUGE', 'sud-ouest',            'Rouge du Sud-Ouest',            'malbec, tannat, cabernets',             1, 3, 5, 4, '{fruits noirs,épices}'),
 -- Blancs secs
 ('BLANC', NULL,                   'Blanc sec',                     'assemblages variés',                    1, 3, 1, 3, '{fruits blancs}'),
 ('BLANC', 'alsace',               'Blanc d''Alsace',               'riesling, pinot gris, gewurztraminer',  2, 4, 1, 3, '{agrumes,fruits exotiques,épices}'),
 ('BLANC', 'beaujolais',           'Blanc du Beaujolais',           'chardonnay',                            1, 3, 1, 3, '{fruits blancs,fleurs blanches}'),
 ('BLANC', 'bordeaux',             'Blanc sec de Bordeaux',         'sauvignon, sémillon',                   1, 4, 1, 3, '{agrumes,buis}'),
 ('BLANC', 'bourgogne',            'Blanc de Bourgogne',            'chardonnay',                            1, 4, 1, 3, '{beurre,noisette,fruits blancs}'),
 ('BLANC', 'chablis-auxerrois',    'Blanc de Chablis',              'chardonnay',                            1, 5, 1, 2, '{agrumes,minéral,iode}'),
 ('BLANC', 'corse',                'Blanc de Corse',                'vermentinu',                            1, 3, 1, 3, '{agrumes,fleurs blanches}'),
 ('BLANC', 'jura',                 'Blanc du Jura',                 'savagnin, chardonnay',                  1, 4, 1, 3, '{noix,épices}'),
 ('BLANC', 'languedoc-roussillon', 'Blanc du Languedoc-Roussillon', 'grenache blanc, roussanne, vermentino', 1, 3, 1, 3, '{fruits blancs,garrigue}'),
 ('BLANC', 'loire',                'Blanc de Loire',                'sauvignon, chenin',                     1, 5, 1, 2, '{agrumes,minéral}'),
 ('BLANC', 'provence',             'Blanc de Provence',             'rolle, ugni blanc',                     1, 3, 1, 2, '{agrumes,fleurs blanches}'),
 ('BLANC', 'rhone',                'Blanc de la vallée du Rhône',   'viognier, marsanne, roussanne',         1, 2, 1, 4, '{abricot,fleurs blanches}'),
 ('BLANC', 'savoie-bugey',         'Blanc de Savoie',               'jacquère, altesse',                     1, 4, 1, 2, '{agrumes,fleurs blanches}'),
 ('BLANC', 'sud-ouest',            'Blanc du Sud-Ouest',            'gros manseng, sauvignon, mauzac',       2, 4, 1, 3, '{fruits exotiques,agrumes}'),
 -- Rosés
 ('ROSE',  NULL,                   'Rosé',                          'assemblages variés',                    1, 3, 1, 2, '{fruits rouges,agrumes}'),
 ('ROSE',  'bordeaux',             'Rosé et clairet de Bordeaux',   'merlot, cabernets',                     1, 3, 2, 3, '{fruits rouges}'),
 ('ROSE',  'provence',             'Rosé de Provence',              'grenache, cinsault',                    1, 3, 1, 2, '{agrumes,pêche}'),
 ('ROSE',  'rhone',                'Rosé de la vallée du Rhône',    'grenache, cinsault',                    1, 3, 2, 3, '{fruits rouges,épices}'),
 -- Autres styles (aucune cuvée aujourd'hui, mais conseillés quand ils conviennent)
 ('EFFERVESCENT', NULL,            'Effervescent',                  'crémants, méthode traditionnelle',      1, 5, 1, 2, '{brioche,agrumes}'),
 ('MOELLEUX',     NULL,            'Blanc moelleux',                'chenin, gros manseng, gewurztraminer',  4, 4, 1, 3, '{miel,fruits exotiques}'),
 ('LIQUOREUX',    NULL,            'Blanc liquoreux',               'sémillon, chenin (pourriture noble)',   5, 4, 1, 4, '{miel,abricot sec,safran}');

-- ---------------------------------------------------------------------
-- Profil effectif d'une cuvée : son profil propre, sinon celui de son appellation,
-- sinon le style de sa sous-région, de sa région, ou de sa couleur.
-- Les grands crus gagnent un point de corps (concentration).
-- ---------------------------------------------------------------------
CREATE VIEW v_style_cuvee AS
SELECT DISTINCT ON (c.id)
       c.id AS cuvee_id, s.id AS style_id
FROM cuvee c
LEFT JOIN LATERAL (SELECT zones FROM mv_recherche m WHERE m.cuvee_id = c.id LIMIT 1) m ON true
JOIN style_de_vin s
  ON s.couleur = c.couleur
 AND (s.zone_slug IS NULL
      OR s.zone_slug IN (SELECT z.slug FROM zone_nav z WHERE z.id = ANY (m.zones)))
LEFT JOIN zone_nav zs ON zs.slug = s.zone_slug
ORDER BY c.id,
         CASE zs.niveau WHEN 'SOUS_REGION' THEN 2 WHEN 'REGION' THEN 1 ELSE 0 END DESC;

DROP VIEW v_profil_effectif;
CREATE VIEW v_profil_effectif AS
SELECT c.id                                                     AS cuvee_id,
       c.couleur,
       COALESCE(pc.sucre,   pa.sucre,   s.sucre)                AS sucre,
       COALESCE(pc.acidite, pa.acidite, s.acidite)              AS acidite,
       COALESCE(pc.tanins,  pa.tanins,  s.tanins)               AS tanins,
       COALESCE(pc.corps,   pa.corps,
                LEAST(5, s.corps + CASE WHEN a.type = 'GRAND_CRU' THEN 1 ELSE 0 END)) AS corps,
       COALESCE(pc.aromes,  pa.aromes,  s.aromes, '{}')         AS aromes,
       s.libelle                                                AS style,
       s.cepages,
       CASE
           WHEN pc.id IS NOT NULL THEN 'CUVEE'
           WHEN pa.id IS NOT NULL THEN 'APPELLATION'
           WHEN s.id  IS NOT NULL THEN 'STYLE'
           ELSE 'AUCUN'
       END                                                      AS origine
FROM cuvee c
JOIN appellation a ON a.id = c.appellation_id
LEFT JOIN profil_sensoriel pc ON pc.cuvee_id = c.id
LEFT JOIN profil_sensoriel pa ON pa.appellation_id = c.appellation_id
LEFT JOIN v_style_cuvee vs ON vs.cuvee_id = c.id
LEFT JOIN style_de_vin s ON s.id = vs.style_id;

-- ---------------------------------------------------------------------
-- Plats
-- ---------------------------------------------------------------------
CREATE TEMP TABLE nouveaux_plats (nom text, categorie text, proteine text, cuisson text,
                                  gras smallint, sucre smallint, intensite smallint);
INSERT INTO nouveaux_plats VALUES
 -- Entrées
 ('Huîtres',                         'ENTREE',  'CRUSTACE',       'CRU',    1, 1, 2),
 ('Plateau de fruits de mer',        'ENTREE',  'CRUSTACE',       'VAPEUR', 1, 1, 2),
 ('Saumon fumé',                     'ENTREE',  'POISSON',        'CRU',    3, 1, 3),
 ('Foie gras mi-cuit',               'ENTREE',  'AUCUNE',         'POCHE',  5, 2, 4),
 ('Escargots de Bourgogne',          'ENTREE',  'AUCUNE',         'ROTI',   4, 1, 4),
 ('Jambon persillé',                 'ENTREE',  'VIANDE_BLANCHE', 'POCHE',  2, 1, 3),
 ('Œufs en meurette',                'ENTREE',  'AUCUNE',         'MIJOTE', 3, 1, 4),
 ('Salade de chèvre chaud',          'ENTREE',  'FROMAGE',        'GRILLE', 3, 1, 3),
 ('Quiche lorraine',                 'ENTREE',  'VIANDE_BLANCHE', 'ROTI',   4, 1, 3),
 ('Soupe à l''oignon gratinée',      'ENTREE',  'VEGETAL',        'MIJOTE', 3, 2, 3),
 ('Asperges sauce mousseline',       'ENTREE',  'VEGETAL',        'VAPEUR', 3, 1, 2),
 -- Plats
 ('Bœuf bourguignon',                'PLAT',    'VIANDE_ROUGE',   'MIJOTE', 4, 1, 5),
 ('Entrecôte grillée',               'PLAT',    'VIANDE_ROUGE',   'GRILLE', 4, 1, 4),
 ('Gigot d''agneau rôti',            'PLAT',    'VIANDE_ROUGE',   'ROTI',   3, 1, 4),
 ('Magret de canard',                'PLAT',    'VIANDE_ROUGE',   'GRILLE', 4, 1, 4),
 ('Cassoulet',                       'PLAT',    'VIANDE_BLANCHE', 'MIJOTE', 5, 1, 5),
 ('Poulet rôti',                     'PLAT',    'VIANDE_BLANCHE', 'ROTI',   2, 1, 2),
 ('Blanquette de veau',              'PLAT',    'VIANDE_BLANCHE', 'MIJOTE', 4, 1, 2),
 ('Coq au vin',                      'PLAT',    'VIANDE_BLANCHE', 'MIJOTE', 3, 1, 4),
 ('Choucroute garnie',               'PLAT',    'VIANDE_BLANCHE', 'MIJOTE', 4, 1, 4),
 ('Civet de lièvre',                 'PLAT',    'GIBIER',         'MIJOTE', 4, 1, 5),
 ('Chevreuil sauce grand veneur',    'PLAT',    'GIBIER',         'ROTI',   3, 2, 5),
 ('Sole meunière',                   'PLAT',    'POISSON',        'FRIT',   3, 1, 2),
 ('Bar grillé',                      'PLAT',    'POISSON',        'GRILLE', 2, 1, 2),
 ('Bouillabaisse',                   'PLAT',    'POISSON',        'MIJOTE', 3, 1, 4),
 ('Moules marinières',               'PLAT',    'CRUSTACE',       'VAPEUR', 2, 1, 2),
 ('Risotto aux champignons',         'PLAT',    'VEGETAL',        'MIJOTE', 3, 1, 3),
 ('Ratatouille',                     'PLAT',    'VEGETAL',        'MIJOTE', 2, 1, 3),
 ('Fondue savoyarde',                'PLAT',    'FROMAGE',        'MIJOTE', 5, 1, 4),
 ('Tartiflette',                     'PLAT',    'FROMAGE',        'ROTI',   5, 1, 4),
 -- Fromages
 ('Comté affiné',                    'FROMAGE', 'FROMAGE',        'AUCUNE', 4, 1, 4),
 ('Époisses',                        'FROMAGE', 'FROMAGE',        'AUCUNE', 4, 1, 5),
 ('Chèvre frais',                    'FROMAGE', 'FROMAGE',        'AUCUNE', 2, 1, 2),
 ('Brie de Meaux',                   'FROMAGE', 'FROMAGE',        'AUCUNE', 4, 1, 3),
 ('Munster',                         'FROMAGE', 'FROMAGE',        'AUCUNE', 4, 1, 5),
 ('Roquefort',                       'FROMAGE', 'FROMAGE',        'AUCUNE', 5, 1, 5),
 -- Desserts
 ('Tarte au citron meringuée',       'DESSERT', 'AUCUNE',         'AUCUNE', 2, 4, 3),
 ('Tarte Tatin',                     'DESSERT', 'AUCUNE',         'AUCUNE', 3, 5, 3),
 ('Fondant au chocolat',             'DESSERT', 'AUCUNE',         'AUCUNE', 4, 5, 5),
 ('Crème brûlée',                    'DESSERT', 'AUCUNE',         'AUCUNE', 4, 4, 2),
 ('Salade de fruits rouges',         'DESSERT', 'VEGETAL',        'AUCUNE', 1, 3, 2);

INSERT INTO plat (nom, categorie) SELECT nom, categorie FROM nouveaux_plats;
INSERT INTO profil_plat (plat_id, proteine, cuisson, gras, sucre, intensite)
SELECT p.id, n.proteine, n.cuisson, n.gras, n.sucre, n.intensite
FROM nouveaux_plats n JOIN plat p ON p.nom = n.nom;

-- ---------------------------------------------------------------------
-- Règles d'accord : principes classiques, avec la phrase montrée au visiteur
-- ---------------------------------------------------------------------
INSERT INTO regle_accord (code, vin_attribut, vin_operateur, vin_valeur, plat_attribut, plat_operateur, plat_valeur, poids, explication) VALUES
 ('TANINS_POISSON',      'TANINS',  '>=', '4',      'PROTEINE',  '=', 'POISSON',        -3,
  'Des tanins fermes et du poisson laissent un goût métallique.'),
 ('TANINS_CRUSTACE',     'TANINS',  '>=', '3',      'PROTEINE',  '=', 'CRUSTACE',       -3,
  'Les tanins durcissent l’iode des coquillages et crustacés.'),
 ('ROUGE_CRUSTACE',      'COULEUR', '=',  'ROUGE',  'PROTEINE',  '=', 'CRUSTACE',       -1.5,
  'Le rouge écrase la délicatesse des fruits de mer.'),
 ('BLANC_POISSON',       'COULEUR', '=',  'BLANC',  'PROTEINE',  '=', 'POISSON',         2,
  'Un blanc sec souligne la finesse du poisson.'),
 ('BLANC_CRUSTACE',      'COULEUR', '=',  'BLANC',  'PROTEINE',  '=', 'CRUSTACE',        2.5,
  'Vivacité du blanc et iode : l’accord classique des fruits de mer.'),
 ('ACIDITE_CRUSTACE',    'ACIDITE', '>=', '4',      'PROTEINE',  '=', 'CRUSTACE',        1,
  'Une belle acidité répond au salin de la mer.'),
 ('ROUGE_VIANDE_ROUGE',  'COULEUR', '=',  'ROUGE',  'PROTEINE',  '=', 'VIANDE_ROUGE',    2,
  'Les tanins du rouge se lient aux protéines de la viande rouge et l’assouplissent.'),
 ('TANINS_VIANDE_ROUGE', 'TANINS',  '>=', '4',      'PROTEINE',  '=', 'VIANDE_ROUGE',    1,
  'Une viande rouge charnue supporte des tanins fermes.'),
 ('BLANC_VIANDE_ROUGE',  'COULEUR', '=',  'BLANC',  'PROTEINE',  '=', 'VIANDE_ROUGE',   -1,
  'Un blanc manque de structure face à une viande rouge.'),
 ('ROUGE_GIBIER',        'COULEUR', '=',  'ROUGE',  'PROTEINE',  '=', 'GIBIER',          2,
  'Le gibier appelle un rouge de caractère.'),
 ('LEGER_GIBIER',        'TANINS',  '<=', '2',      'PROTEINE',  '=', 'GIBIER',         -1,
  'Un vin trop léger s’efface devant la puissance du gibier.'),
 ('EPICES_GIBIER',       'AROME',   'CONTIENT', 'épices', 'PROTEINE', '=', 'GIBIER',     0.5,
  'Les notes épicées du vin font écho aux saveurs sauvages du plat.'),
 ('BLANC_VIANDE_BLANCHE','COULEUR', '=',  'BLANC',  'PROTEINE',  '=', 'VIANDE_BLANCHE',  1,
  'Une viande blanche s’entend avec un blanc ample.'),
 ('ROUGE_VIANDE_BLANCHE','COULEUR', '=',  'ROUGE',  'PROTEINE',  '=', 'VIANDE_BLANCHE',  0.5,
  'Une viande blanche accepte un rouge souple.'),
 ('BLANC_FROMAGE',       'COULEUR', '=',  'BLANC',  'PROTEINE',  '=', 'FROMAGE',         1.5,
  'Beaucoup de fromages préfèrent un blanc : le gras du fromage durcit les tanins d’un rouge.'),
 ('TANINS_FROMAGE',      'TANINS',  '>=', '4',      'PROTEINE',  '=', 'FROMAGE',        -1.5,
  'Les tanins fermes deviennent amers au contact d’un fromage gras.'),
 ('ROSE_ENTREE',         'COULEUR', '=',  'ROSE',   'CATEGORIE', '=', 'ENTREE',          1,
  'Le rosé, frais et fruité, accompagne volontiers les entrées.'),
 ('ROSE_LEGUMES',        'COULEUR', '=',  'ROSE',   'PROTEINE',  '=', 'VEGETAL',         1,
  'Le rosé aime la cuisine des légumes du soleil.'),
 ('DOUX_DESSERT',        'SUCRE',   '>=', '3',      'CATEGORIE', '=', 'DESSERT',         3,
  'Au dessert, un vin doux.'),
 ('ROUGE_DESSERT',       'COULEUR', '=',  'ROUGE',  'CATEGORIE', '=', 'DESSERT',        -2,
  'Un rouge sec paraît amer face au sucre.'),
 ('BULLES_FRITURE',      'COULEUR', '=',  'EFFERVESCENT', 'CUISSON', '=', 'FRIT',        1.5,
  'Les bulles nettoient le palais du gras de la cuisson.'),
 ('DOUX_FOIE_GRAS',      'SUCRE',   '>=', '4',      'GRAS',      '>=', '5',              2,
  'Un vin doux et un mets très riche : l’accord du foie gras et du liquoreux.');
DROP TABLE nouveaux_plats;
