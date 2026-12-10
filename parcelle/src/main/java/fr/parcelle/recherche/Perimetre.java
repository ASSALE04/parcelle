package fr.parcelle.recherche;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import fr.parcelle.geo.Zone;
import fr.parcelle.geo.ZoneDao;

/**
 * Le périmètre de requête construit à la souris (énoncé 5.1) : un ensemble de zones de la carte.
 * Un clic sur une zone la bascule, avec une règle d'affinage pour que l'ensemble reste sans doublon :
 * <ul>
 *   <li>zone déjà choisie → elle est retirée ;</li>
 *   <li>zone située DANS une zone choisie → on restreint : la zone englobante est remplacée par celle-ci ;</li>
 *   <li>zone qui CONTIENT des zones choisies → elle les remplace (elles y sont déjà incluses) ;</li>
 *   <li>sinon → elle est ajoutée.</li>
 * </ul>
 */
@Component
public class Perimetre {

    private final ZoneDao zones;

    public Perimetre(ZoneDao zones) {
        this.zones = zones;
    }

    public List<Long> basculer(List<Long> choisies, long id) {
        if (choisies.contains(id)) {
            return choisies.stream().filter(z -> z != id).toList();
        }
        Set<Long> ancetres = ancetres(id);
        List<Long> resultat = new ArrayList<>();
        for (long z : choisies) {
            boolean englobeLaZone = ancetres.contains(z);
            boolean estDansLaZone = ancetres(z).contains(id);
            if (!englobeLaZone && !estDansLaZone) {
                resultat.add(z);
            }
        }
        resultat.add(id);
        return resultat;
    }

    /** Vrai si la zone (ou l'une de celles qui la contiennent) fait partie du périmètre. */
    public boolean couvre(List<Long> choisies, long id) {
        return ancetres(id).stream().anyMatch(choisies::contains) || choisies.contains(id);
    }

    /** Les zones choisies, dans l'ordre, pour les afficher. Les identifiants inconnus sont ignorés. */
    public List<Zone> zonesChoisies(List<Long> choisies) {
        return choisies.stream().map(zones::trouver).flatMap(java.util.Optional::stream).toList();
    }

    /** La zone et toutes celles qui la contiennent. */
    private Set<Long> ancetres(long id) {
        return zones.filAriane(id).stream().map(Zone::id).filter(z -> z != id).collect(Collectors.toSet());
    }
}
