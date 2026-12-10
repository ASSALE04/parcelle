# Schéma de la base — Parcelle

PostgreSQL + PostGIS, géré par **Flyway** : chaque fichier `V<n>__<nom>.sql` est appliqué une seule fois, dans l'ordre, au démarrage de l'application. On ne modifie jamais une migration déjà appliquée ; on en ajoute une nouvelle.

| Migration | Contenu | Paquet UML |
|---|---|---|
| `V1__extensions.sql` | PostGIS, unaccent, pg_trgm, btree_gist ; fonction `normaliser()` | — |
| `V2__referentiel_geo.sql` | `appellation`, `terroir`, `parcelle`, `parcelle_appellation`, `zone_nav` | A, B |
| `V3__metier.sql` | `domaine`, `exploitation`, `cuvee`, `composition_cuvee`, `millesime`, `observation_prix`, `classement`, `media` | C |
| `V4__securite.sql` | `utilisateur`, `favori` | F |
| `V5__accords.sql` | `profil_sensoriel`, vue `v_profil_effectif`, `plat`, `profil_plat`, `regle_accord`, `avis_accord` | D |
| `V6__index_et_recherche.sql` | Index spatiaux, index de clés étrangères, index trigrammes, vue `v_prix_courant`, vue matérialisée `mv_recherche` | E |
| `V7__media_licence.sql` | Auteur, licence et source des médias ; attribution obligatoire pour les médias tiers | C |
| `V8__rattachement_appellations.sql` | Table `zone_appellation` : une appellation rattachée à une zone sans y être dessinée (régionales, premiers crus) ; `mv_recherche` en tient compte | A |

## Du diagramme de classes au SQL : les choix

| Choix | Pourquoi |
|---|---|
| Énumérations en `text` + `CHECK` (pas de type `ENUM` PostgreSQL) | Plus simple avec JDBC (pas de conversion de type), et ajouter une valeur ne demande qu'une migration. |
| Classes d'association UML → tables à clé primaire composée (`exploitation`, `composition_cuvee`) | C'est la traduction standard d'une association N:N porteuse d'attributs. |
| Classe scellée `Classement` → une table + `CHECK (num_nonnulls(terroir_id, domaine_id) = 1)` | Une seule table, mais exactement une cible : un terroir OU un domaine. |
| `exploitation` : contrainte d'exclusion sur les périodes | Interdit qu'un domaine exploite deux fois la même parcelle sur des périodes qui se chevauchent. |
| Trigger différé sur `composition_cuvee` | Vérifie deux règles métier : le domaine exploite bien la parcelle, et la composition ne dépasse pas 100 %. |
| `observation_prix` séparée de `millesime` | Un prix est une observation datée (format, source, date), pas un attribut du vin. |
| Colonne `version` sur `cuvee` et `domaine` | Verrouillage optimiste pour la gestion graphique à plusieurs. |
| Vue `v_profil_effectif` | Héritage du profil gustatif : celui de la cuvée, sinon celui de son appellation. |
| Vue matérialisée `mv_recherche` + colonne `zones bigint[]` | Le périmètre de requête (énoncé 5.1) devient **une seule condition indexée** : `zones && ?`. |
| Table `zone_appellation` | « Bourgogne » couvre toute la région : la dessiner masquerait tout. Elle est rattachée à la région, et une recherche sur la Bourgogne la trouve quand même. |

## Requêtes types (utilisées par les DAO JDBC)

```sql
-- Clic sur une parcelle : domaines exploitants, cuvées, millésimes, prix courant
SELECT d.nom AS domaine, c.nom AS cuvee, c.etiquette_cle, m.annee, pc.prix
FROM exploitation e
JOIN domaine d            ON d.id = e.domaine_id
JOIN composition_cuvee cc ON cc.parcelle_id = e.parcelle_id
JOIN cuvee c              ON c.id = cc.cuvee_id AND c.domaine_id = d.id
JOIN millesime m          ON m.cuvee_id = c.id
LEFT JOIN v_prix_courant pc ON pc.millesime_id = m.id
WHERE e.parcelle_id = ? AND e.jusqua IS NULL
ORDER BY d.nom, c.nom, m.annee DESC;

-- Parcelles visibles à l'écran (zone de la carte)
SELECT id, ST_AsGeoJSON(geom) FROM parcelle
WHERE geom && ST_MakeEnvelope(?, ?, ?, ?, 4326);

-- Recherche dans le périmètre : zones choisies + millésimes + fourchette de prix
SELECT cuvee_nom, domaine_nom, appellation_nom, annee, prix
FROM mv_recherche
WHERE zones && ?::bigint[]
  AND annee = ANY (?::int[])
  AND prix BETWEEN ? AND ?
ORDER BY prix;

-- Recherche par nom, sans accents et tolérante aux fautes
SELECT cuvee_nom, domaine_nom, annee, prix
FROM mv_recherche
WHERE texte % normaliser(?)
ORDER BY similarity(texte, normaliser(?)) DESC
LIMIT 20;
```

## À savoir

- **Le schéma est testé** : les 7 migrations s'appliquent sur `postgis/postgis:17-3.5` (voir `compose.yaml`), et `src/test/resources/db/test_contraintes.sql` vérifie 15 règles (5 cas valides, 10 cas qui doivent être refusés). Lancement :
  ```
  docker compose up -d --wait
  docker cp src/test/resources/db/test_contraintes.sql parcelle-db:/tmp/t.sql
  docker exec parcelle-db psql -U parcelle -d parcelle -v ON_ERROR_STOP=1 -f /tmp/t.sql
  ```
  Ces tests seront repris en JUnit + Testcontainers quand le projet Java existera.
- `mv_recherche` doit être rafraîchie après une modification : `REFRESH MATERIALIZED VIEW CONCURRENTLY mv_recherche;` (sans bloquer les lectures).
- Supprimer une `exploitation` encore utilisée par une `composition_cuvee` n'est pas bloqué par le trigger : le service Java le vérifie avant la suppression.

## D'où viennent les données

- **Flyway** (`db/migration`) ne crée que le schéma.
- **Les données réelles** (INAO, cadastre) et **commerciales fictives** sont chargées par la chaîne
  `donnees/importer.ps1` : téléchargement → GDAL (schéma `import`) → `donnees/transformer.sql` → `donnees/generer_commerce.sql`.
  Sources et licences : `donnees/SOURCES.md`.
- **Les tests** utilisent un petit jeu fictif aux contours approximatifs : `src/test/resources/db/demo`.
