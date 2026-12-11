#!/bin/bash
# =====================================================================
# Copie la base locale vers une base PostgreSQL + PostGIS en ligne.
# Lancé par publier.ps1 dans un conteneur postgis/postgis branché sur le réseau de la base
# locale (conteneur parcelle-db) ; l'adresse de la base cible arrive dans la variable CIBLE.
#
# Pensé pour les petites bases gratuites (Render : environ 256 Mo de mémoire), qui coupent
# les longues connexions et plantent sur les très grosses géométries :
#  - chaque envoi est une transaction courte : les tables à identifiant partent par paquets
#    d'environ 2,5 Mo (COPY binaire), les autres d'un bloc ; un envoi coupé est refait seul ;
#  - les contrôles CHECK st_isvalid sont retirés pendant la copie, puis remis NOT VALID :
#    valider l'aire du Languedoc (14 Mo, 908 877 points) suffit à faire planter la base.
#    Les lignes copiées les ont déjà passés dans la base locale, et les écritures suivantes
#    y restent soumises ;
#  - le script reprend là où il s'est arrêté : il suffit de le relancer.
# =====================================================================
set -u

# Identifiants de développement de compose.yaml : la base locale n'est pas exposée en ligne.
LOCALE="postgresql://parcelle:parcelle_dev@parcelle-db:5432/parcelle"
C="$CIBLE"
case "$C" in *\?*) C="$C&" ;; *) C="$C?" ;; esac
C="${C}keepalives=1&keepalives_idle=15&keepalives_interval=5&keepalives_count=6&connect_timeout=20"
T=/tmp/publier
DUMP=$T/parcelle.dump
PAQUET=2600000   # octets par envoi
mkdir -p $T

cible() { psql "$C" -v ON_ERROR_STOP=1 -qAt -c "$1"; }
locale() { psql "$LOCALE" -v ON_ERROR_STOP=1 -qAt -c "$1"; }

# Après une coupure, la base gratuite peut mettre une ou deux minutes à revenir.
attendre_cible() {
    local i
    for i in $(seq 1 30); do cible "select 1" > /dev/null 2>&1 && return 0; sleep 10; done
    echo "   la base cible ne répond plus depuis 5 minutes" >&2
    return 1
}
# Refait une étape quand la connexion a lâché. psql sort avec le code 2 quand la connexion est
# perdue ; toute autre erreur, si la base répond encore, est une vraie erreur : on s'arrête.
insister() {
    local n=0 code
    while :; do
        "$@" && return 0
        code=$?
        if [ $code != 2 ] && cible "select 1" > /dev/null 2>&1; then return $code; fi
        n=$((n + 1))
        if [ $n -ge 4 ]; then echo "   échec après $n tentatives : relancez le script, il reprendra ici" >&2; return 1; fi
        echo "   connexion perdue, nouvelle tentative ($n) dès que la base répond…" >&2
        sleep 15
        attendre_cible || return 1
    done
}
arreter() { echo "ARRÊT : $1" >&2; exit 1; }

echo "1/7  Base cible : connexion et contenu…"
insister cible "select 1" > /dev/null || arreter "base cible injoignable (adresse, accès IP ?)"
etat=$(insister cible "select case
        when to_regclass('public.publication_en_cours') is not null then 'reprise'
        when not exists (select 1 from pg_tables where schemaname = 'public' and tablename <> 'spatial_ref_sys') then 'vide'
        when to_regclass('public.domaine') is null then 'autre'
        else 'tables' end") || exit 1
if [ "$etat" = tables ]; then
    # Cas attendu sur Render : le site a démarré avant la copie, Flyway a créé les tables vides.
    # On ne remplace qu'une base sans aucun domaine ; une base qui a des données est protégée.
    domaines=$(insister cible "select count(*) from public.domaine") || exit 1
    [ "$domaines" = 0 ] && etat=vide || etat=pleine
fi
case "$etat" in
    pleine) arreter "la base cible contient déjà des domaines : rien n'est copié." ;;
    autre) arreter "la base cible contient d'autres tables que celles de Parcelle : rien n'est copié." ;;
    vide) echo "     base vide (ou tables vides créées par le site au démarrage) : elle est remplie" ;;
    reprise) echo "     copie interrompue trouvée : elle reprend" ;;
