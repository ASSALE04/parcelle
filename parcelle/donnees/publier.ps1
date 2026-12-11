# =====================================================================
# Copie la base locale vers une base PostgreSQL + PostGIS en ligne (Render, Neon…)
#
#   .\donnees\publier.ps1
#
# L'adresse de la base cible se lit dans la variable PARCELLE_BASE_CIBLE, sinon dans le
# fichier parcelle\.env.production (ignoré par Git), ligne :
#   PARCELLE_BASE_CIBLE=postgresql://utilisateur:motdepasse@hote:5432/base
# Elle n'est jamais affichée, ni passée en clair sur une ligne de commande.
#
# Ce qui part : le schéma public (référentiel INAO, cadastre, catalogue, règles d'accord,
# historique Flyway). Ce qui reste : le schéma « import » (données brutes, inutiles en ligne),
# les comptes et les avis des visiteurs. En ligne, le premier administrateur est créé au
# démarrage du site.
#
# La base cible doit être vide, ou ne contenir que les tables vides créées par le site :
# le script s'arrête sinon. Si la copie est interrompue (coupure réseau, base gratuite qui
# redémarre), relancez-le : il reprend où il s'était arrêté. Le travail est fait par
# publier.sh, dans un conteneur PostGIS branché sur le réseau de la base locale.
# =====================================================================
$ErrorActionPreference = 'Stop'
$racine = Split-Path $PSScriptRoot -Parent
$image = 'postgis/postgis:17-3.5'

$cible = $env:PARCELLE_BASE_CIBLE
$fichierEnv = Join-Path $racine '.env.production'
if (-not $cible -and (Test-Path $fichierEnv)) {
    $ligne = Get-Content $fichierEnv | Where-Object { $_ -match '^\s*PARCELLE_BASE_CIBLE\s*=' } | Select-Object -First 1
    if ($ligne) { $cible = ($ligne -split '=', 2)[1].Trim() }
}
if (-not $cible) { throw 'Adresse de la base cible introuvable : définissez PARCELLE_BASE_CIBLE ou parcelle\.env.production.' }

$enMarche = docker inspect parcelle-db --format '{{.State.Running}}'
if ($LASTEXITCODE -ne 0 -or $enMarche -ne 'true') { throw 'La base locale ne tourne pas : lancez « docker compose up -d ».' }
$reseaux = docker inspect parcelle-db --format '{{json .NetworkSettings.Networks}}' | ConvertFrom-Json
$reseau = $reseaux.PSObject.Properties.Name | Select-Object -First 1

# L'adresse passe par l'environnement du conteneur (« -e CIBLE » sans valeur la reprend d'ici).
$env:CIBLE = $cible
try {
    docker run --rm --network $reseau -e CIBLE -v "${PSScriptRoot}:/donnees:ro" $image bash /donnees/publier.sh
    if ($LASTEXITCODE -ne 0) { throw 'Copie arrêtée, pour la raison indiquée ci-dessus. Si elle a été coupée en route, relancez le script : il reprendra.' }
}
finally {
    Remove-Item Env:CIBLE -ErrorAction SilentlyContinue
}
