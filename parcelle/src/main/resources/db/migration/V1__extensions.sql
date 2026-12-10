-- =====================================================================
-- V1 — Extensions et fonctions utilitaires
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS postgis;     -- types et fonctions géographiques
CREATE EXTENSION IF NOT EXISTS unaccent;    -- recherche insensible aux accents
CREATE EXTENSION IF NOT EXISTS pg_trgm;     -- recherche tolérante aux fautes (trigrammes)
CREATE EXTENSION IF NOT EXISTS btree_gist;  -- contraintes d'exclusion sur des périodes

-- unaccent() n'est pas déclarée IMMUTABLE par PostgreSQL : on ne peut donc pas
-- l'utiliser dans un index. Cette enveloppe l'autorise (dictionnaire fixé).
CREATE OR REPLACE FUNCTION normaliser(texte text)
    RETURNS text
    LANGUAGE sql
    IMMUTABLE PARALLEL SAFE STRICT
AS $$
    SELECT lower(public.unaccent('public.unaccent'::regdictionary, texte))
$$;

COMMENT ON FUNCTION normaliser(text) IS
    'Minuscules sans accents : « Côte-Rôtie » → « cote-rotie ». Utilisée par les index de recherche.';