esac

echo "2/7  Export de la base locale (sans comptes ni avis)…"
pg_dump "$LOCALE" -Fc --schema=public \
    --exclude-table-data=public.utilisateur --exclude-table-data=public.avis_accord \
    --exclude-table-data=public.spatial_ref_sys -f $DUMP || arreter "export local en échec"
# Le schéma public existe sur toute base et son commentaire appartient à l'hébergeur : écartés.
pg_restore -l $DUMP | grep -v -e 'SCHEMA - public' -e 'SCHEMA public' > $T/sommaire
locale "select c.relname || '|' || con.conname || '|' || pg_get_constraintdef(con.oid)
        from pg_constraint con join pg_class c on c.oid = con.conrelid
        where con.contype = 'c' and c.relnamespace = 'public'::regnamespace
          and pg_get_constraintdef(con.oid) ~* 'st_isvalid' order by 1" > $T/controles || arreter "lecture locale en échec"
echo "     $(( $(stat -c %s $DUMP) / 1048576 )) Mo"

echo "3/7  Tables…"
retirer_controles() {
    local t nom def sql=""
    while IFS='|' read -r t nom def; do sql="$sql alter table public.$t drop constraint if exists $nom;"; done < $T/controles
    [ -z "$sql" ] || cible "set client_min_messages = warning; $sql"
}
if [ "$etat" = vide ]; then
    preparer() {
        cible "set client_min_messages = warning; drop schema if exists public cascade; create schema public;
               create extension if not exists postgis; create extension if not exists unaccent;
               create extension if not exists pg_trgm; create extension if not exists btree_gist;" &&
            pg_restore --no-owner --no-acl --exit-on-error --single-transaction --section=pre-data \
                -L $T/sommaire -d "$C" $DUMP
    }
    insister preparer || exit 1
fi
insister retirer_controles || exit 1
insister cible "set client_min_messages = warning;
                create table if not exists public.publication_en_cours (debut timestamptz default now())" || exit 1

# Envoi d'un paquet : dans une seule transaction, on efface le paquet côté cible puis on le recopie.
envoyer() { # table colonnes condition
    set -o pipefail
    psql "$LOCALE" -v ON_ERROR_STOP=1 -qAt -c "copy (select $2 from public.$1 where $3) to stdout (format binary)" |
        psql "$C" -v ON_ERROR_STOP=1 -q -1 -c "delete from public.$1 where $3" \
            -c "copy public.$1 ($2) from stdin (format binary)"
}

