package com.barberbook.security;

import com.barberbook.config.BarberBookProperties;
import com.barberbook.user.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Issues signed access tokens. Checking them is done by Spring Security with the JwtDecoder. */
@Service
public class TokenService {

    public static final String ROLES_CLAIM = "roles";

    private final JwtEncoder encoder;
    private final BarberBookProperties.Jwt settings;
    private final Clock clock;

    public TokenService(JwtEncoder encoder, BarberBookProperties properties, Clock clock) {
        this.encoder = encoder;
        this.settings = properties.jwt();
        this.clock = clock;
    }

    public IssuedToken issue(long userId, Role role, String name) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(settings.ttl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(settings.issuer())          // iss: who made the token
                .subject(Long.toString(userId))     // sub: who the token is about
                .issuedAt(now)                      // iat
                .expiresAt(expiresAt)               // exp: rejected after this
                .claim(ROLES_CLAIM, List.of(role.name()))
                .claim("name", name)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, expiresAt);
    }
}
