# Stratégie de données — Parcelle

> Une application sans données crédibles ne se démontre pas. Les données sont le premier risque du projet, avant le code.

## 1. Principe : le terrain est réel, le commerce est fictif

| Donnée | Réelle ou fictive | Pourquoi |
|---|---|---|
| Contours des appellations et parcelles | **Réelle** (open data INAO) | Données publiques, c'est la force visuelle du projet |
| Lieux-dits, communes, contour de la France | **Réelle** (cadastre Etalab, IGN) | Données publiques |
| Noms d'appellations, de terroirs, cépages | **Réelle** | Informations publiques et factuelles |
| Domaines, châteaux, cuvées | **Fictive** (générée) | Ne pas attribuer de faux prix ou de faux vins à de vrais producteurs |
| Prix et historiques de prix | **Fictive** (générée) | Aucune source ouverte fiable ; et un prix inventé ne doit jamais viser une vraie marque |
| Étiquettes | **Fictive** (générée en SVG par Java) | Les vraies étiquettes sont des œuvres protégées |
| Vidéos et sons | **Propres ou sous licence libre** | Droits d'auteur (voir § 5) |
| Profils gustatifs des appellations | **Rédigés par l'équipe** | Connaissances générales, sources citées dans le rapport |
| Plats et règles d'accord | **Rédigés par l'équipe** | Bibliographie de l'énoncé (*L'Accord parfait*) |

Le site l'affiche clairement : « Domaines, cuvées et prix fictifs — données de démonstration ».

## 2. Le périmètre : profond sur deux zones, large partout ailleurs

| Niveau | Couverture | Usage dans la démo |
|---|---|---|
| Régions, sous-régions, appellations | **Toute la France viticole** | Étape (i) : navigation complète |
| Terroirs et parcelles | **Côte de Nuits** (Bourgogne) | Le cas « un terroir, beaucoup de domaines » (Clos de Vougeot) |
| Parcelles | **Une commune du Médoc** (ex. Pauillac) | Le cas « un château, des parcelles dispersées » |

Ces deux zones montrent les deux formes du piège N:N. Ajouter une région plus tard ne demande que de relancer l'import.

## 3. Les sources réelles

