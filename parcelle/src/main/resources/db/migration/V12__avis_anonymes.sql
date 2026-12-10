-- =====================================================================
-- V12 — Avis des visiteurs sur un accord, sans compte.
-- Un jeton aléatoire, gardé dans un cookie, identifie le navigateur : un avis par couple plat-cuvée,
-- que le visiteur peut changer ou retirer. Le jeton ne dit rien de la personne.
-- =====================================================================

ALTER TABLE avis_accord ADD COLUMN votant uuid;
ALTER TABLE avis_accord ADD CONSTRAINT avis_a_un_auteur CHECK (utilisateur_id IS NOT NULL OR votant IS NOT NULL);

CREATE UNIQUE INDEX avis_unique_par_votant
    ON avis_accord (plat_id, cuvee_id, votant)
    WHERE votant IS NOT NULL;

CREATE INDEX avis_par_plat ON avis_accord (plat_id, cuvee_id);

-- Règles : traçabilité des modifications faites depuis l'administration
ALTER TABLE regle_accord ADD COLUMN modifiee_le timestamptz;
ALTER TABLE regle_accord ADD COLUMN version integer NOT NULL DEFAULT 0;
