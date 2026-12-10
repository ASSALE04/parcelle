package fr.parcelle.parcelle;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Accès JDBC aux parcelles cadastrales.
 */
@Repository
public class ParcelleDao {

    /** Parcelles filtrées, en GeoJSON ; « exploitee » permet de les colorer sur la carte. */
    private static final String GEOJSON = """
            WITH p AS (
                SELECT p.id, p.ref_cadastre, p.geom,
                       EXISTS (SELECT 1 FROM exploitation e
                               WHERE e.parcelle_id = p.id AND (e.jusqua IS NULL OR e.jusqua > current_date)) AS exploitee
                FROM parcelle p
                WHERE %s
            )
            SELECT json_build_object(
                'type', 'FeatureCollection',
                'features', COALESCE(json_agg(json_build_object(
                    'type', 'Feature',
                    'id', id,
                    'geometry', ST_AsGeoJSON(geom, 6)::json,
                    'properties', json_build_object('id', id, 'exploitee', exploitee)
                )), '[]'::json)
            )::text
            FROM p
            """;

    private final JdbcClient jdbc;

    public ParcelleDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public String geoJsonDeLAppellation(long appellationId) {
        return jdbc.sql(GEOJSON.formatted(
                        "EXISTS (SELECT 1 FROM parcelle_appellation pa WHERE pa.parcelle_id = p.id AND pa.appellation_id = :id)"))
                .param("id", appellationId)
                .query(String.class)
                .single();
    }

    public String geoJsonDuTerroir(long terroirId) {
        return jdbc.sql(GEOJSON.formatted("p.terroir_id = :id"))
                .param("id", terroirId)
                .query(String.class)
                .single();
    }

    /** Vrai si la zone (appellation ou terroir) contient des parcelles détaillées. */
    /** Nombre de parcelles cadastrales d'un lieu-dit, sinon d'une appellation (0 hors communes détaillées). */
    public long compter(Long appellationId, Long terroirId) {
        if (terroirId != null) {
            return jdbc.sql("SELECT count(*) FROM parcelle WHERE terroir_id = :id")
                    .param("id", terroirId).query(Long.class).single();
        }
        if (appellationId != null) {
            return jdbc.sql("SELECT count(*) FROM parcelle_appellation WHERE appellation_id = :id")
                    .param("id", appellationId).query(Long.class).single();
        }
        return 0;
    }

    public Optional<FicheParcelle> fiche(long id) {
        return jdbc.sql("""
                        SELECT p.id, p.ref_cadastre, p.surface_ha, t.nom AS terroir, t.commune,
                               NULL AS appellations, NULL AS exploitants, NULL AS cuvees
                        FROM parcelle p
                        LEFT JOIN terroir t ON t.id = p.terroir_id
                        WHERE p.id = :id
                        """)
                .param("id", id)
                .query(FicheParcelle.class)
                .optional()
                .map(f -> f.avec(
                        jdbc.sql("""
                                        SELECT a.id, a.nom, a.type
                                        FROM parcelle_appellation pa JOIN appellation a ON a.id = pa.appellation_id
                                        WHERE pa.parcelle_id = :id
                                        ORDER BY CASE a.type WHEN 'GRAND_CRU' THEN 0 WHEN 'PREMIER_CRU' THEN 1
                                                 WHEN 'COMMUNALE' THEN 2 WHEN 'SOUS_REGIONALE' THEN 3 ELSE 4 END, a.nom
                                        """)
                                .param("id", id).query(FicheParcelle.AppellationDeParcelle.class).list(),
                        jdbc.sql("""
                                        SELECT d.id AS domaine_id, d.nom, d.adresse, d.code_postal, d.commune,
                                               e.surface_ha, e.depuis
                                        FROM exploitation e JOIN domaine d ON d.id = e.domaine_id
                                        WHERE e.parcelle_id = :id AND (e.jusqua IS NULL OR e.jusqua > current_date)
                                        ORDER BY d.nom
                                        """)
                                .param("id", id).query(FicheParcelle.Exploitant.class).list(),
                        jdbc.sql("""
                                        SELECT c.id AS cuvee_id, c.nom, d.nom AS domaine_nom, c.couleur, cc.part_pct,
                                               min(r.prix) AS prix_min, max(r.prix) AS prix_max,
                                               max(r.annee) AS dernier_millesime
                                        FROM composition_cuvee cc
                                        JOIN cuvee c ON c.id = cc.cuvee_id
                                        JOIN domaine d ON d.id = c.domaine_id
                                        LEFT JOIN mv_recherche r ON r.cuvee_id = c.id
                                        WHERE cc.parcelle_id = :id
                                        GROUP BY c.id, c.nom, d.nom, c.couleur, cc.part_pct
                                        ORDER BY c.nom
                                        """)
                                .param("id", id).query(FicheParcelle.CuveeDeParcelle.class).list()));
    }
}
