package fr.parcelle.securite;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Les comptes sont dans la table utilisateur ; l'email s'y compare sans tenir compte des majuscules. */
@Service
public class Comptes implements UserDetailsService {

    private final JdbcClient jdbc;

    public Comptes(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return jdbc.sql("""
                        SELECT email, mot_de_passe_hash, role, actif
                        FROM utilisateur WHERE lower(email) = lower(:email)
                        """)
                .param("email", email == null ? "" : email.trim())
                .query((rs, n) -> User.withUsername(rs.getString("email"))
                        .password(rs.getString("mot_de_passe_hash"))
                        .authorities(List.of(new SimpleGrantedAuthority("ROLE_" + rs.getString("role"))))
                        .disabled(!rs.getBoolean("actif"))
                        .build())
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Compte inconnu"));
    }

    public long nombreDAdministrateurs() {
        return jdbc.sql("SELECT count(*) FROM utilisateur WHERE role = 'ADMIN' AND actif")
                .query(Long.class).single();
    }

    public void creerAdministrateur(String email, String empreinte) {
        jdbc.sql("INSERT INTO utilisateur (email, mot_de_passe_hash, role) VALUES (:email, :empreinte, 'ADMIN')")
                .param("email", email)
                .param("empreinte", empreinte)
                .update();
    }
}
