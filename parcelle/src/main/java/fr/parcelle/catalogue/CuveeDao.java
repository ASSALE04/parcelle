package fr.parcelle.catalogue;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Accès JDBC aux cuvées.
 * Les listes passent par la vue matérialisée mv_recherche : une seule requête indexée,
 * quel que soit le niveau de la zone (région, sous-région, appellation…).
 */
@Repository
public class CuveeDao {

    private final JdbcClient jdbc;

    public CuveeDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Cuvées situées dans une zone de la carte ou dans l'une de ses sous-zones. */
    public List<CuveeResume> dansLaZone(long zoneId) {
        return jdbc.sql("""
                        SELECT cuvee_id, cuvee_nom, domaine_nom, appellation_nom, couleur,
                               min(prix) AS prix_min, max(prix) AS prix_max, count(*) AS nb_millesimes
                        FROM mv_recherche
                        WHERE zones && ARRAY[CAST(:zone AS bigint)]
                        GROUP BY cuvee_id, cuvee_nom, domaine_nom, appellation_nom, couleur
                        ORDER BY appellation_nom, domaine_nom, cuvee_nom
                        """)
                .param("zone", zoneId)
                .query(CuveeResume.class)
                .list();
    }

    public Optional<FicheCuvee> fiche(long id) {
        return jdbc.sql("""
                        SELECT c.id, c.nom, c.couleur, c.description,
                               d.id AS domaine_id, d.nom AS domaine_nom, d.adresse, d.code_postal, d.commune,
                               a.id AS appellation_id, a.nom AS appellation_nom, a.type AS appellation_type,
                               NULL AS millesimes
                        FROM cuvee c
                        JOIN domaine d ON d.id = c.domaine_id
                        JOIN appellation a ON a.id = c.appellation_id
                        WHERE c.id = :id
                        """)
                .param("id", id)
                .query(FicheCuvee.class)
                .optional()
                .map(f -> f.avecMillesimes(millesimes(id)));
    }

    private List<FicheCuvee.PrixMillesime> millesimes(long cuveeId) {
        return jdbc.sql("""
                        SELECT m.annee, p.prix, p.source, p.observe_le
                        FROM millesime m
                        LEFT JOIN v_prix_courant p ON p.millesime_id = m.id
                        WHERE m.cuvee_id = :id
                        ORDER BY m.annee DESC
                        """)
                .param("id", cuveeId)
                .query(FicheCuvee.PrixMillesime.class)
                .list();
    }
}
