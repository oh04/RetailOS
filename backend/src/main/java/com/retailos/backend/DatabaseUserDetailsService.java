package com.retailos.backend;

import java.util.Locale;
import java.util.Optional;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final AppUserRepository repository;

    public DatabaseUserDetailsService(AppUserRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        String newEmail = email.strip().toLowerCase(Locale.ROOT);
        Optional<AppUserEntity> entity = newEmail.matches("[0-9]{7}")?repository.findById(Long.parseLong(newEmail)):repository.findByEmail(newEmail);
        if (entity.isEmpty()) {
            throw new UsernameNotFoundException("Account not found");
        }
        AppUserEntity account = entity.get();
        return new AccountPrincipal(account);
    }
}