echo "4/7  Données…"
grep 'TABLE DATA public' $T/sommaire | awk '{ print $(NF-1) }' > $T/tables
while read -r t; do
    n_locale=$(locale "select count(*) from public.$t") || arreter "lecture locale en échec"
    n_cible=$(insister cible "select count(*) from public.$t") || exit 1
    if [ "$n_locale" = "$n_cible" ]; then
        [ "$n_locale" = 0 ] && echo "     $t : vide" || echo "     $t : $n_locale lignes, déjà là"
        continue
    fi
    cols=$(locale "select string_agg(quote_ident(column_name), ', ' order by ordinal_position)
                   from information_schema.columns
                   where table_schema = 'public' and table_name = '$t' and is_generated = 'NEVER'")
    a_id=$(locale "select count(*) from information_schema.columns
                   where table_schema = 'public' and table_name = '$t' and column_name = 'id'")
    if [ "$a_id" = 0 ]; then
        insister envoyer "$t" "$cols" "true" || exit 1
        echo "     $t : $n_locale lignes"
        continue
    fi
    # Les paquets partent dans l'ordre des identifiants : tout ce qui précède le plus grand
    # identifiant présent côté cible est complet.
    debut=$(insister cible "select coalesce(max(id), 0) from public.$t") || exit 1
    locale "select id, pg_column_size(x.*) from public.$t x where id > $debut order by id" |
        awk -F'|' -v lim=$PAQUET '
            { if (n > 0 && s + $2 > lim) { print a, b, s; n = 0; s = 0 }
              if (n == 0) a = $1; b = $1; s += $2; n++ }
            END { if (n > 0) print a, b, s }' > $T/paquets
    nb=$(wc -l < $T/paquets); i=0
    while read -r a b s; do
        i=$((i + 1))
        insister envoyer "$t" "$cols" "id between $a and $b" || exit 1
        [ "$nb" -gt 1 ] && echo "     $t : paquet $i/$nb (ids $a à $b, $(( s / 1024 )) Ko)"
    done < $T/paquets
    echo "     $t : $n_locale lignes"
done < $T/tables

echo "5/7  Séquences, index, clés étrangères, déclencheurs, vue matérialisée…"
grep 'SEQUENCE SET' $T/sommaire > $T/sequences
insister pg_restore --no-owner --no-acl --exit-on-error --single-transaction --section=data \
    -L $T/sequences -d "$C" $DUMP || exit 1
# Tout ce qui suit les données part en une transaction : déjà fait si un index de Parcelle existe
# (l'extension PostGIS crée elle-même celui de spatial_ref_sys).
index=$(insister cible "select count(*) from pg_indexes
                        where schemaname = 'public' and tablename <> 'spatial_ref_sys'") || exit 1
if [ "$index" = 0 ]; then
    insister pg_restore --no-owner --no-acl --exit-on-error --single-transaction --section=post-data \
        -L $T/sommaire -d "$C" $DUMP || exit 1
fi

echo "6/7  Contrôles st_isvalid remis (pour les prochaines écritures)…"
remettre_controles() {
    local t nom def sql=""
    while IFS='|' read -r t nom def; do
        sql="$sql alter table public.$t drop constraint if exists $nom; alter table public.$t add constraint $nom $def not valid;"
    done < $T/controles
    [ -z "$sql" ] || cible "set client_min_messages = warning; $sql"
}
insister remettre_controles || exit 1

echo "7/7  Vérification…"
ecarts=0; comparees=0
for t in $(cat $T/tables) $(locale "select matviewname from pg_matviews where schemaname = 'public'"); do
    n_locale=$(locale "select count(*) from public.$t"); n_cible=$(insister cible "select count(*) from public.$t")
    comparees=$((comparees + 1))
    if [ "$n_locale" != "$n_cible" ]; then ecarts=$((ecarts + 1)); echo "     $t : $n_cible en ligne, $n_locale en local  DIFFÉRENT"; fi
done
echo "     lignes : $comparees tables et vues comparées, $ecarts écart(s)"
locale "select f_table_name || ' ' || f_geometry_column from geometry_columns where f_table_schema = 'public'" |
while read -r t g; do
    empreinte="select md5(string_agg(md5(coalesce(st_asbinary($g), '')), '' order by id)) from public.$t"
    [ "$(insister cible "$empreinte")" = "$(locale "$empreinte")" ] && etat="identiques" || etat="DIFFÉRENTES"
    echo "     géométries $t.$g : $etat"
    [ "$etat" = identiques ] || touch $T/ecart_geometrie
done
[ -e $T/ecart_geometrie ] && ecarts=$((ecarts + 1))
echo "     index : $(cible "select count(*) from pg_indexes where schemaname = 'public'") en ligne, $(locale "select count(*) from pg_indexes where schemaname = 'public'") en local"
cible "select '     dernière migration Flyway : V' || version from flyway_schema_history order by installed_rank desc limit 1"
[ $ecarts = 0 ] || arreter "la copie diffère de la base locale (voir ci-dessus)."
insister cible "drop table public.publication_en_cours" || exit 1
echo "Terminé. Redémarrez le service web : il recrée le compte administrateur."
