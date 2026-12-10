package fr.parcelle.accords;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lecture des plats, des styles, des règles et des vins candidats. */
@Repository
public class AccordDao {

    private static final String PLAT = """
            SELECT p.id, p.nom, p.categorie, pp.proteine, pp.cuisson, pp.gras, pp.sucre, pp.intensite, p.region_slug
            FROM plat p JOIN profil_plat pp ON pp.plat_id = p.id
            """;

    private final JdbcClient jdbc;

    public AccordDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ProfilPlat> plats() {
        return jdbc.sql(PLAT + """
                         ORDER BY CASE p.categorie WHEN 'ENTREE' THEN 0 WHEN 'PLAT' THEN 1 WHEN 'FROMAGE' THEN 2 ELSE 3 END,
                                  normaliser(p.nom)
                        """)
                .query(ProfilPlat.class).list();
    }

    public Optional<ProfilPlat> plat(long id) {
        return jdbc.sql(PLAT + " WHERE p.id = :id").param("id", id).query(ProfilPlat.class).optional();
    }

    public List<RegleParametree> reglesActives() {
        return jdbc.sql("""
                        SELECT code, vin_attribut, vin_operateur, vin_valeur, plat_attribut, plat_operateur,
                               plat_valeur, poids, explication
                        FROM regle_accord WHERE active ORDER BY id
                        """)
                .query(RegleParametree.class).list();
    }

    public List<Style> styles() {
        return jdbc.sql("""
                        SELECT s.id, s.libelle, s.cepages, s.couleur, s.sucre, s.acidite, s.tanins, s.corps, s.aromes,
                               COALESCE(parent.slug, z.slug) AS region
                        FROM style_de_vin s
                        LEFT JOIN zone_nav z ON z.slug = s.zone_slug
                        LEFT JOIN zone_nav parent ON parent.id = z.parent_id
                        ORDER BY s.id
                        """)
                .query((rs, n) -> new Style(rs.getLong("id"), rs.getString("libelle"), rs.getString("cepages"), profil(rs)))
                .list();
    }

    /** Les cuvées qui ont un prix courant : ce sont celles qu'on peut conseiller. */
    public List<VinCandidat> vinsDuCatalogue() {
        return vins(null);
    }

    public Optional<VinCandidat> vin(long cuveeId) {
        return vins(cuveeId).stream().findFirst();
    }

    private List<VinCandidat> vins(Long cuveeId) {
        return jdbc.sql("""
                        SELECT c.id, c.nom, c.couleur, d.nom AS domaine, a.id AS appellation_id, a.nom AS appellation,
                               r.prix_min, r.prix_max, r.dernier, pe.style, pe.cepages,
                               pe.sucre, pe.acidite, pe.tanins, pe.corps, pe.aromes,
                               ARRAY(SELECT DISTINCT z.id FROM mv_recherche m JOIN zone_nav z ON z.id = ANY (m.zones) AND z.niveau = 'REGION'
                                     WHERE m.cuvee_id = r.cuvee_id) AS regions,
                               (SELECT min(z.slug) FROM mv_recherche m JOIN zone_nav z ON z.id = ANY (m.zones) AND z.niveau = 'REGION'
                                 WHERE m.cuvee_id = r.cuvee_id) AS region
                        FROM (SELECT cuvee_id, min(prix) AS prix_min, max(prix) AS prix_max, max(annee) AS dernier
                              FROM mv_recherche WHERE prix IS NOT NULL GROUP BY cuvee_id) r
                        JOIN cuvee c ON c.id = r.cuvee_id
                        JOIN domaine d ON d.id = c.domaine_id
                        JOIN appellation a ON a.id = c.appellation_id
                        JOIN v_profil_effectif pe ON pe.cuvee_id = c.id
                        WHERE pe.origine <> 'AUCUN' AND (CAST(:id AS bigint) IS NULL OR c.id = :id)
                        """)
                .param("id", cuveeId)
                .query((rs, n) -> new VinCandidat(rs.getLong("id"), rs.getString("nom"), rs.getString("couleur"),
                        rs.getString("domaine"), rs.getLong("appellation_id"), rs.getString("appellation"),
                        rs.getBigDecimal("prix_min"), rs.getBigDecimal("prix_max"), (Integer) rs.getObject("dernier"),
                        rs.getString("style"), rs.getString("cepages"), profil(rs), longs(rs.getArray("regions"))))
                .list();
    }

    private static ProfilVin profil(ResultSet rs) throws SQLException {
        Array aromes = rs.getArray("aromes");
        return new ProfilVin(rs.getString("couleur"), rs.getInt("sucre"), rs.getInt("acidite"), rs.getInt("tanins"),
                rs.getInt("corps"), aromes == null ? List.of() : Arrays.asList((String[]) aromes.getArray()),
                rs.getString("region"));
    }

    private static Long[] longs(Array a) throws SQLException {
        return a == null ? new Long[0] : (Long[]) a.getArray();
    }
}
