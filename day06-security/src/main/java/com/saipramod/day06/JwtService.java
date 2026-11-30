package com.saipramod.day06;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.List;

/**
 * Builds and parses signed JWTs.
 *
 * A JWT is three Base64URL parts joined by dots:
 * header.payload.signature. The header says the algorithm (HS256) and
 * the type (JWT); the payload carries the claims (subject, roles, issued-at,
 * expiry); the signature is HMAC-SHA256 over "header.payload" with the
 * secret key. Anyone can READ the payload (it is only Base64, not
 * encrypted) — the signature is what proves nobody TAMPERED with it.
 * That is why no secret ever goes in a claim.
 */
@Service
public class JwtService {

    // Dev-only secret, hard-coded so the lab runs with zero setup.
    // In production this comes from an environment variable or a secret
    // manager and is never committed — whoever holds the signing key can
    // mint a token for ANY user, including admin.
    // HS256 needs a key of at least 256 bits (32 bytes); a shorter secret
    // makes Keys.hmacShaKeyFor throw WeakKeyException at startup.
    private static final String SECRET =
            "day06-dev-secret-that-is-at-least-32-bytes-long!";
    private static final SecretKey KEY =
            Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    public String generateToken(UserDetails user) {
        return generateToken(user, Duration.ofHours(1));
    }

    public String generateToken(UserDetails user, Duration ttl) {
        long now = System.currentTimeMillis();
        List<String> roles = user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("roles", roles)
                .issuedAt(new Date(now))
                .expiration(new Date(now + ttl.toMillis()))
                .signWith(KEY)
                .compact();
    }

    /** Parses AND verifies: bad signature, malformed token, or an expired
     *  token all throw a JwtException subclass. There is no "parse without
     *  verifying" path in this service — that is the whole point. */
    public Claims parse(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(KEY)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isValid(String token, UserDetails user) {
        try {
            Claims claims = parse(token);
            return claims.getSubject().equals(user.getUsername())
                    && claims.getExpiration().after(new Date());
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
