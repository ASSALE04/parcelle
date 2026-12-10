-- =====================================================================
-- V11 — Accords de terroir : un plat régional et un vin de la même région
-- (bœuf bourguignon et rouge de Bourgogne, choucroute et blanc d'Alsace…).
-- Seuls les plats dont l'origine est nette reçoivent une région.
-- =====================================================================

ALTER TABLE plat ADD COLUMN region_slug text;
COMMENT ON COLUMN plat.region_slug IS 'Région viticole d''origine du plat (slug de zone_nav), pour l''accord de terroir.';

UPDATE plat p SET region_slug = r.region
FROM (VALUES
    ('Bœuf bourguignon', 'bourgogne'), ('Œufs en meurette', 'bourgogne'), ('Escargots de Bourgogne', 'bourgogne'),
    ('Jambon persillé', 'bourgogne'), ('Coq au vin', 'bourgogne'), ('Époisses', 'bourgogne'),
    ('Choucroute garnie', 'alsace'), ('Munster', 'alsace'),
    ('Fondue savoyarde', 'savoie-bugey'), ('Tartiflette', 'savoie-bugey'),
    ('Comté affiné', 'jura'),
    ('Bouillabaisse', 'provence'), ('Ratatouille', 'provence'),
    ('Cassoulet', 'sud-ouest'), ('Magret de canard', 'sud-ouest'),
    ('Gigot d''agneau rôti', 'bordeaux'), ('Entrecôte grillée', 'bordeaux'),
    ('Chèvre frais', 'loire')
) AS r (nom, region)
WHERE p.nom = r.nom;

