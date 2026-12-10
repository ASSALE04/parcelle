-- =====================================================================
-- V7 — Traçabilité des droits sur les médias
-- Tout média non produit par l'équipe doit indiquer son auteur, sa licence
-- et sa source (ex. Wikimedia Commons, CC BY-SA 4.0).
-- =====================================================================

ALTER TABLE media
    ADD COLUMN auteur      text,
    ADD COLUMN licence     text NOT NULL DEFAULT 'PROPRE'
               CHECK (licence IN ('PROPRE', 'CC0', 'CC-BY-4.0', 'CC-BY-SA-4.0', 'ETALAB-2.0')),
    ADD COLUMN source_url  text,
    ADD CONSTRAINT media_attribution_si_tiers
        CHECK (licence IN ('PROPRE', 'CC0') OR (auteur IS NOT NULL AND source_url IS NOT NULL));

COMMENT ON COLUMN media.licence IS
    'PROPRE = produit par l''équipe. Les licences CC-BY imposent d''afficher l''auteur et la source.';
