package com.barberbook.auth;

import com.barberbook.common.error.ApiException;
import com.barberbook.common.error.ErrorCode;
import com.barberbook.common.error.NotFoundException;
import com.barberbook.common.error.SqlStates;
import com.barberbook.security.IssuedToken;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import java.time.Clock;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserAccountRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final Clock clock;
    /**
     * A real BCrypt hash of a throwaway password. Logins for unknown emails still run one BCrypt
     * check against it, so "no such user" takes as long as "wrong password" and an attacker can't
     * use response time to discover which emails have accounts.
     */
    private final String dummyHash;

    public AuthService(UserAccountRepository users, PasswordEncoder passwordEncoder,
                       TokenService tokenService, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("dummy-password-used-only-for-timing");
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = UserAccount.normalizeEmail(request.email());
        // Fast, friendly path. Not a guarantee: two requests can both pass this check at the same time.
        if (users.existsByEmail(email)) {
            throw emailTaken();
        }
        try {
            UserAccount user = users.saveAndFlush(UserAccount.create(
                    email, passwordEncoder.encode(request.password()), request.name().trim(),
                    Role.CUSTOMER, clock.instant()));
            return respond(user);
        } catch (DataIntegrityViolationException e) {
            // The real guarantee: the unique index on lower(email) refused the second insert.
            if (SqlStates.UNIQUE_VIOLATION.equals(SqlStates.of(e))) {
                throw emailTaken();
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        UserAccount user = users.findByEmail(UserAccount.normalizeEmail(request.email())).orElse(null);
        String hashToCheck = user != null ? user.getPasswordHash() : dummyHash;
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);
        if (user == null || !passwordMatches) {
            // Same answer for "no such email" and "wrong password".
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_CREDENTIALS,
                    "Email or password is incorrect.");
        }
        return respond(user);
    }

    @Transactional(readOnly = true)
    public UserView me(long userId) {
        return users.findById(userId).map(UserView::of)
                .orElseThrow(() -> new NotFoundException("User", userId));
    }

    private AuthResponse respond(UserAccount user) {
        IssuedToken token = tokenService.issue(user.getId(), user.getRole(), user.getName());
        return new AuthResponse(token.value(), "Bearer", token.expiresAt(), UserView.of(user));
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.EMAIL_TAKEN,
                "An account with this email already exists.");
    }
}
