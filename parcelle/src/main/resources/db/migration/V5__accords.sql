-- =====================================================================
-- V5 — Accords mets-vins (couche D) : profils, plats, règles, avis
-- =====================================================================

-- ---------------------------------------------------------------------
-- Profil sensoriel : profil type d'une appellation OU ajustement d'une cuvée
-- ---------------------------------------------------------------------
CREATE TABLE profil_sensoriel (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    appellation_id  bigint UNIQUE REFERENCES appellation (id) ON DELETE CASCADE,
    cuvee_id        bigint UNIQUE REFERENCES cuvee (id) ON DELETE CASCADE,
    sucre           smallint NOT NULL CHECK (sucre BETWEEN 1 AND 5),
    acidite         smallint NOT NULL CHECK (acidite BETWEEN 1 AND 5),
    tanins          smallint NOT NULL CHECK (tanins BETWEEN 1 AND 5),
    corps           smallint NOT NULL CHECK (corps BETWEEN 1 AND 5),
    aromes          text[] NOT NULL DEFAULT '{}',
    CONSTRAINT profil_un_seul_proprietaire CHECK (num_nonnulls(appellation_id, cuvee_id) = 1)
);

COMMENT ON TABLE profil_sensoriel IS
    'Héritage : une cuvée sans profil propre prend le profil type de son appellation (voir v_profil_effectif).';

-- Profil effectif de chaque cuvée : son ajustement s'il existe, sinon celui de son appellation
CREATE VIEW v_profil_effectif AS
SELECT c.id                                   AS cuvee_id,
       c.couleur,
       COALESCE(pc.sucre,   pa.sucre)         AS sucre,
       COALESCE(pc.acidite, pa.acidite)       AS acidite,
       COALESCE(pc.tanins,  pa.tanins)        AS tanins,
       COALESCE(pc.corps,   pa.corps)         AS corps,
       COALESCE(pc.aromes,  pa.aromes, '{}')  AS aromes,
       CASE
           WHEN pc.id IS NOT NULL THEN 'CUVEE'
           WHEN pa.id IS NOT NULL THEN 'APPELLATION'
           ELSE 'AUCUN'
       END                                    AS origine
FROM cuvee c
LEFT JOIN profil_sensoriel pc ON pc.cuvee_id = c.id
LEFT JOIN profil_sensoriel pa ON pa.appellation_id = c.appellation_id;

-- ---------------------------------------------------------------------
-- Plats répertoriés et leur profil
-- ---------------------------------------------------------------------
CREATE TABLE plat (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nom        text NOT NULL UNIQUE,
    categorie  text NOT NULL CHECK (categorie IN ('ENTREE', 'PLAT', 'FROMAGE', 'DESSERT')),
    image_cle  text
);

CREATE TABLE profil_plat (
    plat_id    bigint PRIMARY KEY REFERENCES plat (id) ON DELETE CASCADE,
    proteine   text NOT NULL CHECK (proteine IN ('VIANDE_ROUGE', 'VIANDE_BLANCHE', 'GIBIER', 'POISSON',
                                                 'CRUSTACE', 'FROMAGE', 'VEGETAL', 'AUCUNE')),
    cuisson    text NOT NULL CHECK (cuisson IN ('CRU', 'VAPEUR', 'POCHE', 'GRILLE', 'ROTI', 'MIJOTE', 'FRIT', 'AUCUNE')),
    gras       smallint NOT NULL CHECK (gras BETWEEN 1 AND 5),
    sucre      smallint NOT NULL CHECK (sucre BETWEEN 1 AND 5),
    intensite  smallint NOT NULL CHECK (intensite BETWEEN 1 AND 5)
);

-- ---------------------------------------------------------------------
-- Règles d'accord paramétrées : « SI <critère vin> ET <critère plat> ALORS +poids »
-- Les règles qui comparent un attribut du vin à un attribut du plat
-- (ex. corps ≈ intensité) sont des classes Java (patron Strategy).
-- ---------------------------------------------------------------------
CREATE TABLE regle_accord (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code            text NOT NULL UNIQUE,
    vin_attribut    text NOT NULL CHECK (vin_attribut IN ('COULEUR', 'SUCRE', 'ACIDITE', 'TANINS', 'CORPS', 'AROME')),
    vin_operateur   text NOT NULL CHECK (vin_operateur IN ('=', '>=', '<=', 'CONTIENT')),
    vin_valeur      text NOT NULL,
    plat_attribut   text NOT NULL CHECK (plat_attribut IN ('CATEGORIE', 'PROTEINE', 'CUISSON', 'GRAS', 'SUCRE', 'INTENSITE')),
    plat_operateur  text NOT NULL CHECK (plat_operateur IN ('=', '>=', '<=')),
    plat_valeur     text NOT NULL,
    poids           numeric(5, 2) NOT NULL CHECK (poids <> 0),
    explication     text NOT NULL,
    active          boolean NOT NULL DEFAULT true
);

COMMENT ON COLUMN regle_accord.poids IS 'Positif = accord recommandé ; négatif = accord à éviter.';
COMMENT ON COLUMN regle_accord.explication IS 'Phrase affichée au visiteur pour justifier la recommandation.';

-- ---------------------------------------------------------------------
-- Avis des visiteurs sur un accord (bonus : ajuste les poids des règles)
-- ---------------------------------------------------------------------
CREATE TABLE avis_accord (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    plat_id         bigint NOT NULL REFERENCES plat (id) ON DELETE CASCADE,
    cuvee_id        bigint NOT NULL REFERENCES cuvee (id) ON DELETE CASCADE,
    utilisateur_id  bigint REFERENCES utilisateur (id) ON DELETE SET NULL,
    note            smallint NOT NULL CHECK (note IN (-1, 1)),
    cree_le         timestamptz NOT NULL DEFAULT now()
);

-- un membre ne donne qu'un avis par couple plat / cuvée
CREATE UNIQUE INDEX avis_unique_par_membre
    ON avis_accord (plat_id, cuvee_id, utilisateur_id)
    WHERE utilisateur_id IS NOT NULL;
