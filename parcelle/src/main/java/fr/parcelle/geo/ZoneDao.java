package fr.parcelle.geo;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Accès JDBC à l'arbre de navigation de la carte (table zone_nav).
 * Le GeoJSON est construit directement par PostgreSQL : Java ne fait que le transmettre.
 */
@Repository
public class ZoneDao {

    private static final String COLONNES_ZONE = """
            z.id, z.parent_id, z.niveau, z.libelle, z.slug, z.appellation_id, z.terroir_id,
            EXISTS (SELECT 1 FROM zone_nav e WHERE e.parent_id = z.id) AS a_enfants
            """;

    /** Construit une FeatureCollection (avec son emprise « bbox ») à partir des zones filtrées. */
    private static final String GEOJSON = """
            WITH z AS (
                SELECT z.id, z.libelle, z.niveau, z.ordre, z.geom_simple,
                       row_number() OVER (ORDER BY z.ordre, z.id) AS rang,
                       EXISTS (SELECT 1 FROM zone_nav e WHERE e.parent_id = z.id) AS a_enfants
                FROM zone_nav z
                WHERE %s
            )
            SELECT json_build_object(
                'type', 'FeatureCollection',
                'bbox', (SELECT json_build_array(ST_XMin(b.e), ST_YMin(b.e), ST_XMax(b.e), ST_YMax(b.e))
                         FROM (SELECT ST_Extent(geom_simple) AS e FROM z) b),
                'features', COALESCE((
                    SELECT json_agg(json_build_object(
                               'type', 'Feature',
                               'id', id,
                               'geometry', ST_AsGeoJSON(geom_simple, 5)::json,
                               'properties', json_build_object(
                                   'id', id, 'libelle', libelle, 'niveau', niveau, 'aEnfants', a_enfants, 'rang', rang)
                           ) ORDER BY ordre)
                    FROM z), '[]'::json)
            )::text
            """;

    private final JdbcClient jdbc;

    public ZoneDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Zone> trouver(long id) {
        return jdbc.sql("SELECT " + COLONNES_ZONE + " FROM zone_nav z WHERE z.id = :id")
                .param("id", id)
                .query(Zone.class)
                .optional();
    }

    public List<Zone> racines() {
        return jdbc.sql("SELECT " + COLONNES_ZONE + " FROM zone_nav z WHERE z.parent_id IS NULL ORDER BY z.ordre")
                .query(Zone.class)
                .list();
    }

    public List<Zone> enfants(long id) {
        return jdbc.sql("SELECT " + COLONNES_ZONE + " FROM zone_nav z WHERE z.parent_id = :id ORDER BY z.ordre, z.libelle")
                .param("id", id)
                .query(Zone.class)
                .list();
    }

    /** De la région jusqu'à la zone demandée (requête récursive qui remonte l'arbre). */
    public List<Zone> filAriane(long id) {
        return jdbc.sql("""
                        WITH RECURSIVE f AS (
                            SELECT id, parent_id, 0 AS profondeur FROM zone_nav WHERE id = :id
                            UNION ALL
                            SELECT z.id, z.parent_id, f.profondeur + 1
                            FROM zone_nav z JOIN f ON z.id = f.parent_id
                        )
                        SELECT %s
                        FROM f JOIN zone_nav z ON z.id = f.id
                        ORDER BY f.profondeur DESC
                        """.formatted(COLONNES_ZONE))
                .param("id", id)
                .query(Zone.class)
                .list();
    }

    /**
     * Zone où situer une appellation sur la carte : celle qui la dessine,
     * sinon celle à laquelle elle est rattachée (premier cru → sa commune, régionale → sa région).
     */
    public Optional<Long> zoneDeLAppellation(long appellationId) {
        return jdbc.sql("""
                        SELECT id FROM (
                            SELECT id, 0 AS priorite FROM zone_nav WHERE appellation_id = :id
                            UNION ALL
                            SELECT zone_id, 1 FROM zone_appellation WHERE appellation_id = :id
                        ) z
                        ORDER BY priorite, id
                        LIMIT 1
                        """)
                .param("id", appellationId)
                .query(Long.class)
                .optional();
    }

    /** Zone d'une parcelle : son lieu-dit, sinon l'appellation la plus précise qui la couvre. */
    public Optional<Long> zoneDeLaParcelle(long parcelleId) {
        return jdbc.sql("""
                        SELECT z.id
                        FROM parcelle p
                        JOIN zone_nav z ON z.terroir_id = p.terroir_id
                        WHERE p.id = :id
                        UNION ALL
                        (SELECT z.id
                         FROM parcelle_appellation pa
                         JOIN appellation a ON a.id = pa.appellation_id
                         JOIN zone_nav z ON z.appellation_id = a.id
                         WHERE pa.parcelle_id = :id
                         ORDER BY ST_Area(a.aire))
                        LIMIT 1
                        """)
                .param("id", parcelleId)
                .query(Long.class)
                .optional();
    }

    public ChiffresFrance chiffresFrance() {
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM zone_nav WHERE parent_id IS NULL) AS regions,
                               (SELECT count(*) FROM appellation)                    AS appellations,
                               (SELECT count(*) FROM parcelle)                       AS parcelles
                        """)
                .query(ChiffresFrance.class)
                .single();
    }

    public String geoJsonRacines() {
        return jdbc.sql(GEOJSON.formatted("z.parent_id IS NULL"))
                .query(String.class)
                .single();
    }

    /** Les sous-zones d'une zone ; si elle n'en a pas, la zone elle-même. */
    public String geoJsonCarte(long id) {
        return jdbc.sql(GEOJSON.formatted("""
                        z.parent_id = :id
                        OR (z.id = :id AND NOT EXISTS (SELECT 1 FROM zone_nav c WHERE c.parent_id = :id))
                        """))
                .param("id", id)
                .query(String.class)
                .single();
    }
}
