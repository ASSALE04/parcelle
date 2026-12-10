package fr.parcelle.admin;

import java.math.BigDecimal;
import java.time.Year;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Les modifications du catalogue, avec leurs règles. Chaque méthode est une transaction ;
 * la vue de recherche est recalculée une fois la transaction validée (jamais sur un état annulé).
 */
@Service
@Transactional
public class Administration {

    private static final BigDecimal CENT = BigDecimal.valueOf(100);

    private final AdminDao dao;

    public Administration(AdminDao dao) {
        this.dao = dao;
    }

    // ------------------------------------------------------------------ domaines

    /** @return l'identifiant du domaine (créé ou modifié) */
    public long enregistrerDomaine(FormulaireDomaine f) {
        if (f.estNouveau()) {
            return dao.creerDomaine(f, slugLibre(f.nom()));
        }
        if (!dao.modifierDomaine(f)) throw new ConflitDeModification();
        rafraichirApresValidation();   // le nom du domaine figure dans les résultats de recherche
        return f.id();
    }

    public void supprimerDomaine(long id) {
        long cuvees = dao.nombreDeCuvees(id);
        if (cuvees > 0) {
            throw new RegleMetier(null, "Ce domaine a encore " + cuvees + (cuvees > 1 ? " cuvées" : " cuvée")
                    + " : supprimez-les d'abord. Ses parcelles, elles, seront libérées.");
        }
        dao.supprimerDomaine(id);
    }

    private String slugLibre(String nom) {
        String base = dao.slugDe(nom);
        if (base.isEmpty()) base = "domaine";
        String slug = base;
        for (int n = 2; dao.slugPris(slug); n++) slug = base + "-" + n;
        return slug;
    }

    // ------------------------------------------------------------------ cuvées

    public long enregistrerCuvee(FormulaireCuvee f) {
        long appellationId = dao.appellationNommee(f.appellation())
                .orElseThrow(() -> new RegleMetier("appellation", "Appellation inconnue : choisissez-la dans la liste proposée"));
        try {
            long id;
            if (f.estNouvelle()) {
                id = dao.creerCuvee(f, appellationId);
            } else {
                if (!dao.modifierCuvee(f, appellationId)) throw new ConflitDeModification();
                id = f.id();
            }
            rafraichirApresValidation();
            return id;
        } catch (DuplicateKeyException e) {
            throw new RegleMetier("nom", "Ce domaine a déjà une cuvée de ce nom");
        }
    }

    public void supprimerCuvee(long id) {
        dao.supprimerCuvee(id);   // millésimes, prix et assemblage partent avec elle (ON DELETE CASCADE)
        rafraichirApresValidation();
    }

    // ------------------------------------------------------------------ millésimes et prix

    public void enregistrerPrix(long cuveeId, FormulairePrix f) {
        if (f.annee() > Year.now().getValue() + 1) {
            throw new RegleMetier("annee", "Un millésime ne peut pas être postérieur à " + (Year.now().getValue() + 1));
        }
        dao.enregistrerPrix(cuveeId, f.annee(), f.prix());
        rafraichirApresValidation();
    }

    public void supprimerMillesime(long cuveeId, long millesimeId) {
        if (dao.supprimerMillesime(cuveeId, millesimeId) > 0) rafraichirApresValidation();
    }

    // ------------------------------------------------------------------ exploitations

    /** Un clic sur une parcelle : le domaine commence à l'exploiter, ou cesse. @return vrai si ajoutée */
    public boolean basculerExploitation(long domaineId, long parcelleId) {
        if (!dao.parcelleExiste(parcelleId)) throw new RegleMetier(null, "Parcelle inconnue");
        if (dao.exploiteAujourdhui(domaineId, parcelleId)) {
            dao.terminerExploitation(domaineId, parcelleId);
            return false;
        }
        dao.commencerExploitation(domaineId, parcelleId);
        return true;
    }

    public void terminerExploitation(long domaineId, long parcelleId) {
        dao.terminerExploitation(domaineId, parcelleId);
    }

    // ------------------------------------------------------------------ assemblage

    public void enregistrerPart(long cuveeId, FormulairePart f) {
        BigDecimal total = dao.totalDesParts(cuveeId, f.parcelleId()).add(f.partPct());
        if (total.compareTo(CENT) > 0) {
            throw new RegleMetier("partPct", "L'assemblage dépasserait 100 % (" + total.stripTrailingZeros().toPlainString()
                    + " %). Il reste " + CENT.subtract(total.subtract(f.partPct())).stripTrailingZeros().toPlainString() + " %.");
        }
        dao.enregistrerPart(cuveeId, f.parcelleId(), f.partPct());
        rafraichirApresValidation();   // les parcelles d'une cuvée la placent aussi sur la carte de recherche
    }

    public void retirerPart(long cuveeId, long parcelleId) {
        dao.retirerPart(cuveeId, parcelleId);
        rafraichirApresValidation();
    }

    // ------------------------------------------------------------------

    private void rafraichirApresValidation() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            dao.rafraichirLaRecherche();
            return;
        }
        // une seule fois par transaction, même si plusieurs écritures l'ont demandé
        boolean dejaPrevu = TransactionSynchronizationManager.getSynchronizations().stream()
                .anyMatch(RafraichirLaRecherche.class::isInstance);
        if (!dejaPrevu) TransactionSynchronizationManager.registerSynchronization(new RafraichirLaRecherche(dao));
    }

    private record RafraichirLaRecherche(AdminDao dao) implements TransactionSynchronization {
        @Override
        public void afterCommit() {
            dao.rafraichirLaRecherche();
        }
    }

    // ------------------------------------------------------------------ règles d'accord

    /** Le sommelier relit les règles à chaque conseil : la modification vaut dès l'enregistrement. */
    public void modifierRegle(FormulaireRegle f) {
        if (!dao.modifierRegle(f)) throw new ConflitDeModification();
    }
}
