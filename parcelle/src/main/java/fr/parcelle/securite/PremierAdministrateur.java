package fr.parcelle.securite;

import java.security.SecureRandom;
import java.util.Base64;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Au premier démarrage, la base n'a aucun administrateur : on en crée un.
 *
 * Le mot de passe vient de PARCELLE_ADMIN_MOT_DE_PASSE s'il est défini ; sinon il est tiré au hasard
 * et écrit une seule fois dans le journal de démarrage. Aucun mot de passe n'est écrit dans le dépôt.
 */
@Component
class PremierAdministrateur implements ApplicationRunner {

    private static final Logger JOURNAL = LoggerFactory.getLogger(PremierAdministrateur.class);

    private final Comptes comptes;
    private final PasswordEncoder encodeur;
    private final String email;
    private final String motDePasse;

    PremierAdministrateur(Comptes comptes, PasswordEncoder encodeur,
                          @Value("${parcelle.admin.email:admin@parcelle.local}") String email,
                          @Value("${parcelle.admin.mot-de-passe:}") String motDePasse) {
        this.comptes = comptes;
        this.encodeur = encodeur;
        this.email = email;
        this.motDePasse = motDePasse;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        if (comptes.nombreDAdministrateurs() > 0) return;
        boolean tire = motDePasse.isBlank();
        String secret = tire ? auHasard() : motDePasse;
        comptes.creerAdministrateur(email, encodeur.encode(secret));
        if (tire) {
            JOURNAL.warn("""

                    ── Premier démarrage : compte administrateur créé ──
                       email        : {}
                       mot de passe : {}
                    Notez-le maintenant : il ne sera plus affiché.
                    """, email, secret);
        } else {
            JOURNAL.info("Compte administrateur {} créé (mot de passe : PARCELLE_ADMIN_MOT_DE_PASSE)", email);
        }
    }

    private static String auHasard() {
        byte[] octets = new byte[15];
        new SecureRandom().nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }
}
