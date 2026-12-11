# Parcelle — site internet des vins (projet Java n°5)

Une carte de France des vins, du vignoble à la parcelle cadastrale : on y explore les appellations, on consulte les
cuvées avec leurs millésimes et leurs prix, on cherche un vin dans une zone choisie à la souris, et on demande
quel vin servir avec un plat.

Aires d'appellation (INAO) et parcelles (cadastre) **réelles** ; domaines, cuvées et prix **fictifs**.
Présentation complète : [`docs/PROJET.md`](docs/PROJET.md). Diagrammes UML : [`../conception/uml`](../conception/uml).

## Prérequis

- **Docker Desktop**, ouvert (la base de données tourne dedans, les tests aussi).
- **JDK 21** (Eclipse Temurin conseillé). Maven n'est pas nécessaire : le projet fournit `mvnw`.

## Lancer le projet

Toutes les commandes se lancent dans ce dossier (`parcelle`), depuis PowerShell.

**1. Démarrer la base** (PostgreSQL 17 + PostGIS 3.5) :

```powershell
docker compose up -d
```

**2. Lancer l'application une première fois** : Flyway crée le schéma (`src/main/resources/db/migration`).

```powershell
.\lancer.cmd
```

Depuis IntelliJ : exécuter `ParcelleApplication` après l'étape 1. L'application répond sur http://localhost:8080.

**3. Charger les données, une seule fois** (application arrêtée ou non) :

```powershell
.\donnees\importer.ps1
```

Le script télécharge les fichiers publics dans `donnees/brut` (non versionné, ~260 Mo), les charge avec GDAL dans un
conteneur Docker, puis génère les domaines, cuvées et prix fictifs. Compter **une vingtaine de minutes** la première
fois. Sources et licences : [`donnees/SOURCES.md`](donnees/SOURCES.md).

Les données restent dans le volume Docker `db-data` : les fois suivantes, l'étape 2 suffit.
`docker compose down -v` efface tout (il faudra refaire l'étape 3).

## Le compte administrateur

L'administration (`/admin`, lien « Administration » après connexion sur `/connexion`) demande un compte.
Au démarrage, s'il n'existe aucun administrateur, l'application en crée un :

- **email** : `admin@parcelle.local` (ou la valeur de `parcelle.admin.email`) ;
- **mot de passe** : celui de la variable d'environnement `PARCELLE_ADMIN_MOT_DE_PASSE` si elle est définie,
  sinon un mot de passe aléatoire **écrit une seule fois dans le journal de démarrage** (ligne « Compte administrateur… »).

Pour choisir le mot de passe dès le premier lancement :

```powershell
$env:PARCELLE_ADMIN_MOT_DE_PASSE = "un-mot-de-passe-a-vous"; .\lancer.cmd
```

Le compte est créé une seule fois. Mot de passe perdu : supprimer la ligne de la table `utilisateur`
et relancer l'application.

## Mise en ligne

Le site se déploie sur Render : image Docker ([`Dockerfile`](Dockerfile)), service web et base PostGIS décrits
dans [`render.yaml`](../render.yaml), copie des données par `donnees\publier.ps1`.
Pas à pas et limites de l'offre gratuite : [`docs/DEPLOIEMENT.md`](docs/DEPLOIEMENT.md).

## Tests

```powershell
.\mvnw test
```

48 tests : 39 tests d'intégration (Spring Boot, MockMvc, et une base PostGIS jetable lancée par Testcontainers,
d'où le besoin de Docker) et 9 tests unitaires du moteur d'accords.

## Ce qu'on trouve dans l'application

| Adresse | Écran |
|---|---|
| `/` | Carte de France : région → sous-région → appellation → village → parcelles |
| `/cuvees/{id}` | Fiche d'une cuvée : millésimes, prix, plats conseillés (« À table ») |
| `/parcelles/{id}` | Fiche d'une parcelle : appellations, exploitants et leur adresse, cuvées issues de la parcelle |
| `/recherche` | Recherche par texte, millésime, prix, couleur, dans des zones choisies sur la carte |
| `/accords` | Accords mets et vins : du plat vers les vins, avec les raisons ; avis des visiteurs |
| `/admin` | Administration : domaines, parcelles exploitées, cuvées, prix, assemblage, règles d'accord |

## Organisation du code

| Dossier | Contenu |
|---|---|
| `src/main/java/fr/parcelle/geo` | arbre de navigation de la carte, API GeoJSON |
| `src/main/java/fr/parcelle/catalogue` | cuvées, millésimes, prix |
| `src/main/java/fr/parcelle/parcelle` | fiche d'une parcelle |
| `src/main/java/fr/parcelle/recherche` | critères et périmètre de recherche |
| `src/main/java/fr/parcelle/accords` | moteur d'accords (`Sommelier`, critères en patron Stratégie, avis) |
| `src/main/java/fr/parcelle/admin` | administration : formulaires, règles métier, accès aux données |
| `src/main/java/fr/parcelle/securite` | Spring Security, comptes, premier administrateur |
| `src/main/java/fr/parcelle/web` | contrôleurs des pages (Thymeleaf + HTMX) |
| `src/main/resources/db/migration` | migrations SQL Flyway (V1 à V12) |
| `src/main/resources/static/js/carte.js` | la carte MapLibre |
| `donnees/` | scripts d'import des données ouvertes |
| `docs/` | présentation du projet, stratégie de données |

## Comment la carte et le panneau se parlent

Chaque écran a sa propre adresse (`/zones/3`, `/cuvees/2`) : accès direct = page entière, navigation HTMX =
panneau seul. La carte lit dans les attributs `data-*` du panneau ce qu'elle doit afficher ; cliquer une zone sur
la carte revient à cliquer le lien correspondant du panneau.
