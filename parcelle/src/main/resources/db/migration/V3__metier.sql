-- =====================================================================
-- V3 — Métier (couche C) : domaines, cuvées, millésimes, prix, classements, médias
-- =====================================================================

-- Met à jour la colonne modifie_le à chaque modification d'une ligne
CREATE OR REPLACE FUNCTION maj_horodatage()
    RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    NEW.modifie_le := now();
    RETURN NEW;
END
$$;

-- ---------------------------------------------------------------------
-- Domaine : producteur, château, maison
-- ---------------------------------------------------------------------
CREATE TABLE domaine (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nom          text NOT NULL,
    slug         text NOT NULL UNIQUE,
    adresse      text,
    code_postal  text CHECK (code_postal ~ '^[0-9]{5}$'),
    commune      text,
    position     geometry(Point, 4326),
    site_web     text,
    version      integer NOT NULL DEFAULT 0,
    cree_le      timestamptz NOT NULL DEFAULT now(),
    modifie_le   timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_domaine_horodatage
    BEFORE UPDATE ON domaine
    FOR EACH ROW EXECUTE FUNCTION maj_horodatage();

COMMENT ON COLUMN domaine.version IS
    'Verrouillage optimiste : UPDATE … SET version = version + 1 WHERE id = ? AND version = ?';

-- ---------------------------------------------------------------------
-- Exploitation : Domaine ↔ Parcelle, N:N et daté (les vignes changent de mains)
-- ---------------------------------------------------------------------
CREATE TABLE exploitation (
    domaine_id   bigint NOT NULL REFERENCES domaine (id) ON DELETE CASCADE,
    parcelle_id  bigint NOT NULL REFERENCES parcelle (id) ON DELETE CASCADE,
    surface_ha   numeric(8, 4) NOT NULL CHECK (surface_ha > 0),
    depuis       date NOT NULL,
    jusqua       date,
    PRIMARY KEY (domaine_id, parcelle_id, depuis),
    CONSTRAINT exploitation_periode_valide CHECK (jusqua IS NULL OR jusqua > depuis),
    -- un domaine ne peut pas exploiter deux fois la même parcelle sur des périodes qui se chevauchent
    CONSTRAINT exploitation_sans_chevauchement EXCLUDE USING gist (
        domaine_id WITH =,
        parcelle_id WITH =,
        daterange(depuis, jusqua, '[)') WITH &&
    )
);

COMMENT ON TABLE exploitation IS
    'Qui exploite quelle parcelle, et quand. jusqua NULL = exploitation en cours.';

-- ---------------------------------------------------------------------
-- Cuvée : le vin vendu, avec son étiquette
-- ---------------------------------------------------------------------
CREATE TABLE cuvee (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    domaine_id      bigint NOT NULL REFERENCES domaine (id) ON DELETE RESTRICT,
    appellation_id  bigint NOT NULL REFERENCES appellation (id) ON DELETE RESTRICT,
    nom             text NOT NULL,
    couleur         text NOT NULL
                    CHECK (couleur IN ('ROUGE', 'BLANC', 'ROSE', 'EFFERVESCENT', 'MOELLEUX', 'LIQUOREUX')),
    etiquette_cle   text,
    description     text,
    version         integer NOT NULL DEFAULT 0,
    cree_le         timestamptz NOT NULL DEFAULT now(),
    modifie_le      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (domaine_id, nom)
);

CREATE TRIGGER trg_cuvee_horodatage
    BEFORE UPDATE ON cuvee
    FOR EACH ROW EXECUTE FUNCTION maj_horodatage();

COMMENT ON COLUMN cuvee.appellation_id IS 'Appellation revendiquée sur l''étiquette.';
COMMENT ON COLUMN cuvee.etiquette_cle IS 'Clé de l''image de l''étiquette dans le stockage MinIO.';

-- ---------------------------------------------------------------------
-- CompositionCuvee : Cuvée ↔ Parcelle, N:N (un vin peut assembler plusieurs parcelles)
-- ---------------------------------------------------------------------
CREATE TABLE composition_cuvee (
    cuvee_id     bigint NOT NULL REFERENCES cuvee (id) ON DELETE CASCADE,
    parcelle_id  bigint NOT NULL REFERENCES parcelle (id) ON DELETE RESTRICT,
    part_pct     numeric(5, 2) NOT NULL CHECK (part_pct > 0 AND part_pct <= 100),
    PRIMARY KEY (cuvee_id, parcelle_id)
);

-- Deux règles métier qu'un simple CHECK ne peut pas exprimer :
--  1. le domaine de la cuvée doit exploiter (ou avoir exploité) la parcelle ;
--  2. la somme des parts d'une cuvée ne dépasse pas 100 %.
-- Trigger différé : vérifié à la fin de la transaction, ce qui permet
-- d'insérer toutes les lignes d'une composition avant le contrôle.
CREATE OR REPLACE FUNCTION verifier_composition()
    RETURNS trigger
    LANGUAGE plpgsql
AS $$
DECLARE
    v_domaine  bigint;
    v_total    numeric;
BEGIN
    SELECT domaine_id INTO v_domaine FROM cuvee WHERE id = NEW.cuvee_id;

    IF NOT EXISTS (SELECT 1
                   FROM exploitation e
                   WHERE e.domaine_id = v_domaine
                     AND e.parcelle_id = NEW.parcelle_id) THEN
        RAISE EXCEPTION 'Le domaine % n''exploite pas la parcelle %', v_domaine, NEW.parcelle_id
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT sum(part_pct) INTO v_total FROM composition_cuvee WHERE cuvee_id = NEW.cuvee_id;

    IF v_total > 100 THEN
        RAISE EXCEPTION 'La composition de la cuvée % dépasse 100 %% (total : %)', NEW.cuvee_id, v_total
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER trg_verifier_composition
    AFTER INSERT OR UPDATE ON composition_cuvee
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION verifier_composition();

-- ---------------------------------------------------------------------
-- Millésime et observations de prix
-- (remplace le « cru, millésime1, prix1, millésime2, prix2… » de l'énoncé)
-- ---------------------------------------------------------------------
CREATE TABLE millesime (
    id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cuvee_id  bigint NOT NULL REFERENCES cuvee (id) ON DELETE CASCADE,
    annee     smallint NOT NULL CHECK (annee BETWEEN 1900 AND 2100),
    UNIQUE (cuvee_id, annee)
);

CREATE TABLE observation_prix (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    millesime_id  bigint NOT NULL REFERENCES millesime (id) ON DELETE CASCADE,
    prix          numeric(10, 2) NOT NULL CHECK (prix > 0),
    format        text NOT NULL DEFAULT 'BOUTEILLE' CHECK (format IN ('DEMI', 'BOUTEILLE', 'MAGNUM')),
    source        text NOT NULL CHECK (source IN ('DOMAINE', 'CAVISTE', 'ENCHERES')),
    observe_le    date NOT NULL DEFAULT current_date,
    UNIQUE (millesime_id, format, source, observe_le)
);

COMMENT ON TABLE observation_prix IS
    'Un prix n''est pas un attribut du vin : c''est une observation datée (format, source, date).';

-- ---------------------------------------------------------------------
-- Classement : porte sur un terroir (Bourgogne, Alsace, Champagne)
-- OU sur un domaine (Bordeaux, classement de 1855)
-- ---------------------------------------------------------------------
CREATE TABLE classement (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    systeme           text NOT NULL,
    niveau            text NOT NULL,
    annee_classement  smallint,
    terroir_id        bigint REFERENCES terroir (id) ON DELETE CASCADE,
    domaine_id        bigint REFERENCES domaine (id) ON DELETE CASCADE,
    CONSTRAINT classement_une_seule_cible CHECK (num_nonnulls(terroir_id, domaine_id) = 1)
);

COMMENT ON TABLE classement IS
    'Classe scellée de l''UML : ClassementTerroir (terroir_id) ou ClassementDomaine (domaine_id).';

-- ---------------------------------------------------------------------
-- Média : vidéo, son ou image associé à une cuvée (fichiers dans MinIO)
-- ---------------------------------------------------------------------
CREATE TABLE media (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cuvee_id       bigint NOT NULL REFERENCES cuvee (id) ON DELETE CASCADE,
    type           text NOT NULL CHECK (type IN ('VIDEO', 'SON', 'IMAGE')),
    cle_stockage   text NOT NULL UNIQUE,
    titre          text NOT NULL,
    duree_sec      integer CHECK (duree_sec > 0),
    statut         text NOT NULL DEFAULT 'EN_ATTENTE'
                   CHECK (statut IN ('EN_ATTENTE', 'EN_COURS', 'PRET', 'ERREUR')),
    ordre          smallint NOT NULL DEFAULT 0,
    cree_le        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT media_duree_si_audiovisuel CHECK (type = 'IMAGE' OR statut <> 'PRET' OR duree_sec IS NOT NULL)
);

COMMENT ON COLUMN media.statut IS
    'Avancement de la conversion FFmpeg (HLS, miniatures). Seuls les médias PRET sont affichés.';
