package com.retailos.backend;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.core.Authentication;

@RestController
public class AuthController {

    private final AccountService accountService;

    public AuthController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping("/api/auth/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Ask your boss for an employee ID and activation code");
    }

    @GetMapping("/api/auth/csrf")
    public ResponseEntity<CsrfToken> csrf(CsrfToken token) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(token);
    }

    @GetMapping("/api/auth/me")
    public UserResponse me(Authentication authentication) {
        Optional<UserResponse> response = accountService.findByEmail(authentication.getName());
        if (response.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found");
        }
        return response.get();
    }
}