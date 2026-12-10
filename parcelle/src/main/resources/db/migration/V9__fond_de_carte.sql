-- =====================================================================
-- V9 — Fond de carte : contours administratifs (régions de France métropolitaine)
-- Rempli par la chaîne d'import (donnees/transformer.sql) depuis les contours Etalab.
-- Purement décoratif : situe les vignobles dans la France.
-- =====================================================================
CREATE TABLE fond_carte (
    id    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nom   text NOT NULL,
    geom  geometry(MultiPolygon, 4326) NOT NULL
);
COMMENT ON TABLE fond_carte IS 'Contours administratifs simplifiés affichés sous les vignobles (source : Etalab).';
