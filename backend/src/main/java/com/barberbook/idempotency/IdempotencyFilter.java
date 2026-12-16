package com.barberbook.idempotency;

import com.barberbook.common.error.ErrorCode;
import com.barberbook.security.ProblemResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Makes chosen POST endpoints safe to retry with an Idempotency-Key header.
 * Runs AFTER Spring Security (so the caller is known) and AROUND the controller and error handler
 * (so it sees and can save the final status and body, whether success or error).
 */
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";
    static final int MAX_KEY_LENGTH = 255;
    static final int MAX_BODY_BYTES = 64 * 1024;

    /** Endpoints that create or change something and must not happen twice. */
    private static final List<PathPattern> PROTECTED = List.of(
            PathPatternParser.defaultInstance.parse("/api/v1/holds"),
            PathPatternParser.defaultInstance.parse("/api/v1/bookings/{id}/confirm"));

    private final IdempotencyStore store;
    private final ProblemResponseWriter problems;
    private final Clock clock;

    public IdempotencyFilter(IdempotencyStore store, ProblemResponseWriter problems, Clock clock) {
        this.store = store;
        this.problems = problems;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }
        PathContainer path = PathContainer.parsePath(request.getRequestURI());
        return PROTECTED.stream().noneMatch(pattern -> pattern.matches(path));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            chain.doFilter(request, response);       // security will answer 401 / 403
            return;
        }
        long userId = Long.parseLong(auth.getName()); // JWT "sub"

        String key = request.getHeader(HEADER);
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            problems.write(request, response, HttpStatus.BAD_REQUEST, ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
                    "Send an Idempotency-Key header (1-" + MAX_KEY_LENGTH + " characters), for example a UUID.");
            return;
        }

        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            problems.write(request, response, HttpStatus.CONTENT_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE,
                    "Request body is too large.");
            return;
        }
        String requestHash = hash(request.getMethod(), request.getRequestURI(), body);

        switch (store.claim(userId, key, requestHash, clock.instant())) {
            case Claim.Mismatch mismatch -> problems.write(request, response, HttpStatus.UNPROCESSABLE_CONTENT,
                    ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "This Idempotency-Key was already used for a different request.");
            case Claim.InProgress inProgress -> problems.write(request, response, HttpStatus.CONFLICT,
                    ErrorCode.REQUEST_IN_PROGRESS,
                    "A request with this Idempotency-Key is still being processed. Retry in a moment.");
            case Claim.Replay replay -> writeReplay(replay.response(), response);
            case Claim.Acquired acquired -> runAndRemember(new CachedBodyRequest(request, body), response,
                    chain, userId, key);
        }
    }

    private void runAndRemember(CachedBodyRequest request, HttpServletResponse response, FilterChain chain,
                                long userId, String key) throws ServletException, IOException {
        ContentCachingResponseWrapper captured = new ContentCachingResponseWrapper(response);
        boolean saved = false;
        try {
            chain.doFilter(request, captured);
            int status = captured.getStatus();
            String responseBody = new String(captured.getContentAsByteArray(), StandardCharsets.UTF_8);
            if (shouldStore(status, responseBody)) {
                store.complete(userId, key, new StoredResponse(status, captured.getContentType(),
                        captured.getHeader(HttpHeaders.LOCATION), responseBody));
                saved = true;
            }
        } finally {
            if (!saved) {
                store.release(userId, key);
            }
            captured.copyBodyToResponse();
        }
    }

    /**
     * Which outcomes are final, so a retry should get the same answer?
     * <ul>
     *   <li>2xx: yes, the work was done.</li>
     *   <li>4xx: yes (slot taken, invalid state, not found...): retrying the same request won't change it.
     *       Except "try again" conflicts (CONCURRENT_UPDATE, REQUEST_IN_PROGRESS): those are released.</li>
     *   <li>5xx: no. Our fault; the key is released so the client can retry with it.</li>
     * </ul>
     */
    static boolean shouldStore(int status, String body) {
        if (status >= 200 && status < 300) {
            return true;
        }
        if (status >= 400 && status < 500) {
            return !(body.contains("\"code\":\"" + ErrorCode.CONCURRENT_UPDATE.name() + "\"")
                    || body.contains("\"code\":\"" + ErrorCode.REQUEST_IN_PROGRESS.name() + "\""));
        }
        return false;
    }

    private static void writeReplay(StoredResponse stored, HttpServletResponse response) throws IOException {
        response.setStatus(stored.status());
        if (stored.contentType() != null) {
            response.setContentType(stored.contentType());
        }
        if (stored.location() != null) {
            response.setHeader(HttpHeaders.LOCATION, stored.location());
        }
        response.setHeader(REPLAYED_HEADER, "true");
        byte[] bytes = stored.body() == null ? new byte[0] : stored.body().getBytes(StandardCharsets.UTF_8);
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    /** SHA-256 of method, path and raw body. Same key + different hash = 422. */
    static String hash(String method, String path, byte[] body) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            sha256.update((method + " " + path + "\n").getBytes(StandardCharsets.UTF_8));
            sha256.update(body);
            return HexFormat.of().formatHex(sha256.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in the JDK", e);
        }
    }
}
