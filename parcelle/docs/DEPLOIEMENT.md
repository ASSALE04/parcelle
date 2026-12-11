# Mettre Parcelle en ligne sur Render

Le site tourne sur [Render](https://render.com) : un **service web** (l'image Docker de `parcelle/Dockerfile`)
et une **base PostgreSQL + PostGIS**. Les deux sont décrits dans [`render.yaml`](../../render.yaml), à la racine
du dépôt : Render les crée d'après ce fichier.

Ce qui part en ligne : le code, le référentiel INAO, le cadastre des zones, le catalogue (domaines et prix
**fictifs**, signalés comme tels sur le site) et les règles d'accord. Ce qui reste sur votre machine : les données
brutes d'import, les comptes et les avis des visiteurs.

## Avant de commencer

- Le dépôt est sur GitHub.
- Docker tourne en local et la base locale est à jour (`docker compose up -d`, voir le [README](../README.md)).
- Un compte Render (connexion avec GitHub, aucune carte bancaire demandée pour l'offre gratuite).

## 1. Créer le site et la base

1. Render → **New** → **Blueprint** → choisir le dépôt `parcelle`.
2. Render lit `render.yaml` et annonce une base `parcelle-db` et un service web `parcelle`.
3. Il demande la valeur de **`PARCELLE_ADMIN_MOT_DE_PASSE`** : le mot de passe du compte administrateur en ligne.
   Choisissez-en un vrai, différent de celui du poste de développement. Render ne le redemandera plus.
   Vous pouvez aussi laisser le champ vide : le site tire alors un mot de passe au hasard à son démarrage et
   l'écrit une seule fois dans ses journaux (voir l'étape 3).
4. **Apply**. La base est créée, puis le site est compilé et démarré (5 à 10 minutes la première fois).

Le site démarre alors sur une base vide : Flyway crée les tables, sans données. C'est attendu.

## 2. Copier les données

La base n'accepte aucune connexion venue d'Internet (`ipAllowList: []`). On l'ouvre à votre seule adresse
le temps de la copie :

1. Relever votre adresse IP publique. Certaines connexions (box, partage de connexion) sortent par plusieurs
   adresses qui alternent : interrogez-la plusieurs fois pour les avoir toutes.
   ```powershell
   1..10 | ForEach-Object { Invoke-RestMethod https://api.ipify.org } | Sort-Object -Unique
   ```
2. Render → base `parcelle-db` → page **Info** → rubrique **PostgreSQL Inbound IP Rules** : **Add source** pour
   chaque adresse, sous la forme `1.2.3.4/32`, puis **Save**.
3. Sur la même page, rubrique **Connections** : copier l'**External Database URL** (bouton **Copy**).
4. Créer le fichier `parcelle/.env.production` (ignoré par Git) avec une seule ligne :
   ```
   PARCELLE_BASE_CIBLE=l-adresse-copiée
   ```
5. Depuis le dossier `parcelle` :
   ```powershell
   .\donnees\publier.ps1
   ```
   Le script vérifie la base cible, remplace les tables vides créées par le site, exporte la base locale et
   l'envoie (une dizaine de minutes), puis compare la copie à l'original : nombre de lignes de chaque table et
   empreinte de toutes les géométries. Il refuse d'écraser une base qui contient déjà des domaines.

   La base gratuite est petite (environ 256 Mo de mémoire) et coupe parfois la connexion : le script envoie
   les données par petits paquets, et **si la copie s'arrête, il suffit de le relancer** : il reprend là où il
   s'était arrêté. Pendant la copie, il retire les contrôles `st_isvalid` des géométries : valider l'aire du
   Languedoc (14 Mo) suffit à faire redémarrer la base. Il les remet à la fin pour les écritures suivantes,
   sans revalider les lignes copiées, qui les ont déjà passés dans la base locale.
6. Retirer vos adresses des **PostgreSQL Inbound IP Rules** (icône corbeille, puis **Save**). Pour la dernière,
   Render demande de taper une phrase de confirmation (« block all internet traffic to PostgreSQL ») : c'est
   l'état voulu, le site joint la base par le réseau interne de Render.
7. Supprimer `parcelle/.env.production` : il contient le mot de passe de la base.

## 3. Redémarrer et vérifier

1. Render → service `parcelle` → **Manual Deploy** → **Restart service** (pas besoin de recompiler). Au
   démarrage, le site recrée le compte administrateur : la copie n'emporte aucun compte.
2. Ouvrir l'adresse en `onrender.com` du service : la carte, la recherche, les accords.
3. `/connexion` avec `admin@parcelle.local` et le mot de passe choisi à l'étape 1. Si le champ était resté vide :
   service `parcelle` → **Logs**, chercher « mot de passe » et prendre la ligne **la plus récente**. Celle du
   tout premier démarrage, avant la copie, correspond à un compte que la copie a effacé.

## Ensuite

- **Mises à jour** : si le Blueprint est relié au dépôt par l'application GitHub de Render, chaque `git push`
  sur `main` redéploie le site. S'il a été créé depuis l'adresse publique du dépôt (**Public Git Repository**),
  il ne l'est pas : service `parcelle` → **Manual Deploy** → **Deploy latest commit**. Les nouvelles
  migrations Flyway s'appliquent au démarrage.
- **Données saisies en ligne** (domaines, cuvées, avis) : elles n'existent que dans la base en ligne, et la
  base locale n'existe que sur votre machine. Le script ne copie que vers une base vide.

## Limites de l'offre gratuite

| | Effet |
|---|---|
| Service web | Mis en veille après 15 minutes sans visite ; la visite suivante attend environ une minute. |
| Base | 1 Go (Parcelle en occupe environ 300 Mo), aucune sauvegarde, une seule base gratuite par compte. |
| Base | Environ 256 Mo de mémoire : une requête trop gourmande la fait redémarrer (une à deux minutes). |
| Base | **Expire 30 jours après sa création**, puis 14 jours de grâce avant suppression. |

À l'expiration, trois issues :

- passer la base sur une offre payante (rien d'autre à changer) ;
- supprimer la base, la faire recréer par le Blueprint (sa page dans Render → **Manual Sync**), puis refaire
  les étapes 2 et 3 ;
- utiliser une base PostGIS ailleurs (Neon, par exemple, gratuite et sans expiration, 0,5 Go) : dans le service
  `parcelle`, remplacer les variables `DB_*` par `SPRING_DATASOURCE_URL`
  (`jdbc:postgresql://hôte/base?sslmode=require`), `DB_USER` et `DB_PASSWORD`, puis refaire les étapes 2 et 3
  avec l'adresse de cette base.

## Vérifier l'image sans Render

```powershell
docker build -t parcelle:prod .
docker run --rm -p 10000:10000 -e PORT=10000 -e DB_HOST=host.docker.internal parcelle:prod
```

Le site répond sur http://localhost:10000, branché sur la base locale.
