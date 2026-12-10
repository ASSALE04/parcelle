package fr.parcelle.geo;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Contours administratifs affichés sous les vignobles, pour situer la France. */
@Repository
public class FondCarteDao {

    private final JdbcClient jdbc;

    public FondCarteDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public String geoJson() {
        return jdbc.sql("""
                SELECT json_build_object(
                    'type', 'FeatureCollection',
                    'features', COALESCE(json_agg(json_build_object(
                        'type', 'Feature',
                        'properties', json_build_object('nom', nom),
                        'geometry', ST_AsGeoJSON(geom, 4)::json)), '[]'::json))::text
                FROM fond_carte
                """).query(String.class).single();
    }
}
