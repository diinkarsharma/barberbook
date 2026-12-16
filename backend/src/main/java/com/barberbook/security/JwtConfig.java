package com.barberbook.security;

import com.barberbook.config.BarberBookProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Builds the JWT signing key and the encoder (makes tokens) and decoder (checks tokens).
 * HS256 = HMAC with SHA-256: the same secret key signs and verifies, which is fine because this
 * one service both issues and checks its tokens.
 */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

    /** HS256 needs a key of at least 256 bits = 32 bytes. */
    private static final int MIN_KEY_BYTES = 32;

    @Bean
    SecretKey jwtSigningKey(BarberBookProperties properties) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(properties.jwt().secret().trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("barberbook.jwt.secret (JWT_SECRET) must be Base64", e);
        }
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("barberbook.jwt.secret (JWT_SECRET) must decode to at least "
                    + MIN_KEY_BYTES + " bytes; generate one with: openssl rand -base64 32");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(jwtSigningKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSigningKey, BarberBookProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        // Checks the signature (always), "exp"/"nbf" (default validators) and that "iss" is ours.
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.jwt().issuer()));
        return decoder;
    }
}
