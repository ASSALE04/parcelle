# Conception UML — Parcelle (Projet Java n°5 : site internet des vins)

Diagrammes écrits en **PlantUML** : du texte versionné avec le code, qui se transforme en images.
Ils décrivent l'application **telle qu'elle est codée** (mise à jour du 10 décembre 2026).

| Fichier | Diagramme | Ce qu'il montre |
|---|---|---|
| `01-cas-utilisation.puml` | Cas d'utilisation | Le visiteur (sans compte) et l'administrateur, et ce que chacun peut faire, rangé par étape du sujet |
| `02-classes-domaine.puml` | Classes | Le modèle de données : navigation, terrain, métier, accords, sécurité. Le « cru » y est un **graphe N:N** (classes d'association `Exploitation` et `CompositionCuvee`) |
| `03-sequence-clic-parcelle.puml` | Séquence | Clic sur une parcelle : carte → HTMX → `CarteController` → DAO JDBC → PostGIS → fragment Thymeleaf → la carte se synchronise |
| `04-sequence-accord.puml` | Séquence | « Quel vin pour ce plat ? » : `AccordsController` → `Sommelier` → critères ; styles conseillés puis cuvées du catalogue, avec l'avis des visiteurs |
| `05-activite-perimetre.puml` | Activité | Recherche dans un périmètre choisi à la souris : les règles de `Perimetre.basculer`, puis les filtres |
| `06-deploiement.puml` | Déploiement et composants | Navigateur, application Spring Boot et ses paquetages, PostgreSQL/PostGIS dans Docker |
| `07-classes-moteur-accords.puml` | Classes | Le moteur d'accords : l'interface `CritereAccord` (patron Stratégie) et ses implémentations |

Ce qui est dans le schéma de la base mais pas encore dans l'interface (comptes membre et producteur, favoris,
médias, classements) est marqué **« prévu »** (classes grisées dans le diagramme 02, note dans le diagramme 01).

## Voir les diagrammes

- **Sans rien installer** : chaque `.puml` a son image `.png` à côté (générée avec PlantUML 1.2026.10).
- **IntelliJ IDEA** : extension « PlantUML Integration » → ouvrir un `.puml`, l'aperçu s'affiche à droite.
- **VS Code** : extension « PlantUML » (jebbs) → `Alt+D` pour l'aperçu.
- Les deux extensions ont besoin d'un **JDK** (celui du projet suffit).
- Les diagrammes de classes, de cas d'utilisation et de déploiement utilisent `!pragma layout smetana` :
  **Graphviz n'est pas nécessaire**.

## Correspondance avec le sujet

| Énoncé | Diagramme(s) | Code |
|---|---|---|
| Base des crus, millésimes et prix | 02 : `Millesime` et `ObservationPrix` (prix daté) | `db/migration/V3__metier.sql` |
| Carte cliquable région → sous-région → appellations et villages | 02 : `ZoneNav` (arbre auto-référencé) ; 03 | `geo/`, `static/js/carte.js` |
| Clic sur une parcelle : étiquette, adresse du producteur, millésimes, prix | 02 : `Exploitation`, `CompositionCuvee` ; 03 | `parcelle/`, `web/CarteController` |
| Gestion graphique de la base | 01 ; 06 (`admin`) | `admin/`, `web/AdminController` |
| Recherche par appellation, millésime, fourchette de prix | 05 | `recherche/`, `web/RechercheController` |
| Accords mets et vins | 02 (paquetage D) ; 04 ; 07 | `accords/`, `web/AccordsController` |
