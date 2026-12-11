# =====================================================================
# Copie la base locale vers une base PostgreSQL + PostGIS en ligne (Render, Neon…)
#
#   .\donnees\publier.ps1
#
# L'adresse de la base cible se lit dans la variable PARCELLE_BASE_CIBLE, sinon dans le
# fichier parcelle\.env.production (ignoré par Git), ligne :
#   PARCELLE_BASE_CIBLE=postgresql://utilisateur:motdepasse@hote:5432/base
# Elle n'est jamais affichée.
#
# Ce qui part : le schéma public (référentiel INAO, cadastre, catalogue, règles d'accord,
# historique Flyway). Ce qui reste : le schéma « import » (données brutes, inutiles en ligne),
# les comptes et les avis des visiteurs. En ligne, le premier administrateur est créé au
# démarrage avec PARCELLE_ADMIN_MOT_DE_PASSE.
#
# La base cible doit être vide : le script s'arrête sinon.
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

# Le SQL passe par l'entrée standard : aucun guillemet imbriqué dans la ligne de commande
# (Windows PowerShell 5.1 les abîme en les transmettant à docker).
function Invoke-SqlCible([string]$sql) {
    $sortie = $sql | docker run -i --rm -e "CIBLE=$cible" $image sh -c 'psql $CIBLE -v ON_ERROR_STOP=1 -qAt'
    if ($LASTEXITCODE -ne 0) { throw 'Requête sur la base cible en échec.' }
    $sortie
}

Write-Host '1/4  Base cible : connexion et contenu...'
$tables = Invoke-SqlCible "select count(*) from pg_tables where schemaname = 'public' and tablename <> 'spatial_ref_sys';"
if ([int]$tables -gt 0) {
    # Cas attendu sur Render : le site a démarré avant l'import, Flyway a créé les tables vides.
    # On ne remplace qu'une base sans aucun domaine ; une base qui a des données est protégée.
    $domaines = Invoke-SqlCible "select case when to_regclass('public.domaine') is null then -1 else (select count(*) from domaine) end;"
    if ([int]$domaines -ne 0) { throw "La base cible contient déjà des données ($tables tables) : rien n'est copié." }
    Write-Host '     schéma vide créé par le site au démarrage : il est remplacé'
    Invoke-SqlCible 'set client_min_messages = warning; drop schema public cascade; create schema public;' | Out-Null
}

Write-Host '2/4  Export de la base locale (sans comptes ni avis)...'
docker exec parcelle-db pg_dump -U parcelle -d parcelle -Fc --schema=public `
    --exclude-table-data=public.utilisateur --exclude-table-data=public.avis_accord `
    --exclude-table-data=public.spatial_ref_sys -f /tmp/parcelle.dump
if ($LASTEXITCODE -ne 0) { throw 'Export local en échec.' }
$dump = Join-Path $env:TEMP 'parcelle.dump'
docker cp parcelle-db:/tmp/parcelle.dump $dump | Out-Null
Write-Host ('     {0:N0} Mo' -f ((Get-Item $dump).Length / 1MB))

Write-Host '3/4  Extensions sur la base cible...'
Invoke-SqlCible 'create extension if not exists postgis; create extension if not exists unaccent; create extension if not exists pg_trgm; create extension if not exists btree_gist;' | Out-Null

Write-Host '4/4  Import (quelques minutes)...'
# Le schéma public existe déjà sur toute base, et son commentaire appartient au propriétaire
# de l'hébergeur : ces deux entrées du sommaire sont écartées, tout le reste est importé.
docker run --rm -e "CIBLE=$cible" -v "${dump}:/parcelle.dump:ro" $image sh -c `
    'pg_restore -l /parcelle.dump | grep -v -e SCHEMA.-.public -e SCHEMA.public > /tmp/sommaire && pg_restore --no-owner --no-acl --exit-on-error -L /tmp/sommaire -d $CIBLE /parcelle.dump'
if ($LASTEXITCODE -ne 0) { throw 'Import en échec.' }
Remove-Item $dump

Invoke-SqlCible "select 'cuvées : ' || count(*) from cuvee; select 'parcelles : ' || count(*) from parcelle; select 'dernière migration Flyway : V' || version from flyway_schema_history order by installed_rank desc limit 1;"
Write-Host 'Terminé. Démarrez (ou redémarrez) le service web.'
