package com.retailos.backend;

import java.util.Optional;

import org.springframework.stereotype.Service;

@Service
public class AccountService {

    private final AppUserRepository repository;

    public AccountService(AppUserRepository repository) {
        this.repository = repository;
    }

    public Optional<UserResponse> findByEmail(String email) {
        Optional<AppUserEntity> result = repository.findByEmail(email);
        if (result.isEmpty() || !result.get().isActive()) {
            return Optional.empty();
        }
        AppUserEntity account = result.get();
        UserResponse response = UserResponse.from(account);
        return Optional.of(response);
    }
}
