-- =====================================================================
-- V2 — Référentiel du terrain (couche B) et navigation de la carte (couche A)
-- Toutes les géométries sont en WGS84 (EPSG:4326), le système du web.
-- Les données sources en Lambert 93 (EPSG:2154) sont converties à l'import.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Appellation : aire réglementaire (AOC/AOP, IGP)
-- ---------------------------------------------------------------------
CREATE TABLE appellation (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nom         text NOT NULL UNIQUE,
    code_inao   text UNIQUE,
    type        text NOT NULL
                CHECK (type IN ('REGIONALE', 'SOUS_REGIONALE', 'COMMUNALE', 'PREMIER_CRU', 'GRAND_CRU')),
    aire        geometry(MultiPolygon, 4326)
                CHECK (aire IS NULL OR ST_IsValid(aire))
);

COMMENT ON TABLE appellation IS
    'Aire d''appellation. Les appellations se superposent : une parcelle peut relever de plusieurs.';

-- ---------------------------------------------------------------------
-- Terroir : climat (Bourgogne), lieu-dit (Alsace) ou commune (Champagne)
-- ---------------------------------------------------------------------
CREATE TABLE terroir (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nom         text NOT NULL,
    type        text NOT NULL CHECK (type IN ('CLIMAT', 'LIEU_DIT', 'COMMUNE')),
    commune     text NOT NULL,
    geom        geometry(MultiPolygon, 4326) CHECK (geom IS NULL OR ST_IsValid(geom)),
    UNIQUE (nom, commune)
);

COMMENT ON TABLE terroir IS
    'Zone de sol nommée. En Bourgogne, un « cru » est un terroir partagé entre de nombreux domaines.';

-- ---------------------------------------------------------------------
-- Parcelle : morceau de terrain cadastral planté en vigne
-- ---------------------------------------------------------------------
CREATE TABLE parcelle (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ref_cadastre  text UNIQUE,
    terroir_id    bigint REFERENCES terroir (id) ON DELETE SET NULL,
    surface_ha    numeric(8, 4) CHECK (surface_ha > 0),
    geom          geometry(MultiPolygon, 4326) NOT NULL CHECK (ST_IsValid(geom))
);

COMMENT ON COLUMN parcelle.terroir_id IS
    'Facultatif : beaucoup de parcelles (notamment à Bordeaux) ne relèvent d''aucun terroir nommé.';

-- Parcelle ↔ Appellation : N:N (les appellations se superposent)
CREATE TABLE parcelle_appellation (
    parcelle_id     bigint NOT NULL REFERENCES parcelle (id) ON DELETE CASCADE,
    appellation_id  bigint NOT NULL REFERENCES appellation (id) ON DELETE CASCADE,
    PRIMARY KEY (parcelle_id, appellation_id)
);

-- ---------------------------------------------------------------------
-- ZoneNav : arbre d'affichage de la carte, à profondeur variable
-- (région > sous-région > appellations OU villages > terroirs)
-- ---------------------------------------------------------------------
CREATE TABLE zone_nav (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id       bigint REFERENCES zone_nav (id) ON DELETE CASCADE,
    niveau          text NOT NULL
                    CHECK (niveau IN ('REGION', 'SOUS_REGION', 'APPELLATION', 'VILLAGE', 'TERROIR')),
    libelle         text NOT NULL,
    slug            text NOT NULL UNIQUE,
    ordre           smallint NOT NULL DEFAULT 0,
    appellation_id  bigint REFERENCES appellation (id) ON DELETE SET NULL,
    terroir_id      bigint REFERENCES terroir (id) ON DELETE SET NULL,
    geom_simple     geometry(MultiPolygon, 4326),

    -- seules les régions sont à la racine de l'arbre
    CONSTRAINT zone_racine_est_region CHECK ((parent_id IS NULL) = (niveau = 'REGION')),
    -- une zone représente au plus un objet du terrain
    CONSTRAINT zone_represente_un_objet CHECK (num_nonnulls(appellation_id, terroir_id) <= 1)
);

COMMENT ON TABLE zone_nav IS
    'Ce que la carte affiche, niveau par niveau. Séparé du modèle métier : la navigation est un arbre, les données forment un graphe.';
COMMENT ON COLUMN zone_nav.geom_simple IS
    'Contour simplifié (ST_SimplifyPreserveTopology) pour un affichage rapide.';
