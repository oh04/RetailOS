package com.retailos.backend;

import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import jakarta.transaction.Transactional;

@Service
public class RegistrationService {

    private final AppUserRepository repository;
    private final PasswordEncoder encoder;
    private final AuditService audit;

    public RegistrationService(AppUserRepository repository, PasswordEncoder encoder, AuditService audit) {
        this.repository = repository;
        this.encoder = encoder;
        this.audit = audit;
    }

    @Transactional
    public UserResponse register(String email, String password, String displayName, String phone, java.time.LocalDate birthday) {
        if(birthday==null||birthday.isBefore(java.time.LocalDate.of(1900,1,1))||!birthday.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("America/Los_Angeles"))))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"Choose a birthday between 1900 and yesterday");
        String newEmail = email.strip().toLowerCase(Locale.ROOT);
        String newPasswordHash = encoder.encode(password);
        AppUserEntity entity = new AppUserEntity(newEmail, newPasswordHash);
        entity.setBirthday(birthday);
        entity.updateSettings(displayName.strip(), PhoneNumbers.format(phone), "SYSTEM", 100, 20);
        AppUserEntity saved = repository.saveAndFlush(entity);
        audit.record("ACCOUNT_REGISTERED", "USER", saved.getId(), "Employee account registered");
        return new UserResponse(saved.getId(), saved.getEmail(), saved.getRole());
    }
}
