-- =====================================================================
-- Données commerciales FICTIVES posées sur le référentiel réel
--
--   • Côte de Nuits et Pauillac : des domaines exploitent de VRAIES parcelles cadastrales,
--     leurs cuvées sont composées de ces parcelles (la base vérifie la cohérence) ;
--   • autres régions : quelques domaines par région, cuvées au niveau de l'appellation ;
--   • prix = base(type d'appellation) × qualité du millésime × vieillissement × bruit.
--
-- Noms de domaines inventés, générés à partir de syllabes : aucune marque réelle.
-- Graine fixe : deux exécutions produisent exactement les mêmes données.
-- =====================================================================
\set ON_ERROR_STOP on
SET client_min_messages = warning;
BEGIN;
SELECT setseed(0.20261209);

-- On vide les données commerciales, pas les comptes : un TRUNCATE domaine CASCADE
-- emporterait aussi « utilisateur » (clé vers le domaine géré), donc le compte administrateur.
DELETE FROM profil_sensoriel WHERE cuvee_id IS NOT NULL;     -- les profils d'appellation restent
TRUNCATE avis_accord, favori, media, classement, observation_prix, millesime,
         composition_cuvee, exploitation RESTART IDENTITY;
DELETE FROM cuvee;
UPDATE utilisateur SET domaine_id = NULL WHERE domaine_id IS NOT NULL;
DELETE FROM domaine;
SELECT setval(pg_get_serial_sequence('cuvee', 'id'), 1, false),
       setval(pg_get_serial_sequence('domaine', 'id'), 1, false);

-- ---------------------------------------------------------------------
-- Générateur de noms
-- ---------------------------------------------------------------------
CREATE TEMP TABLE syllabe (rang int, debut text, fin text);
INSERT INTO syllabe VALUES
 (1,'Ber','thaud'), (2,'Mor','ancey'), (3,'Val','escure'), (4,'Ros','elier'), (5,'Dar','vieux'),
 (6,'Lan','gerot'), (7,'Ver','noux'), (8,'Cha','brières'), (9,'Fon','tenil'), (10,'Mal','avergne'),
 (11,'Sau','vagnac'), (12,'Bel','court'), (13,'Gran','dmaison'), (14,'Pey','rolle'), (15,'Roc','hefort'),
 (16,'Mon','taubert'), (17,'Lar','oque'), (18,'Bru','nelière'), (19,'Cas','tagnet'), (20,'Ser','vagnet');

CREATE FUNCTION pg_temp.nom_famille(n int) RETURNS text LANGUAGE sql IMMUTABLE AS $$
    SELECT a.debut || b.fin || CASE WHEN n % 3 = 0 THEN '-' || c.debut || d.fin ELSE '' END
    FROM syllabe a, syllabe b, syllabe c, syllabe d
    WHERE a.rang = 1 + (n * 7) % 20 AND b.rang = 1 + (n * 13 + 3) % 20
      AND c.rang = 1 + (n * 11 + 5) % 20 AND d.rang = 1 + (n * 17 + 9) % 20
$$;

CREATE FUNCTION pg_temp.slug(t text) RETURNS text
LANGUAGE sql IMMUTABLE AS $$ SELECT trim(both '-' FROM regexp_replace(normaliser(t), '[^a-z0-9]+', '-', 'g')) $$;

-- Prix de base d'une bouteille selon le type d'appellation (€)
CREATE TEMP TABLE prix_base (type text, prix numeric);
INSERT INTO prix_base VALUES
 ('REGIONALE', 14), ('SOUS_REGIONALE', 22), ('COMMUNALE', 48), ('PREMIER_CRU', 95), ('GRAND_CRU', 260);

-- ---------------------------------------------------------------------
-- 1. Domaines des communes détaillées (exploitent de vraies parcelles)
-- ---------------------------------------------------------------------
CREATE TEMP TABLE commune_detaillee (insee text, nom text, cp text, bordeaux boolean, nb_domaines int);
INSERT INTO commune_detaillee VALUES
 ('21295','Gevrey-Chambertin','21220',false,6), ('21442','Morey-Saint-Denis','21220',false,3),
 ('21133','Chambolle-Musigny','21220',false,3), ('21716','Vougeot','21640',false,2),
 ('21267','Flagey-Echézeaux','21640',false,2), ('21714','Vosne-Romanée','21700',false,4),
 ('21464','Nuits-Saint-Georges','21700',false,5), ('33314','Pauillac','33250',true,6);

INSERT INTO domaine (nom, slug, adresse, code_postal, commune, position)
SELECT CASE WHEN c.bordeaux THEN 'Château ' ELSE 'Domaine ' END || pg_temp.nom_famille(n.i),
       pg_temp.slug(c.nom || '-' || pg_temp.nom_famille(n.i)),
       (3 + (n.i * 7) % 40) || ', ' || (ARRAY['rue de la Croix','route des Grands Crus','chemin des Vignes',
                                               'rue du Château','place de l''Église'])[1 + n.i % 5],
       c.cp, c.nom,
       ST_PointOnSurface((SELECT ST_Union(t.geom) FROM terroir t WHERE t.commune = c.nom))
FROM commune_detaillee c
CROSS JOIN generate_series(1, c.nb_domaines) g(i)
CROSS JOIN LATERAL (SELECT (abs(hashtext(c.insee)) % 1000) + g.i AS i) n;

-- Chaque domaine exploite des parcelles de sa commune (tirées au hasard, sans doublon)
CREATE TEMP TABLE parcelle_commune AS
SELECT p.id AS parcelle_id, p.surface_ha, t.commune, random() AS tirage
FROM parcelle p
JOIN terroir t ON t.id = p.terroir_id;

CREATE TEMP TABLE attribution AS
SELECT pc.parcelle_id, pc.surface_ha, d.id AS domaine_id
FROM (SELECT pc.*, row_number() OVER (PARTITION BY pc.commune ORDER BY pc.tirage) AS rang,
             count(*) OVER (PARTITION BY pc.commune) AS total
      FROM parcelle_commune pc) pc
JOIN LATERAL (
    SELECT d.id, row_number() OVER (ORDER BY d.id) - 1 AS k, count(*) OVER () AS nb
    FROM domaine d WHERE d.commune = pc.commune
) d ON d.k = pc.rang % d.nb
WHERE pc.rang <= least(400, pc.total * 0.4);   -- 40 % des parcelles d'une commune, 400 au plus

-- Chaque parcelle tirée est exploitée par un seul domaine, depuis une date fictive
INSERT INTO exploitation (domaine_id, parcelle_id, surface_ha, depuis)
SELECT domaine_id, parcelle_id, round(surface_ha * 0.9, 4), DATE '2005-01-01' + (random() * 3000)::int
FROM attribution
WHERE surface_ha > 0;

-- ---------------------------------------------------------------------
-- 2. Cuvées des communes détaillées : une par (domaine, appellation la plus précise de ses parcelles)
-- ---------------------------------------------------------------------
CREATE TEMP TABLE parcelle_meilleure_appellation AS
SELECT DISTINCT ON (e.domaine_id, pa.parcelle_id)
       e.domaine_id, pa.parcelle_id, a.id AS appellation_id, a.type, a.nom
FROM exploitation e
JOIN parcelle_appellation pa ON pa.parcelle_id = e.parcelle_id
JOIN appellation a ON a.id = pa.appellation_id
ORDER BY e.domaine_id, pa.parcelle_id,
         CASE a.type WHEN 'GRAND_CRU' THEN 0 WHEN 'PREMIER_CRU' THEN 1 WHEN 'COMMUNALE' THEN 2
                     WHEN 'SOUS_REGIONALE' THEN 3 ELSE 4 END,
         ST_Area(a.aire);

-- au plus 4 cuvées par domaine, en privilégiant les appellations les plus prestigieuses
CREATE TEMP TABLE cuvee_prevue AS
SELECT domaine_id, appellation_id, type, nom
FROM (SELECT DISTINCT domaine_id, appellation_id, type, nom,
             dense_rank() OVER (PARTITION BY domaine_id
                                ORDER BY CASE type WHEN 'GRAND_CRU' THEN 0 WHEN 'PREMIER_CRU' THEN 1
                                                   WHEN 'COMMUNALE' THEN 2 ELSE 3 END, appellation_id) AS r
      FROM parcelle_meilleure_appellation) x
WHERE r <= 4;

INSERT INTO cuvee (domaine_id, appellation_id, nom, couleur, description)
SELECT cp.domaine_id, cp.appellation_id,
       CASE WHEN d.nom LIKE 'Château %' AND cp.type = 'COMMUNALE' THEN d.nom ELSE cp.nom END,
       'ROUGE',
       'Cuvée fictive issue de parcelles réelles (' || cp.nom || ').'
FROM cuvee_prevue cp
JOIN domaine d ON d.id = cp.domaine_id
ON CONFLICT (domaine_id, nom) DO NOTHING;

-- Composition : les parcelles du domaine dans cette appellation, en parts égales (somme ≤ 100 %)
INSERT INTO composition_cuvee (cuvee_id, parcelle_id, part_pct)
SELECT c.id, pma.parcelle_id,
       floor(10000.0 / count(*) OVER (PARTITION BY c.id)) / 100
FROM cuvee c
JOIN parcelle_meilleure_appellation pma
  ON pma.domaine_id = c.domaine_id AND pma.appellation_id = c.appellation_id;

-- ---------------------------------------------------------------------
-- 3. Domaines des autres appellations (cuvées au niveau de l'appellation, sans parcelles)
-- ---------------------------------------------------------------------
-- Région de chaque appellation (en remontant l'arbre de navigation)
CREATE TEMP TABLE appellation_region AS
WITH RECURSIVE lien AS (
    SELECT z.appellation_id, z.id AS zone_id FROM zone_nav z WHERE z.appellation_id IS NOT NULL
    UNION ALL SELECT za.appellation_id, za.zone_id FROM zone_appellation za
), remontee AS (
    SELECT l.appellation_id, z.id, z.parent_id, z.niveau, z.libelle
    FROM lien l JOIN zone_nav z ON z.id = l.zone_id
    UNION ALL
    SELECT r.appellation_id, z.id, z.parent_id, z.niveau, z.libelle
    FROM remontee r JOIN zone_nav z ON z.id = r.parent_id
)
SELECT DISTINCT ON (a.id) a.id AS appellation_id, a.nom, a.type, r.libelle AS region
FROM appellation a
JOIN remontee r ON r.appellation_id = a.id AND r.niveau = 'REGION'
WHERE a.type IN ('COMMUNALE','SOUS_REGIONALE','GRAND_CRU')
  AND NOT EXISTS (SELECT 1 FROM cuvee c WHERE c.appellation_id = a.id)   -- déjà servies par l'étape 2
ORDER BY a.id;

-- Couleurs qu'une appellation peut produire. Le domaine est fictif, le vin ne doit pas l'être :
-- pas de Muscat du Cap Corse rouge ni de Pauillac blanc.
--   • la catégorie INAO (fichier des aires) dit si le vin est doux naturel, de liqueur,
--     liquoreux (« triées successives »), effervescent ou tranquille ;
--   • pour les vins tranquilles, la couleur vient des cahiers des charges, résumés ici par des
--     règles sur le nom ; ailleurs, les couleurs usuelles de la région.
-- Un tableau vide écarte l'appellation (vins doux rouges, faute de style « rouge doux »).
-- Les doublons dans un tableau pondèrent le tirage.
CREATE TEMP TABLE categorie_inao AS
SELECT DISTINCT ON (id_denom) id_denom::text AS code_inao, categorie
FROM import.inao_aoc ORDER BY id_denom;

CREATE FUNCTION pg_temp.couleurs(nom text, categorie text, region text) RETURNS text[]
LANGUAGE sql IMMUTABLE AS $$
    SELECT (CASE
        WHEN categorie IS NULL OR categorie NOT ILIKE '%vin%'                    THEN '{}'
        -- vins doux naturels et vins de liqueur : les muscats sont blancs ; Banyuls, Rivesaltes… rouges ou ambrés
        WHEN (categorie ILIKE '%doux naturel%' OR categorie ILIKE '%vin de liqueur%')
             AND categorie NOT ILIKE '%tranquille%'
            THEN CASE WHEN n ~ '^muscat' OR categorie NOT ILIKE '%doux naturel%' THEN '{MOELLEUX}' ELSE '{}' END
        WHEN n ~ '^muscat'                                                       THEN '{MOELLEUX}'
        -- liquoreux : pourriture noble, récolte par tries successives
        WHEN categorie ILIKE '%triees successives%' AND categorie NOT ILIKE '%tranquille%' THEN '{LIQUOREUX}'
        WHEN n ~ '^(monbazillac|saussignac|haut-montravel)'                       THEN '{LIQUOREUX}'
        WHEN n ~ '^(jurancon sec)'                                                THEN '{BLANC}'
        WHEN n ~ '^(jurancon|rosette|cotes de montravel|anjou-coteaux de la loire|coteaux de saumur)' THEN '{MOELLEUX}'
        -- effervescents seuls (crémants, méthode ancestrale)
        WHEN categorie ILIKE '%mousseux%' AND categorie NOT ILIKE '%tranquille%' THEN '{EFFERVESCENT}'
        -- tranquilles : blancs
        WHEN n ~ ('^(chablis|petit chablis|pouilly-fu|pouilly-loche|pouilly-vinzelles|pouilly-sur-loire|saint-veran|vire-clesse'
               || '|montagny|bouzeron|bourgogne aligote|condrieu|chateau-grillet|savennieres|coulee de serrant|jasnieres'
               || '|vouvray|montlouis|muscadet|picpoul|entre-deux-mers|alsace|saint-peray|seyssel|crepy|roussette'
               || '|chateau-chalon|l.etoile|quincy|pacherenc|clairette|corton-charlemagne|charlemagne|meursault'
               || '|puligny|chevalier-montrachet|batard-montrachet|bienvenues|criots|montrachet)')
            THEN '{BLANC}'
        -- tranquilles : rosés
        WHEN n ~ '^(tavel|rose de loire|rose d.anjou|cabernet d.anjou|cabernet de saumur|touraine noble joue|rose des riceys)'
            THEN '{ROSE}'
        -- tranquilles : rouges
        WHEN n ~ ('^(pauillac|margaux|saint-julien|saint-estephe|listrac|moulis|pomerol|lalande|medoc|haut-medoc'
               || '|fronsac|canon fronsac|cote rotie|cornas|cahors|madiran|irancy|brouilly|cote de brouilly|fleurie'
               || '|morgon|chenas|julienas|moulin-a-vent|regnie|chiroubles|saint-amour|gevrey|chambolle|morey'
               || '|vosne|nuits-saint-georges|fixin|pommard|volnay|bourgueil|saint-nicolas|saumur-champigny|pecharmant'
               || '|cote de nuits-villages|maury)')
             OR n ~ 'saint-emilion'
            THEN '{ROUGE}'
        WHEN n ~ '^gigondas'                                                      THEN '{ROUGE,ROUGE,ROSE}'
        WHEN n ~ '^(hermitage|crozes-hermitage|saint-joseph|chateauneuf-du-pape)' THEN '{ROUGE,ROUGE,BLANC}'
        WHEN n ~ '^(sancerre|menetou-salon|reuilly)'                              THEN '{BLANC,BLANC,ROUGE,ROSE}'
        -- ailleurs : les couleurs usuelles de la région
        WHEN region = 'Provence'                                                  THEN '{ROSE,ROSE,ROUGE,BLANC}'
        WHEN region IN ('Corse', 'Languedoc-Roussillon', 'Vallée du Rhône')       THEN '{ROUGE,ROUGE,ROSE,BLANC}'
        WHEN region IN ('Alsace', 'Savoie et Bugey', 'Jura')                      THEN '{BLANC,BLANC,ROUGE}'
        ELSE '{ROUGE,ROUGE,BLANC}'
    END)::text[]
    FROM (SELECT normaliser(nom) AS n) x
$$;

ALTER TABLE appellation_region ADD COLUMN couleurs text[];
UPDATE appellation_region ar
SET couleurs = pg_temp.couleurs(ar.nom, ci.categorie, ar.region)
FROM appellation a LEFT JOIN categorie_inao ci ON ci.code_inao = a.code_inao
WHERE a.id = ar.appellation_id;
DELETE FROM appellation_region WHERE couleurs IS NULL OR cardinality(couleurs) = 0;

-- Appellations que tout amateur cherchera : toujours présentes au catalogue
CREATE TEMP TABLE appellation_phare (nom text PRIMARY KEY);
INSERT INTO appellation_phare VALUES
 ('Chablis'), ('Sancerre'), ('Pouilly-Fumé'), ('Vouvray'), ('Muscadet Sèvre et Maine'), ('Chinon'),
 ('Coteaux du Layon'), ('Sauternes'), ('Margaux'), ('Pomerol'), ('Saint-Emilion grand cru'),
 ('Pessac-Léognan'), ('Meursault'), ('Pouilly-Fuissé'), ('Morgon'), ('Fleurie'), ('Côte Rôtie'),
 ('Condrieu'), ('Hermitage'), ('Crozes-Hermitage'), ('Châteauneuf-du-Pape'), ('Gigondas'), ('Tavel'),
 ('Bandol'), ('Côtes de Provence'), ('Cahors'), ('Madiran'), ('Jurançon'),
 ('Muscat de Beaumes-de-Venise'), ('Muscat du Cap Corse'), ('Macvin du Jura'), ('Patrimonio');

-- Jusqu'à 5 domaines par région, chacun installé dans une commune réelle de son appellation principale
CREATE TEMP TABLE domaine_autre AS
SELECT x.*, pg_temp.nom_famille((3000 + x.rang * 37 + length(x.region) * 101)::int) AS famille
FROM (
    SELECT ar.*, row_number() OVER (PARTITION BY ar.region ORDER BY random()) AS rang,
           (SELECT COALESCE(i.insee, i.insee2011) FROM import.inao_aoc i WHERE i.id_denom::text = a.code_inao
             ORDER BY i.insee IS NULL, i.insee LIMIT 1) AS insee,
           (SELECT COALESCE(i.nomcom, i.nomcom2011) FROM import.inao_aoc i WHERE i.id_denom::text = a.code_inao
             ORDER BY i.insee IS NULL, i.insee LIMIT 1) AS nomcom
    FROM appellation_region ar JOIN appellation a ON a.id = ar.appellation_id
) x
WHERE x.rang <= 5 OR x.nom IN (SELECT nom FROM appellation_phare);

INSERT INTO domaine (nom, slug, code_postal, commune)
SELECT CASE WHEN region IN ('Bordeaux','Sud-Ouest') THEN 'Château ' ELSE 'Domaine ' END || famille,
       pg_temp.slug(famille || '-' || insee),
       CASE WHEN left(insee, 2) IN ('2A','2B') THEN '20' ELSE left(insee, 2) END || '000',  -- code postal approximatif (Corse : 2A/2B → 20)
       initcap(lower(nomcom))
FROM domaine_autre
ON CONFLICT (slug) DO NOTHING;

-- 1 à 3 cuvées : l'appellation principale + d'autres de la même région
INSERT INTO cuvee (domaine_id, appellation_id, nom, couleur)
SELECT d.id, ar.appellation_id, ar.nom,
       ar.couleurs[1 + (abs(hashtext(ar.nom || d.slug)) % cardinality(ar.couleurs))]
FROM domaine_autre da
JOIN domaine d ON d.slug = pg_temp.slug(da.famille || '-' || da.insee)
JOIN LATERAL (
    SELECT da.appellation_id, da.nom, da.couleurs
    UNION
    SELECT autres.appellation_id, autres.nom, autres.couleurs
    FROM (SELECT ar.appellation_id, ar.nom, ar.couleurs,
                 row_number() OVER (ORDER BY abs(hashtext(ar.nom || d.slug))) AS rn
          FROM appellation_region ar
          WHERE ar.region = da.region AND ar.appellation_id <> da.appellation_id) autres
    WHERE autres.rn <= abs(hashtext(d.slug)) % 3          -- 0 à 2 cuvées de plus
) ar ON true
ON CONFLICT (domaine_id, nom) DO NOTHING;

-- ---------------------------------------------------------------------
-- ---------------------------------------------------------------------
-- 4. Millésimes et prix
-- ---------------------------------------------------------------------
INSERT INTO millesime (cuvee_id, annee)
SELECT c.id, a FROM cuvee c CROSS JOIN generate_series(2015, 2022) a;

-- Qualité du millésime : un coefficient par année (fictif, pas un jugement réel)
CREATE TEMP TABLE qualite (annee int, coef numeric);
INSERT INTO qualite SELECT a, round((0.88 + random() * 0.30)::numeric, 2) FROM generate_series(2015, 2022) a;

-- Facteur propre à chaque cuvée (réputation du domaine, fictive)
CREATE TEMP TABLE facteur_cuvee AS
SELECT c.id AS cuvee_id, (pb.prix * (0.7 + random() * 0.9))::numeric AS base
FROM cuvee c JOIN appellation a ON a.id = c.appellation_id JOIN prix_base pb ON pb.type = a.type;

-- Une observation par trimestre depuis 2024 chez le caviste, plus le prix au domaine
INSERT INTO observation_prix (millesime_id, prix, source, observe_le)
SELECT m.id,
       round(fc.base * q.coef * (1 + (2026 - m.annee) * 0.05)
             * (1 + (o.jour - DATE '2024-01-01') / 3650.0)          -- légère hausse dans le temps
             * o.facteur * (0.95 + random() * 0.10)::numeric, 2),
       o.source, o.jour
FROM millesime m
JOIN facteur_cuvee fc ON fc.cuvee_id = m.cuvee_id
JOIN qualite q ON q.annee = m.annee
CROSS JOIN (SELECT 'CAVISTE' AS source, d::date AS jour, 1.0 AS facteur
            FROM generate_series(DATE '2024-01-01', DATE '2026-10-01', interval '3 months') d
            UNION ALL SELECT 'DOMAINE', DATE '2026-06-01', 0.82) o;

COMMIT;

REFRESH MATERIALIZED VIEW mv_recherche;
ANALYZE;

SELECT 'domaines' AS quoi, count(*) FROM domaine
UNION ALL SELECT 'exploitations', count(*) FROM exploitation
UNION ALL SELECT 'cuvées', count(*) FROM cuvee
UNION ALL SELECT 'parcelles en composition', count(*) FROM composition_cuvee
UNION ALL SELECT 'millésimes', count(*) FROM millesime
UNION ALL SELECT 'observations de prix', count(*) FROM observation_prix
UNION ALL SELECT 'lignes de recherche', count(*) FROM mv_recherche;
