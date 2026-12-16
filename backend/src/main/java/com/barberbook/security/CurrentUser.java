package com.barberbook.security;

import com.barberbook.user.Role;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Who is calling, taken from a JWT that Spring Security has already verified.
 * This is the only trusted source of identity: never take a user id from the request body.
 */
public record CurrentUser(long id, Role role) {

    public static CurrentUser from(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList(TokenService.ROLES_CLAIM);
        if (roles == null || roles.isEmpty()) {
            throw new IllegalStateException("Verified token has no roles claim");
        }
        return new CurrentUser(Long.parseLong(jwt.getSubject()), Role.valueOf(roles.getFirst()));
    }
}
