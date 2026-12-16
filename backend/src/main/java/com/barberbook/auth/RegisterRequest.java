package com.barberbook.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Self-registration always creates a CUSTOMER. There is deliberately no "role" field:
 * letting callers pick their own role would let anyone make themselves a barber or owner.
 * Password max is 64 characters because BCrypt only uses the first 72 bytes.
 */
public record RegisterRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 8, max = 64) String password,
        @NotBlank @Size(max = 100) String name) {

    /** Records print every field by default; never let a password reach a log. */
    @Override
    public String toString() {
        return "RegisterRequest[email=" + email + ", password=***, name=" + name + "]";
    }
}
