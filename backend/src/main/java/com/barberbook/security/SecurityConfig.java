package com.barberbook.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call what.
 * Default is DENY: every URL needs a valid token unless it is listed as public below.
 * Finer rules ("only barbers", "only the owner of this shop") are on the controller and service methods.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http,
                                    JwtAuthenticationConverter jwtAuthenticationConverter,
                                    ProblemAuthenticationEntryPoint authenticationEntryPoint,
                                    ProblemAccessDeniedHandler accessDeniedHandler) throws Exception {
        http
                // CSRF attacks abuse cookies the browser sends automatically. We use no cookies:
                // the token travels in the Authorization header, which a malicious site can't add.
                .csrf(AbstractHttpConfigurer::disable)
                // No server-side session: every request proves itself with its own token.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        // WebSocket handshake. Browsers can't send an Authorization header here, so the JWT is
                        // checked in the STOMP CONNECT frame instead (StompAuthInterceptor). No token, no session.
                        .requestMatchers(HttpMethod.GET, "/ws").permitAll()
                        // API documentation: public on purpose (it describes the API, contains no data).
                        // Turn it off in a real deployment with SPRINGDOC_API_DOCS_ENABLED=false and
                        // SPRINGDOC_SWAGGER_UI_ENABLED=false if you don't want the API surface listed.
                        .requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    /**
     * Turns the token's "roles": ["BARBER"] claim into the Spring authority "ROLE_BARBER".
     * A bean, so HTTP requests and WebSocket CONNECT frames turn tokens into users the same way.
     */
    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(TokenService.ROLES_CLAIM);
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    /**
     * BCrypt by default. Stored hashes look like "{bcrypt}$2a$10$...": the prefix records the algorithm,
     * so a future, stronger algorithm can be introduced without breaking existing passwords.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
