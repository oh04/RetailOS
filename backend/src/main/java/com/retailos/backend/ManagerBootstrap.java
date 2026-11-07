package com.retailos.backend;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(prefix = "retailos.bootstrap-manager", name = "enabled", havingValue = "true")
public class ManagerBootstrap implements ApplicationRunner {
    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final Validator validator;
    private final String email;
    private final String password;
    public ManagerBootstrap(AppUserRepository users, PasswordEncoder encoder, AuditService audit, Validator validator,
            @Value("${retailos.bootstrap-manager.email:}") String email,
            @Value("${retailos.bootstrap-manager.password:}") String password) {
        this.users = users; this.encoder = encoder; this.audit = audit; this.validator = validator;
        this.email = email; this.password = password;
    }
    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        if (!validator.validateValue(RegisterRequest.class, "email", normalized).isEmpty()
                || !validator.validateValue(RegisterRequest.class, "password", password).isEmpty()
                || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new IllegalStateException("Manager bootstrap requires a valid email and a password of 12 characters to 72 UTF-8 bytes");
        var existing = users.findByEmail(normalized);
        if (existing.isPresent()) {
            if (existing.get().getRole() == UserRole.EMPLOYEE)
                throw new IllegalStateException("Bootstrap email already belongs to a non-manager account");
            return;
        }
        var manager = users.saveAndFlush(AppUserEntity.manager(normalized, encoder.encode(password)));
        audit.record("MANAGER_BOOTSTRAPPED", "USER", manager.getId(), "Initial manager account created");
    }
}
