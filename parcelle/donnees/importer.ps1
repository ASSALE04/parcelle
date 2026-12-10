# Chaîne complète d'import des données (à lancer depuis le dossier parcelle, Docker ouvert) :
#   1. téléchargement des fichiers publics         (donnees/telecharger.ps1, une seule fois)
#   2. chargement brut dans le schéma « import »   (GDAL / ogr2ogr, conteneur Docker)
#   3. transformation en référentiel               (donnees/transformer.sql)
#   4. contours allégés pour l'affichage            (donnees/generaliser.sql)
#   5. données commerciales fictives                (donnees/generer_commerce.sql)
#
# Prérequis : la base existe et le schéma est à jour (lancer l'application une fois : Flyway).
# Durée : ~20 min la première fois (fusion des contours de toutes les AOC de France).
$ErrorActionPreference = 'Stop'
$racine = Split-Path $PSScriptRoot -Parent
Set-Location $racine

function Invoke-Etape([string]$titre, [scriptblock]$action) {
    Write-Host "`n=== $titre ===" -ForegroundColor Cyan
    $debut = Get-Date
    & $action
    if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) { throw "Échec : $titre" }
    Write-Host ("({0:mm\:ss})" -f ((Get-Date) - $debut))
}

function Invoke-Sql([string]$fichier) {
    docker cp $fichier "parcelle-db:/tmp/$(Split-Path $fichier -Leaf)" | Out-Null
    docker exec -e PGCLIENTENCODING=UTF8 parcelle-db psql -U parcelle -d parcelle -v ON_ERROR_STOP=1 -q `
        -f "/tmp/$(Split-Path $fichier -Leaf)"
}

Invoke-Etape 'Base de données' { docker compose up -d --wait }
Invoke-Etape 'Téléchargement' { & "$PSScriptRoot\telecharger.ps1" }
Invoke-Etape 'Chargement brut (GDAL)' {
    docker run --rm -v "${PSScriptRoot}:/donnees:ro" ghcr.io/osgeo/gdal:alpine-small-latest sh /donnees/charger_brut.sh
}
Invoke-Etape 'Transformation en référentiel' { Invoke-Sql "$PSScriptRoot\transformer.sql" }
Invoke-Etape 'Généralisation cartographique' { Invoke-Sql "$PSScriptRoot\generaliser.sql" }
Invoke-Etape 'Données commerciales fictives' { Invoke-Sql "$PSScriptRoot\generer_commerce.sql" }
Write-Host "`nImport terminé." -ForegroundColor Green
