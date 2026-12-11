package fr.parcelle.recherche;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Recherche multicritère sur la vue matérialisée mv_recherche.
 * La requête ne contient que les conditions des critères remplis, toujours sous forme de paramètres :
 * aucune saisie de l'utilisateur n'est concaténée au SQL. Chaque condition s'appuie sur un index
 * (trigrammes pour le texte, GIN pour le périmètre, B-tree pour le prix et le millésime).
 */
@Repository
public class RechercheDao {

    private final JdbcClient jdbc;

    public RechercheDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Resultats chercher(Criteres c) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();

        if (c.texte() != null) {
            // chaque mot doit apparaître (sans accents ni majuscules) : « vougeot berelier » trouve la bonne cuvée
            String[] mots = c.texte().split("\\s+");
            for (int i = 0; i < mots.length && i < 6; i++) {
                conditions.add("texte LIKE '%' || normaliser(:mot" + i + ") || '%'");
                params.put("mot" + i, mots[i]);
            }
        }
        if (c.annee() != null) {
            conditions.add("annee = :annee");
            params.put("annee", c.annee());
        }
        if (c.prixMin() != null) {
            conditions.add("prix >= :prixMin");
            params.put("prixMin", c.prixMin());
        }
        if (c.prixMax() != null) {
            conditions.add("prix <= :prixMax");
            params.put("prixMax", c.prixMax());
        }
        if (c.couleur() != null) {
            conditions.add("couleur IN (:couleurs)");
            params.put("couleurs", c.couleurs());
        }
        if (!c.zones().isEmpty()) {
            // le périmètre : un vin y est s'il appartient à l'une des zones choisies (ou à l'une de leurs sous-zones)
            conditions.add("zones && CAST(:zones AS bigint[])");
            params.put("zones", c.zones().toArray(Long[]::new));
        }
        String where = conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions);

        String ordre = switch (c.tri()) {
            case PRIX_CROISSANT -> "prix ASC NULLS LAST, cuvee_nom, annee DESC";
            case PRIX_DECROISSANT -> "prix DESC NULLS LAST, cuvee_nom, annee DESC";
            case MILLESIME_RECENT -> "annee DESC, prix ASC NULLS LAST, cuvee_nom";
            case NOM -> "cuvee_nom, domaine_nom, annee DESC";
        };

        List<Resultat> lignes = jdbc.sql("""
                        SELECT millesime_id, annee, cuvee_id, cuvee_nom, couleur, domaine_nom, appellation_nom, prix
                        FROM mv_recherche
                        %s
                        ORDER BY %s
                        LIMIT :nombre
                        """.formatted(where, ordre))
                .params(params)
                .param("nombre", c.nombre())
                .query(Resultat.class)
                .list();

        long total = jdbc.sql("SELECT count(*) FROM mv_recherche " + where)
                .params(params)
                .query(Long.class)
                .single();
        return new Resultats(lignes, total);
    }

    /** Les millésimes présents dans la base, du plus récent au plus ancien. */
    public List<Integer> millesimes() {
        return jdbc.sql("SELECT DISTINCT annee FROM mv_recherche ORDER BY annee DESC").query(Integer.class).list();
    }

    /** Les appellations qui ont au moins un vin : suggestions du champ de recherche. */
    public List<String> appellations() {
        return jdbc.sql("SELECT DISTINCT appellation_nom FROM mv_recherche ORDER BY appellation_nom")
                .query(String.class).list();
    }
}
