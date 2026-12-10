-- =====================================================================
-- V4 — Sécurité (couche F) : comptes, rôles, favoris
-- =====================================================================

CREATE TABLE utilisateur (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email              text NOT NULL CHECK (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    mot_de_passe_hash  text NOT NULL,
    role               text NOT NULL DEFAULT 'MEMBRE' CHECK (role IN ('MEMBRE', 'PRODUCTEUR', 'ADMIN')),
    domaine_id         bigint REFERENCES domaine (id) ON DELETE SET NULL,
    actif              boolean NOT NULL DEFAULT true,
    cree_le            timestamptz NOT NULL DEFAULT now(),
    -- un producteur est forcément rattaché à son domaine
    CONSTRAINT producteur_a_un_domaine CHECK (role <> 'PRODUCTEUR' OR domaine_id IS NOT NULL)
);

-- unicité de l'email sans tenir compte des majuscules
CREATE UNIQUE INDEX utilisateur_email_unique ON utilisateur (lower(email));

COMMENT ON COLUMN utilisateur.mot_de_passe_hash IS 'Empreinte BCrypt (Spring Security). Jamais le mot de passe en clair.';

CREATE TABLE favori (
    utilisateur_id  bigint NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    cuvee_id        bigint NOT NULL REFERENCES cuvee (id) ON DELETE CASCADE,
    ajoute_le       timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (utilisateur_id, cuvee_id)
);
