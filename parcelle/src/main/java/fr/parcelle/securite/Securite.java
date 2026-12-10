package fr.parcelle.securite;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;

/**
 * Qui peut faire quoi.
 *
 * - La consultation (carte, fiches, recherche, API GeoJSON) reste publique et sans session.
 * - /admin/** est réservé au rôle ADMIN ; la connexion se fait par formulaire (/connexion).
 * - CSRF actif : les formulaires Thymeleaf reçoivent le jeton, les requêtes HTMX l'envoient en en-tête.
 * - Seule écriture publique : l'avis anonyme sur un accord (POST /accords/plats/{id}/avis).
 */
@Configuration
public class Securite {

    private static final String AVIS = "/accords/plats/{id}/avis";

    @Bean
    SecurityFilterChain filtres(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(regles -> regles
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/**").permitAll()
                .requestMatchers("/connexion", "/deconnexion").permitAll()
                .requestMatchers(HttpMethod.POST, AVIS).permitAll()
                .anyRequest().denyAll())
            // Avis anonymes sur un accord : sans compte, un jeton CSRF n'apporterait rien
            // (n'importe qui peut voter) et créerait une session pour chaque visiteur des pages publiques.
            .csrf(csrf -> csrf.ignoringRequestMatchers(AVIS))
            .formLogin(formulaire -> formulaire
                .loginPage("/connexion")
                .usernameParameter("email")
                .passwordParameter("motDePasse")
                .defaultSuccessUrl("/admin", false)
                .failureUrl("/connexion?erreur"))
            .logout(sortie -> sortie
                .logoutUrl("/deconnexion")
                .logoutSuccessUrl("/connexion?deconnecte"))
            // Pas de « no-store » global : il annulerait le cache d'un an des CSS et JS versionnés.
            // Les pages d'administration le posent elles-mêmes (AdminController).
            .headers(entetes -> entetes.cacheControl(cache -> cache.disable()))
            // après connexion, retour à la page demandée sans « ?continue » dans l'adresse
            .requestCache(cache -> cache.requestCache(sansParametre()))
            // la connexion échangée contre une nouvelle session (fixation de session)
            .sessionManagement(session -> session.sessionFixation(f -> f.changeSessionId()));
        return http.build();
    }

    private static HttpSessionRequestCache sansParametre() {
        HttpSessionRequestCache cache = new HttpSessionRequestCache();
        cache.setMatchingRequestParameterName(null);
        return cache;
    }

    /** BCrypt, avec le préfixe {bcrypt} : on pourra changer d'algorithme sans invalider les comptes. */
    @Bean
    PasswordEncoder encodeur() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
