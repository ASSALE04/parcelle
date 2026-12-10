# Télécharge les données géographiques publiques dans donnees/brut (non versionné).
# Toutes sous Licence Ouverte Etalab 2.0 : voir donnees/SOURCES.md.
# Usage (depuis le dossier parcelle) :  .\donnees\telecharger.ps1
$ErrorActionPreference = 'Stop'
$brut = Join-Path $PSScriptRoot 'brut'
New-Item -ItemType Directory -Force $brut | Out-Null

function Get-Fichier([string]$url, [string]$nom) {
    $cible = Join-Path $brut $nom
    if (Test-Path $cible) { Write-Host "déjà là   $nom"; return }
    Write-Host "téléchargement  $nom"
    Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile "$cible.part"
    Move-Item "$cible.part" $cible
}

# 1. INAO — délimitation parcellaire des AOC viticoles (shapefile, Lambert 93)
Get-Fichier 'https://static.data.gouv.fr/resources/delimitation-parcellaire-des-aoc-viticoles-de-linao/20261130-223943/2026-11-30-delim-parcellaire-aoc-shp.zip' 'inao-delim-parcellaire-aoc.zip'

# 2. Cadastre Etalab — parcelles et lieux-dits des communes détaillées
$communes = @{
    '21295' = 'Gevrey-Chambertin'; '21442' = 'Morey-Saint-Denis'; '21133' = 'Chambolle-Musigny'
    '21716' = 'Vougeot'; '21714' = 'Vosne-Romanée'; '21267' = 'Flagey-Echézeaux'
    '21464' = 'Nuits-Saint-Georges'; '33314' = 'Pauillac'
}
foreach ($insee in $communes.Keys) {
    $dep = $insee.Substring(0, 2)
    foreach ($couche in 'parcelles', 'lieux_dits') {
        Get-Fichier "https://cadastre.data.gouv.fr/data/etalab-cadastre/latest/geojson/communes/$dep/$insee/cadastre-$insee-$couche.json.gz" "cadastre-$insee-$couche.json.gz"
    }
}

# 3. Contours administratifs Etalab (fond de carte)
foreach ($couche in 'regions', 'departements') {
    Get-Fichier "https://etalab-datasets.geo.data.gouv.fr/contours-administratifs/2025/geojson/$couche-100m.geojson.gz" "$couche-100m.geojson.gz"
}

Write-Host "Terminé : $((Get-ChildItem $brut | Measure-Object Length -Sum).Sum / 1MB -as [int]) Mo dans $brut"