| Source | Contenu | Format | Licence | Remarques |
|---|---|---|---|---|
| [INAO — Délimitation parcellaire des AOC viticoles](https://www.data.gouv.fr/datasets/5aaf6b7ec751df67b0d7a87f) | Aires parcellaires par appellation, avec l'identifiant et le nom de l'appellation | Shapefile, Lambert 93 | **À confirmer sur la page** (une mention de 2019 indique la Licence Ouverte Etalab 2.0) | Couverture **incomplète** (numérisation en cours) ; valeur **informative**, seuls les plans du portail INAO font foi |
| [Cadastre Etalab](https://www.data.gouv.fr/datasets/cadastre) | Parcelles cadastrales, **lieux-dits** | GeoJSON, Shapefile, par commune | À confirmer (republications sous Licence Ouverte 2.0) | Mise à jour trimestrielle ; la couche `lieux_dits` sert à construire les terroirs |
| IGN Admin Express | Communes, départements, contour de la France | Shapefile / GeoPackage | Licence Ouverte (à vérifier) | Fond de carte sobre, sans tuiles routières |
| Référentiel écrit par l'équipe (`donnees/referentiel/zones.csv`) | Rattachement appellation → sous-région → région | CSV | Le nôtre | Aucune source ouverte ne fournit ce découpage ; quelques centaines de lignes |

**Action avant tout import :** ouvrir chaque page de jeu de données et noter la licence exacte et la date de téléchargement dans `donnees/SOURCES.md`. C'est aussi une ligne du rapport.

## 4. Les données fictives : un générateur Java

Un module `outils/generateur`, lancé en une commande. **Graine aléatoire fixe** : les mêmes données à chaque exécution, donc des tests et des démos reproductibles.

### 4.1 Domaines
- Noms construits à partir de patronymes et de toponymes génériques (« Domaine Berthet-Rocault », « Château de la Grave-Haute »), vérifiés contre une liste de vrais domaines connus pour éviter toute homonymie.
- Adresse dans une vraie commune de la zone, position GPS tirée au hasard dans la commune.

### 4.2 Exploitations : reproduire la réalité de chaque région
- **Bourgogne : morcellement.** Chaque terroir est découpé entre de nombreux domaines ; un grand terroir comme le Clos de Vougeot en reçoit plusieurs dizaines, souvent pour quelques ares chacun.
- **Bordeaux : concentration dispersée.** Peu de châteaux, chacun exploitant des parcelles **non contiguës** réparties dans la commune.
- Quelques ventes de vignes datées (`jusqua` renseigné), pour montrer l'historique.

### 4.3 Cuvées et compositions
- Bourgogne : une cuvée par terroir exploité (« Clos de Vougeot Grand Cru »), plus une cuvée village qui assemble les petites parcelles.
- Bordeaux : un grand vin + un second vin par château, qui se partagent ses parcelles.
- **Les compositions respectent les règles de la base** : le domaine exploite bien la parcelle, et le total fait 100 %. Le générateur est donc aussi un test des contraintes.

### 4.4 Prix : un modèle simple mais crédible
```
prix = base(niveau d'appellation)
     × coefficient(millésime, région)
     × facteur(âge du vin)
     × bruit aléatoire (loi log-normale)
```
- **Base selon le niveau** : régionale < communale < premier cru < grand cru.
- **Coefficient du millésime** par région : une table de « qualité » fictive mais cohérente, signalée comme telle.
- **Sources** : prix au domaine < prix caviste ; quelques prix d'enchères pour les vieux millésimes.
- **Historique** : une observation par trimestre, en marche aléatoire, pour tracer les courbes de prix.

### 4.5 Étiquettes générées
Java produit pour chaque cuvée une étiquette **SVG** à partir de quelques gabarits (bourguignon, bordelais), avec le nom du domaine, l'appellation et le millésime. Elle est convertie en image et déposée dans MinIO. Résultat : des étiquettes uniques, cohérentes et libres de droits.

### 4.6 Profils gustatifs, plats et règles
- Profil type pour chaque appellation de la démo (échelles de 1 à 5), rédigé par l'équipe ; chaque cuvée reçoit un léger écart aléatoire.
- Environ **40 plats**, de l'entrée au dessert, avec leur profil.
- Environ **25 règles d'accord**, chacune avec son explication, sourcées dans la bibliographie.

## 5. Les médias

| Option | Avantages | Contraintes |
|---|---|---|
| **Nos propres prises** (vignes, cave, bruit d'un chai, d'un bouchon) | Aucun problème de droits, et authentique | Demande d'aller filmer ; un téléphone suffit |
| **Wikimedia Commons** | Beaucoup de photos et de vidéos de vignobles | Licences CC BY / CC BY-SA : **afficher l'auteur et la licence** |
| Banques d'images gratuites | Qualité visuelle | Vérifier la licence de chaque fichier |

La table `media` enregistre l'auteur, la licence et la source (migration V7). La base **refuse** un média tiers sans attribution.

## 6. Le pipeline : tout se recharge en une commande

```
1. Télécharger    sources réelles → donnees/brut/         (script, avec contrôle d'empreinte)
2. Importer       ogr2ogr (conteneur Docker GDAL) → schéma « import » de PostGIS
3. Transformer    SQL : Lambert 93 → WGS84, ST_MakeValid, ST_Multi,
                  fusion par appellation, terroirs depuis les lieux-dits,
                  construction de zone_nav, simplification des contours
4. Générer        outils/generateur (Java, graine fixe) → domaines, exploitations,
                  cuvées, millésimes, prix, étiquettes
5. Contrôler      requêtes de vérification (voir § 7) — échec = arrêt
6. Rafraîchir     REFRESH MATERIALIZED VIEW mv_recherche
```

- GDAL tourne **dans un conteneur Docker** : rien à installer sur Windows.
- Les fichiers bruts ne sont pas mis dans Git (trop lourds) : seuls les scripts le sont.
- Un **jeu réduit** (quelques communes) est généré pour les tests automatisés, afin qu'ils restent rapides.

## 7. Contrôles qualité (exécutés à chaque chargement)

- Toute géométrie est valide (`ST_IsValid`).
- Toute appellation de la démo est rattachée à une zone de la carte.
- Toute cuvée a au moins un millésime, et tout millésime au moins un prix.
- Toute composition totalise 100 %.
- Aucun domaine fictif ne porte le nom d'un vrai domaine de la liste de contrôle.
- Volumes attendus (nombre de parcelles, de domaines, de cuvées) dans une fourchette donnée.

## 8. Cadre légal

- **Attribution** des données ouvertes (INAO, Etalab, IGN) dans le pied de page et dans le rapport.
- **Loi Évin** : message sanitaire « L'abus d'alcool est dangereux pour la santé, à consommer avec modération » visible sur le site ; pas d'association du vin à la réussite sociale ou sportive.
- **Mention** permanente : domaines, cuvées et prix fictifs, données de démonstration.
