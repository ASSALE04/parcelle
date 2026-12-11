# Parcelle : le site des vins, du terroir à la bouteille

> Projet Java n°5, « Site internet des vins ». Réalisé en binôme.
> Le terrain est réel, le commerce est fictif.

---

## 1. En une phrase

**Parcelle** est un atlas interactif du vignoble français. On part de la carte de France, on descend région par région jusqu'à **la parcelle cadastrale**, et on découvre qui l'exploite, quels vins en sont issus et à quel prix.

## 2. Le sujet et nos réponses

Le sujet impose trois étapes. Chaque étape correspond à une partie concrète de l'application.

| Étape | Ce que demande le sujet | Ce que fait Parcelle | État |
|---|---|---|---|
| **(i)** | Une base des crus, avec millésimes et prix. Une carte cliquable : région → sous-région → appellations et villages | Une carte MapLibre sur les **vraies aires INAO** (12 régions, 10 sous-régions, 473 appellations dessinées et 787 rattachées). Une fiche cuvée avec l'historique des prix par millésime | ✅ fait |
| **(ii)** | Gérer la base graphiquement. Descendre jusqu'aux parcelles (étiquette, adresse du producteur, millésimes et prix). Rechercher par appellation, millésime et fourchette de prix | **18 144 parcelles réelles** du cadastre (Côte de Nuits et Pauillac). Un clic sur une parcelle ouvre sa fiche : appellations, exploitants avec leur adresse, cuvées issues de la parcelle avec leur part dans l'assemblage et leurs prix | ✅ parcelles, recherche et administration (`/admin`) |
| **(iii)** | Accords mets et vins | 41 plats classiques décrits objectivement, 37 styles de vin (couleur × région, d'après les cépages des cahiers des charges INAO), 22 règles de sommellerie en base et 4 comparaisons en Java (puissance, sucre, acidité, terroir). Du plat vers les styles et les cuvées du catalogue (`/accords`), du vin vers les plats (rubrique « À table » de la fiche) | ✅ |

## 3. Ce qui rend le projet solide

### Le « cru » est un graphe, pas une colonne

Le piège du sujet : on croit qu'un vin a **un** terroir. C'est faux, et le modèle le montre.

- Un **terroir** (le Clos de Vougeot, par exemple) est partagé entre **des dizaines de domaines**.
- Un **domaine** (un château du Médoc, par exemple) exploite **des parcelles dispersées**.
- Une **cuvée** assemble **plusieurs parcelles**, chacune pour une part (en %).

D'où deux classes d'association, `Exploitation` (domaine ↔ parcelle) et `CompositionCuvee` (cuvée ↔ parcelle, avec une part). Ensemble, elles forment une relation N:N, modélisée en UML puis en SQL.

### De vraies données, citées et sous licence

| Donnée | Source | Licence |
|---|---|---|
| Aires d'appellation (France entière) | INAO, délimitation parcellaire des AOC viticoles | Licence Ouverte Etalab 2.0 |
| Parcelles et lieux-dits (8 communes) | Cadastre Etalab | Licence Ouverte Etalab 2.0 |
| Fond de carte (régions administratives) | Contours Etalab | Licence Ouverte Etalab 2.0 |
| Domaines, cuvées, prix | **Générés** (graine fixe, résultat reproductible) | Les nôtres |

Les domaines et les prix sont volontairement fictifs : on n'attribue pas de faux prix à de vrais producteurs. Le site l'affiche dans son en-tête.

### Une vraie chaîne de données

```
telecharger.ps1  →  GDAL (ogr2ogr)  →  transformer.sql  →  generaliser.sql  →  generer_commerce.sql
   ~259 Mo          schéma import       référentiel         contours allégés      domaines, prix
```

- **`transformer.sql`** déduit ce que l'INAO ne fournit pas :
  - le **type** de chaque appellation (régionale, communale, premier cru, grand cru) ;
  - son **rattachement** à une région et à une sous-région ;
  - les **terroirs** (à partir des lieux-dits) ;
  - la **part** de chaque parcelle dans chaque aire.
- **`generaliser.sql`** fait de la généralisation cartographique : il redessine les contours affichés sur une grille. La carte de France passe de **15 Mo à 276 Ko**. Les calculs, eux, utilisent toujours le tracé INAO exact.
- **`generer_commerce.sql`** invente les domaines et les prix, pas les vins : chaque cuvée prend une couleur que son appellation produit vraiment. La catégorie INAO repère les vins doux naturels et de liqueur (moelleux), les liquoreux (tries successives) et les effervescents ; des règles sur le nom couvrent le reste (Chablis blanc, Tavel rosé, Pauillac rouge). Les appellations phares (Chablis, Sancerre, Sauternes…) sont toujours présentes, et le script ne touche pas aux comptes.
- Le tout se relance avec une seule commande (`.\donnees\importer.ps1`), en environ 10 minutes.

### Une recherche en une condition indexée

La vue matérialisée `mv_recherche` stocke, pour chaque millésime, la liste de **toutes les zones** qui le contiennent (`zones bigint[]`, avec un index GIN). Ainsi, « tous les vins de la Côte de Nuits » ou « tous les vins de ces trois zones sélectionnées à la souris » s'écrit toujours de la même façon : `zones && ARRAY[...]`.

## 4. Architecture

```
Navigateur
 ├─ HTML rendu par le serveur (Thymeleaf)
 ├─ HTMX : le panneau se met à jour sans recharger la page, et l'historique du navigateur fonctionne
 └─ MapLibre GL (module ES) : la carte, alimentée en GeoJSON
        │
Spring Boot 4.2 (Java 21)
 ├─ web/        CarteController : une même URL sert la page entière ou le seul fragment (en-tête HX-Request)
 ├─ geo/        ZoneDao, FondCarteDao, CarteApiController (API GeoJSON)
 ├─ catalogue/  CuveeDao, FicheCuvee
 └─ parcelle/   ParcelleDao, FicheParcelle
        │ JDBC (JdbcClient, sans ORM : le SQL spatial est écrit à la main)
PostgreSQL 17 + PostGIS 3.5 (Docker)
 └─ schéma versionné par Flyway (V1 à V9)
```

**Choix assumés**
- **Pas de JPA.** Les requêtes spatiales et récursives (fil d'Ariane, ancêtres d'une zone) s'expriment mieux en SQL.
- **Pas de framework JavaScript.** Le serveur rend le HTML. HTMX remplace un seul élément, `#panneau`. La carte se contente de lire les attributs `data-*` de ce panneau.
- **Le panneau pilote la carte.** Cliquer une zone sur la carte revient à cliquer le lien correspondant dans le panneau. Il n'y a donc qu'une seule logique de navigation.

### Les URL

| URL | Rôle |
|---|---|
| `/` | La France et ses régions |
| `/zones/{id}` | Une zone (région, sous-région, appellation, lieu-dit) : ses sous-zones et ses vins |
| `/cuvees/{id}` | Fiche d'une cuvée : domaine, appellation, millésimes et prix |
| `/parcelles/{id}` | Fiche d'une parcelle : appellations, exploitants, cuvées issues |
| `/recherche` | Recherche multicritère ; tous les critères et le périmètre sont dans l'URL (partageable) |
| `/connexion` | Connexion à l'administration. Au premier démarrage, un compte `admin@parcelle.local` est créé ; son mot de passe vient de `PARCELLE_ADMIN_MOT_DE_PASSE` ou, à défaut, est tiré au hasard et écrit une seule fois dans le journal de démarrage |
| `/accords`, `/accords/plats/{id}` | Accords : choisir un plat, voir les styles conseillés, les cuvées du catalogue (filtres couleur et budget) et les styles à éviter, chacun avec ses raisons ; la carte allume les régions des vins conseillés |
| `/admin` | Administration (rôle ADMIN) : tableau de bord, règles d'accord (`/admin/regles`), domaines, parcelles exploitées sur le cadastre, cuvées, millésimes, prix, assemblage |
| `/api/zones/racines.geojson`, `/api/zones/fond.geojson` | Les régions viticoles, le fond de carte |
| `/api/zones/{id}/carte.geojson`, `/api/zones/{id}/parcelles.geojson` | Les sous-zones d'une zone, ses parcelles |

Chaque page a sa propre URL : on peut la partager, la recharger ou revenir en arrière.

## 5. Le modèle de données (25 tables et vues)

| Bloc | Tables et vues |
|---|---|
| Référentiel géographique | `appellation`, `terroir`, `parcelle`, `parcelle_appellation`, `zone_nav`, `zone_appellation`, `fond_carte` |
| Métier | `domaine`, `exploitation`, `cuvee`, `composition_cuvee`, `millesime`, `observation_prix`, `classement`, `media` |
| Accords (étape iii) | `style_de_vin`, `profil_sensoriel`, `plat` (avec `region_slug`), `profil_plat`, `regle_accord`, `avis_accord` ; vues `v_style_cuvee` et `v_profil_effectif` (profil de la cuvée, sinon de l'appellation, sinon du style de sa sous-région ou région) |
| Sécurité | `utilisateur`, `favori` |
| Recherche | vue `v_prix_courant`, vue matérialisée `mv_recherche` |

Les règles métier sont protégées par des **contraintes** : la somme des parts d'une cuvée ne dépasse pas 100 %, les prix sont positifs, les codes postaux sont valides. **15 tests SQL** vérifient ces contraintes.

## 6. Conception UML

Les fichiers sont dans `conception/uml/`, au format PlantUML, et décrivent le code tel qu'il est.

1. **Cas d'utilisation** : visiteur et administrateur, rangés par étape du sujet.
2. **Classes du domaine** : le graphe N:N du cru.
3. **Séquence « clic sur une parcelle »** : carte → HTMX → contrôleur → JDBC → PostGIS → fragment.
4. **Séquence « accord mets et vins »** : `AccordsController` → `Sommelier` → critères.
5. **Activité « périmètre de requête »** : sélectionner des zones à la souris.
6. **Déploiement** : navigateur, application et ses paquetages, base dans Docker.
7. **Classes du moteur d'accords** : l'interface `CritereAccord` (patron Stratégie) et ses implémentations.

## 7. Qualité

- **39 tests d'intégration et 9 tests unitaires du moteur d'accords** (Spring Boot, MockMvc, Testcontainers avec une vraie base PostGIS). Ils couvrent la navigation, les fragments HTMX, la restauration de l'historique, les fiches, le GeoJSON, le 404, la recherche (dont le filtre « Doux »), les accords (jamais de vin doux avec un plat salé, sauf foie gras et bleus), les avis et l'administration (connexion, règles d'accord, CSRF, validation, verrou optimiste, règles d'assemblage, en-têtes de cache).
- **15 tests de contraintes SQL**, joués dans une transaction annulée à la fin.
- Les fichiers statiques sont versionnés par empreinte de contenu, donc mis en cache un an sans jamais servir une version périmée.

## 8. Lancer le projet

```powershell
docker compose up -d          # PostgreSQL + PostGIS
.\lancer.cmd                  # application sur http://localhost:8080 (crée le schéma)
.\donnees\importer.ps1        # une seule fois : données réelles + commerce fictif (~20 min)
```

Pour les tests : `.\mvnw test` (Docker doit être lancé). Compte administrateur : voir `README.md`.

Mise en ligne : image Docker (`Dockerfile`) et Blueprint Render (`render.yaml`, service web + base PostGIS) ;
`donnees\publier.ps1` copie la base locale vers la base en ligne. Pas à pas : `docs/DEPLOIEMENT.md`.

## 9. Limites connues

- **Champagne absente** : elle ne figure pas dans le fichier INAO.
- **Fichier INAO informatif** : seule la délimitation officielle fait foi.
- **Types d'appellation déduits** : l'INAO ne les fournit pas.
- **Parcelles limitées** : seules 8 communes ont leurs parcelles (Côte de Nuits et Pauillac). Ajouter une commune revient à ajouter une ligne et relancer l'import.

## 10. Feuille de route

| Priorité | Chantier | Étape |
|---|---|---|
| ✅ | **Recherche** : appellation, millésime, fourchette de prix, couleur, périmètre choisi à la souris (`/recherche`) | ii |
| ✅ | **Administration graphique** (`/admin`, rôle ADMIN) : domaines placés d'un clic sur la carte, parcelles exploitées cliquées sur le cadastre, cuvées, millésimes et prix (historique conservé), assemblage | ii |
| 3 | **Étiquettes** générées en SVG par Java | ii |
| ✅ | **Accords mets et vins** (`/accords`) : du plat vers les styles et les cuvées, du vin vers les plats ; critères en patron Stratégie (`CritereAccord`) | iii |
| 5 | **Comptes et cave** : favoris, alertes de prix | — |
| 6 | **Interface définitive** : voir `docs/prompt-interfaces.md` | — |

## Accords mets et vins : comment ça marche

- **Profil d'un vin** (sucre, acidité, tanins, corps de 1 à 5, arômes). Aucune source publique ne mesure ces valeurs cuvée par cuvée. Le profil vient donc, dans l'ordre : du profil propre de la cuvée, de celui de son appellation, puis du **style** de sa sous-région ou de sa région. Le style est établi d'après les cépages principaux fixés par les cahiers des charges INAO. Ce sont des **repères de dégustation, pas des mesures**, et l'écran le dit. Un grand cru gagne un point de corps.
- **Profil d'un plat** : protéine, cuisson, gras, sucre, intensité, et la région d'origine pour les plats de terroir.
- **Critères** (patron Stratégie, interface `CritereAccord`) :
  - les règles simples « si le vin… et le plat… » sont des lignes de `regle_accord`, chacune avec la phrase montrée au visiteur ;
  - les comparaisons vin-plat sont en Java (`Comparaisons`) : puissance égale, sucre au dessert, acidité face au gras, accord de terroir.
- **Score** : la somme des poids. ≥ 6 « Accord remarquable », ≥ 4 « Très bon accord », ≥ 2 « Bon accord », < 0 « À éviter ». On garde au plus deux cuvées par appellation et un style par région.
- **Avis des visiteurs** : sous chaque cuvée conseillée, « Bon accord pour vous ? Oui / Non ». Sans compte, un jeton aléatoire en cookie (`parcelle_votant`, HttpOnly, un an) limite à un avis par navigateur et par couple plat-cuvée ; recliquer retire l'avis. À partir de trois avis, et s'ils ne sont pas partagés, ils ajoutent ou retirent jusqu'à 1,5 point (`AvisDesVisiteurs`). Cette route est la seule écriture publique ; elle se passe de jeton CSRF, qui ouvrirait une session à chaque visiteur et ne protégerait rien (n'importe qui peut voter).
- **Règles éditables** (`/admin/regles`) : poids (de −5 à 5, non nul), phrase et activation de chaque règle, avec verrou optimiste. Le sommelier relit les règles à chaque conseil : une modification vaut aussitôt.
