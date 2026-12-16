package com.barberbook.security;

import java.time.Instant;

public record IssuedToken(String value, Instant expiresAt) {

    /** Never print the token itself: anyone holding it can act as the user until it expires. */
    @Override
    public String toString() {
        return "IssuedToken[value=***, expiresAt=" + expiresAt + "]";
    }
}
