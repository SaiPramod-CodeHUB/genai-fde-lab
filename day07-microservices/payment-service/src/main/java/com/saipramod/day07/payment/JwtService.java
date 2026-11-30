package com.saipramod.day07.payment;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

/**
 * Verifies JWTs — the mirror image of auth-service's JwtService.
 *
 * This one only PARSES: parseSignedClaims checks the HMAC signature
 * against the shared secret AND the expiry, and throws a JwtException
 * subclass if either fails. There is deliberately no "read the claims
 * without verifying" path — unverified claims are attacker-controlled
 * text, and treating them as identity is the classic JWT bug.
 *
 * The secret MUST match auth-service's exactly, byte for byte, or
 * every token fails verification and every request is a 401. (If your
 * Day 7 run 401s with a good token, this string is suspect #1 — see
 * the root-cause table in notes.md.)
 */
@Service
public class JwtService {

    static final String SECRET =
            "day07-dev-secret-that-is-at-least-32-bytes-long!";
    private static final SecretKey KEY =
            Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    /** Parses AND verifies. Bad signature, malformed token, or expired
     *  token all throw. */
    public Claims parse(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(KEY)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
