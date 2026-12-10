package fr.parcelle.accords;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Avis des visiteurs : un par navigateur (jeton anonyme) et par couple plat-cuvée. */
@Repository
public class AvisDao {

    /** Combien de visiteurs approuvent un accord, combien ne l'approuvent pas. */
    public record Bilan(int pour, int contre) {
        public static final Bilan AUCUN = new Bilan(0, 0);

        public int total() {
            return pour + contre;
        }
    }

    private final JdbcClient jdbc;

    public AvisDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Donne, change ou retire (note = 0) l'avis d'un votant. */
    public void enregistrer(long plat, long cuvee, UUID votant, int note) {
        if (note == 0) {
            jdbc.sql("DELETE FROM avis_accord WHERE plat_id = :plat AND cuvee_id = :cuvee AND votant = :votant")
                    .param("plat", plat).param("cuvee", cuvee).param("votant", votant).update();
            return;
        }
        jdbc.sql("""
                        INSERT INTO avis_accord (plat_id, cuvee_id, votant, note) VALUES (:plat, :cuvee, :votant, :note)
                        ON CONFLICT (plat_id, cuvee_id, votant) WHERE votant IS NOT NULL
                        DO UPDATE SET note = EXCLUDED.note, cree_le = now()
                        """)
                .param("plat", plat).param("cuvee", cuvee).param("votant", votant).param("note", note).update();
    }

    public Map<Long, Bilan> bilans(long plat) {
        Map<Long, Bilan> bilans = new HashMap<>();
        jdbc.sql("""
                        SELECT cuvee_id, count(*) FILTER (WHERE note = 1) AS pour, count(*) FILTER (WHERE note = -1) AS contre
                        FROM avis_accord WHERE plat_id = :plat GROUP BY cuvee_id
                        """)
                .param("plat", plat)
                .query(rs -> {
                    bilans.put(rs.getLong("cuvee_id"), new Bilan(rs.getInt("pour"), rs.getInt("contre")));
                });
        return bilans;
    }

    public Bilan bilan(long plat, long cuvee) {
        return bilans(plat).getOrDefault(cuvee, Bilan.AUCUN);
    }

    /** Les avis déjà donnés par ce votant sur ce plat : cuvée → note. */
    public Map<Long, Integer> avisDuVotant(long plat, UUID votant) {
        Map<Long, Integer> avis = new HashMap<>();
        if (votant == null) return avis;
        jdbc.sql("SELECT cuvee_id, note FROM avis_accord WHERE plat_id = :plat AND votant = :votant")
                .param("plat", plat).param("votant", votant)
                .query(rs -> {
                    avis.put(rs.getLong("cuvee_id"), rs.getInt("note"));
                });
        return avis;
    }

    public boolean cuveeExiste(long cuvee) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM cuvee WHERE id = :id)").param("id", cuvee).query(Boolean.class).single();
    }
}
