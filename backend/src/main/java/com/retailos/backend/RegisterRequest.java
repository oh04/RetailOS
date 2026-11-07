package com.retailos.backend;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(@NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 12, max = 72) String password,
        @NotBlank @Size(max = 100) String displayName,
        @NotBlank @Size(max = 40)
        @jakarta.validation.constraints.Pattern(regexp = PhoneNumbers.PATTERN, message = "Phone number must contain exactly 10 digits") String phone, @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Past java.time.LocalDate birthday) {
    public RegisterRequest { if (phone != null) phone = phone.strip(); }

}
