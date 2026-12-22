package com.krikbuzz.live.auth;

import com.krikbuzz.live.domain.AppUser;
import com.krikbuzz.live.domain.UserRole;
import com.krikbuzz.live.persistence.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Locale;

@Configuration
@ConditionalOnProperty(name = "security.admin-bootstrap.enabled", havingValue = "true")
public class AdminBootstrapConfiguration {
    @Bean
    ApplicationRunner adminBootstrapRunner(AppUserRepository users, PasswordEncoder encoder,
    @Value("${security.admin-bootstrap.email:}") String email,
            @Value("${security.admin-bootstrap.password:}") String password,
            @Value("${security.admin-bootstrap.name:Krikbuzz Administrator}") String name) {
        return args -> bootstrap(users, encoder, email, password, name);
    }
    void bootstrap(AppUserRepository users, PasswordEncoder encoder, String email, String password, String name) {
        if (email.isBlank() || password.length() < 12) throw new IllegalStateException("Enabled admin bootstrap requires ADMIN_BOOTSTRAP_EMAIL and a password of at least 12 characters");
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        var existing = users.findByEmailNormalized(normalized);
        if (existing.isPresent()) {
            if (existing.get().getRole() != UserRole.ADMIN) throw new IllegalStateException("Bootstrap email already belongs to a non-admin account");
            return;
        }
        users.saveAndFlush(new AppUser(email, encoder.encode(password), name, UserRole.ADMIN));
    }
}
