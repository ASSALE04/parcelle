#!/bin/sh
# Charge les fichiers bruts de donnees/brut dans le schéma « import » de PostGIS, tels quels.
# S'exécute dans le conteneur GDAL (voir donnees/importer.ps1). Peut être relancé sans risque.
set -eu

PG="PG:host=${PGHOST:-host.docker.internal} port=5432 dbname=parcelle user=parcelle password=parcelle_dev"
B=/donnees/brut
# Noms de tables qualifiés « import.xxx » (et non -lco SCHEMA) : sinon GDAL ne retrouve pas
# une table existante lors d'un -overwrite ou d'un -append.
OPTS="-lco GEOMETRY_NAME=geom -lco FID=gid -nlt PROMOTE_TO_MULTI --config PG_USE_COPY YES"

ogrinfo "$PG" -q -sql "CREATE SCHEMA IF NOT EXISTS import" >/dev/null

echo "INAO : délimitation parcellaire des AOC (France entière)…"
ogrinfo "$PG" -q -sql "DROP TABLE IF EXISTS import.denom_geom" >/dev/null   # cache de transformer.sql, à recalculer
ogr2ogr -f PostgreSQL "$PG" "/vsizip/$B/inao-delim-parcellaire-aoc.zip" -overwrite $OPTS \
    -nln import.inao_aoc -a_srs EPSG:2154 -oo ENCODING=UTF-8

echo "Contours administratifs…"
for c in regions departements; do
    ogr2ogr -f PostgreSQL "$PG" "/vsigzip/$B/$c-100m.geojson.gz" -overwrite $OPTS -nln "import.admin_$c"
done

echo "Cadastre…"
for couche in parcelles lieux_dits; do
    mode="-overwrite"
    for f in "$B"/cadastre-*-$couche.json.gz; do
        ogr2ogr -f PostgreSQL "$PG" "/vsigzip/$f" $mode $OPTS -nln "import.cadastre_$couche"
        mode="-append"   # la première commune crée la table, les suivantes s'ajoutent
    done
done
echo "Chargement brut terminé."
