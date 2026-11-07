package com.retailos.backend;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class SettingsController {
    private final AppUserRepository users;
    private final CurrentActor actor;
    public SettingsController(AppUserRepository users, CurrentActor actor) { this.users = users; this.actor = actor; }
    public record Settings(String email, String displayName, String phone, String theme, int textScale, int pageSize, java.time.LocalDate birthday) {}
    public record Change(@NotNull @Size(max=100) String displayName, @NotBlank @Size(max=40) @Pattern(regexp = PhoneNumbers.PATTERN, message = "Phone number must contain exactly 10 digits") String phone,
                         @NotNull @Pattern(regexp="LIGHT|DARK|SYSTEM") String theme,
                         @NotNull @Min(80) @Max(150) Integer textScale, @NotNull Integer pageSize, @NotNull @Past java.time.LocalDate birthday) { public Change { if (phone != null) phone = phone.strip(); } }
    private AppUserEntity account() {
        return users.findByEmail(actor.email()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
    private Settings response(AppUserEntity user) {
        return new Settings(user.getEmail(), user.getDisplayName(), user.getPhone(), user.getTheme(), user.getTextScale(), user.getPageSize(), user.getBirthday());
    }
    @GetMapping("/api/account/settings") public Settings get() { return response(account()); }
    @PutMapping("/api/account/settings") @Transactional public Settings save(@Valid @RequestBody Change request) {
        if (!java.util.Set.of(5,10,20,50,100).contains(request.pageSize()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose 5, 10, 20, 50, or 100 items per page");
        if(request.birthday().isBefore(java.time.LocalDate.of(1900,1,1)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a birthday from 1900 onward");
        var user = account();
        user.setBirthday(request.birthday());
        user.updateSettings(request.displayName().strip(), PhoneNumbers.format(request.phone()), request.theme(), request.textScale(), request.pageSize());
        return response(user);
    }
}
