-- =====================================================================
-- Test du schéma : un jeu de données minimal + les règles qui doivent refuser.
-- Tout se passe dans une transaction annulée à la fin : la base reste vide.
-- Lancer : psql -v ON_ERROR_STOP=1 -f test_contraintes.sql
-- =====================================================================
\set QUIET on
\o /dev/null
BEGIN;
SET CONSTRAINTS ALL IMMEDIATE;   -- les triggers différés se déclenchent tout de suite

CREATE TEMP TABLE resultat (test text, ok boolean, detail text);

-- Exécute une requête qui DOIT échouer avec le code d'erreur attendu
CREATE FUNCTION pg_temp.doit_echouer(nom text, requete text, code_attendu text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    EXECUTE requete;
    INSERT INTO resultat VALUES (nom, false, 'aucune erreur levée');
EXCEPTION WHEN OTHERS THEN
    INSERT INTO resultat VALUES (nom, SQLSTATE = code_attendu, SQLSTATE || ' : ' || SQLERRM);
END $$;

CREATE FUNCTION pg_temp.verifier(nom text, condition boolean, detail text) RETURNS void
LANGUAGE sql AS $$ INSERT INTO resultat VALUES (nom, condition, detail) $$;

-- ---------------------------------------------------------------------
-- Jeu de données : Bourgogne > Côte de Nuits > Vougeot > Clos de Vougeot
-- ---------------------------------------------------------------------
INSERT INTO appellation (nom, type, aire) VALUES
    ('Clos de Vougeot', 'GRAND_CRU', ST_Multi(ST_MakeEnvelope(4.95, 47.17, 4.97, 47.18, 4326))),
    ('Bourgogne',       'REGIONALE', ST_Multi(ST_MakeEnvelope(4.0, 46.0, 5.5, 48.0, 4326)));

INSERT INTO terroir (nom, type, commune, geom) VALUES
    ('Clos de Vougeot', 'CLIMAT', 'Vougeot', ST_Multi(ST_MakeEnvelope(4.95, 47.17, 4.97, 47.18, 4326)));

INSERT INTO parcelle (ref_cadastre, terroir_id, surface_ha, geom)
SELECT 'VOU-' || n, (SELECT id FROM terroir), 0.5,
       ST_Multi(ST_MakeEnvelope(4.95 + n * 0.005, 47.17, 4.955 + n * 0.005, 47.175, 4326))
FROM generate_series(0, 2) n;

INSERT INTO parcelle_appellation
SELECT p.id, a.id FROM parcelle p CROSS JOIN appellation a;   -- appellations superposées

INSERT INTO zone_nav (parent_id, niveau, libelle, slug) VALUES (NULL, 'REGION', 'Bourgogne', 'bourgogne');
INSERT INTO zone_nav (parent_id, niveau, libelle, slug)
    VALUES ((SELECT id FROM zone_nav WHERE slug = 'bourgogne'), 'SOUS_REGION', 'Côte de Nuits', 'cote-de-nuits');
INSERT INTO zone_nav (parent_id, niveau, libelle, slug, appellation_id)
    VALUES ((SELECT id FROM zone_nav WHERE slug = 'cote-de-nuits'), 'APPELLATION', 'Clos de Vougeot', 'clos-de-vougeot',
            (SELECT id FROM appellation WHERE nom = 'Clos de Vougeot'));

INSERT INTO domaine (nom, slug, code_postal, commune) VALUES
    ('Domaine Berthet-Rocault', 'berthet-rocault', '21640', 'Vougeot'),
    ('Domaine des Hautes Combes', 'hautes-combes', '21640', 'Vougeot');

-- deux domaines se partagent le terroir (le piège N:N)
INSERT INTO exploitation (domaine_id, parcelle_id, surface_ha, depuis)
SELECT d.id, p.id, 0.25, DATE '2015-01-01'
FROM domaine d CROSS JOIN parcelle p WHERE p.ref_cadastre IN ('VOU-0', 'VOU-1');

INSERT INTO cuvee (domaine_id, appellation_id, nom, couleur)
VALUES ((SELECT id FROM domaine WHERE slug = 'berthet-rocault'),
        (SELECT id FROM appellation WHERE nom = 'Clos de Vougeot'), 'Clos de Vougeot Grand Cru', 'ROUGE');

INSERT INTO composition_cuvee VALUES
    ((SELECT id FROM cuvee), (SELECT id FROM parcelle WHERE ref_cadastre = 'VOU-0'), 60),
    ((SELECT id FROM cuvee), (SELECT id FROM parcelle WHERE ref_cadastre = 'VOU-1'), 40);

INSERT INTO millesime (cuvee_id, annee) SELECT (SELECT id FROM cuvee), a FROM unnest(ARRAY[2019, 2020]) a;

INSERT INTO observation_prix (millesime_id, prix, source, observe_le)
SELECT m.id, p.prix, 'CAVISTE', p.jour
FROM millesime m
CROSS JOIN (VALUES (180.00, DATE '2025-01-01'), (195.00, DATE '2026-01-01')) AS p(prix, jour);

INSERT INTO profil_sensoriel (appellation_id, sucre, acidite, tanins, corps)
VALUES ((SELECT id FROM appellation WHERE nom = 'Clos de Vougeot'), 1, 3, 4, 4);

REFRESH MATERIALIZED VIEW mv_recherche;

-- ---------------------------------------------------------------------
-- Vérifications positives
-- ---------------------------------------------------------------------
SELECT pg_temp.verifier('Prix courant = dernière observation',
    (SELECT bool_and(prix = 195.00) FROM v_prix_courant), 'attendu 195.00');

SELECT pg_temp.verifier('Recherche : le périmètre « Bourgogne » trouve la cuvée (remontée de l''arbre)',
    (SELECT count(*) = 2 FROM mv_recherche
     WHERE zones && ARRAY[(SELECT id FROM zone_nav WHERE slug = 'bourgogne')]),
    'attendu 2 millésimes');

SELECT pg_temp.verifier('Recherche sans accents : « clos de vougeot berthet »',
    (SELECT count(*) > 0 FROM mv_recherche WHERE texte % normaliser('clos de vougeot berthet')),
    'similarité trigramme');

SELECT pg_temp.verifier('Héritage du profil gustatif depuis l''appellation',
    (SELECT origine = 'APPELLATION' AND tanins = 4 FROM v_profil_effectif),
    'origine APPELLATION, tanins 4');

SELECT pg_temp.verifier('Une parcelle relève de plusieurs appellations',
    (SELECT count(*) = 2 FROM parcelle_appellation pa JOIN parcelle p ON p.id = pa.parcelle_id
     WHERE p.ref_cadastre = 'VOU-0'),
    'attendu 2');

-- ---------------------------------------------------------------------
-- Règles qui DOIVENT refuser
-- ---------------------------------------------------------------------
SELECT pg_temp.doit_echouer('Exploitation : périodes qui se chevauchent',
    $q$ INSERT INTO exploitation (domaine_id, parcelle_id, surface_ha, depuis)
        SELECT domaine_id, parcelle_id, 0.1, DATE '2020-01-01' FROM exploitation LIMIT 1 $q$,
    '23P01');

SELECT pg_temp.doit_echouer('Composition : parcelle non exploitée par le domaine',
    $q$ INSERT INTO composition_cuvee VALUES
        ((SELECT id FROM cuvee), (SELECT id FROM parcelle WHERE ref_cadastre = 'VOU-2'), 10) $q$,
    '23514');

SELECT pg_temp.doit_echouer('Composition : total supérieur à 100 %',
    $q$ UPDATE composition_cuvee SET part_pct = 70
        WHERE parcelle_id = (SELECT id FROM parcelle WHERE ref_cadastre = 'VOU-1') $q$,
    '23514');

SELECT pg_temp.doit_echouer('Classement : terroir ET domaine à la fois',
    $q$ INSERT INTO classement (systeme, niveau, terroir_id, domaine_id)
        VALUES ('Bourgogne', 'Grand cru', (SELECT id FROM terroir), (SELECT min(id) FROM domaine)) $q$,
    '23514');

SELECT pg_temp.doit_echouer('Producteur sans domaine',
    $q$ INSERT INTO utilisateur (email, mot_de_passe_hash, role) VALUES ('p@exemple.fr', 'x', 'PRODUCTEUR') $q$,
    '23514');

SELECT pg_temp.doit_echouer('Email en double (majuscules ignorées)',
    $q$ INSERT INTO utilisateur (email, mot_de_passe_hash) VALUES ('a@exemple.fr', 'x'), ('A@Exemple.fr', 'x') $q$,
    '23505');

SELECT pg_temp.doit_echouer('Média sous licence CC BY sans auteur',
    $q$ INSERT INTO media (cuvee_id, type, cle_stockage, titre, licence)
        VALUES ((SELECT id FROM cuvee), 'IMAGE', 'img/1.jpg', 'Vignes', 'CC-BY-4.0') $q$,
    '23514');

SELECT pg_temp.doit_echouer('Zone racine qui n''est pas une région',
    $q$ INSERT INTO zone_nav (niveau, libelle, slug) VALUES ('APPELLATION', 'Orpheline', 'orpheline') $q$,
    '23514');

SELECT pg_temp.doit_echouer('Millésime hors bornes',
    $q$ INSERT INTO millesime (cuvee_id, annee) VALUES ((SELECT id FROM cuvee), 1850) $q$,
    '23514');

SELECT pg_temp.doit_echouer('Prix négatif',
    $q$ INSERT INTO observation_prix (millesime_id, prix, source) VALUES ((SELECT min(id) FROM millesime), -5, 'DOMAINE') $q$,
    '23514');

-- ---------------------------------------------------------------------
-- Bilan
-- ---------------------------------------------------------------------
\o
\set QUIET off
SELECT CASE WHEN ok THEN 'OK   ' ELSE 'ECHEC' END AS statut, test, detail FROM resultat;
SELECT count(*) FILTER (WHERE ok) || ' / ' || count(*) || ' tests réussis' AS bilan FROM resultat;

ROLLBACK;
