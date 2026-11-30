package com.saipramod.day07.auth;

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
 * Signs JWTs. This service only CREATES tokens — it never parses one,
 * because nothing here is protected by a token (login is public by
 * definition, and it is the only endpoint besides health).
 *
 * THE SHARED SECRET — read this before changing anything:
 * the same secret string lives in auth-service (signs), payment-service
 * (verifies) and gateway-service (verifies). HMAC is symmetric: the key
 * that signs is the key that verifies, so every verifier must hold the
 * secret — and anyone holding it can also MINT tokens. That is the
 * known weakness of HS256 across services, and the reason production
 * systems usually switch to asymmetric keys (RS256): the auth service
 * keeps the private key, everyone else verifies with a public key they
 * could not forge with. Here the secret is hard-coded so the lab runs
 * with zero setup; in production it comes from an environment variable
 * or a secret manager and is never committed.
 *
 * HS256 needs at least 256 bits (32 bytes) of key; a shorter secret
 * makes Keys.hmacShaKeyFor throw WeakKeyException at startup.
 */
@Service
public class JwtService {

    static final String SECRET =
            "day07-dev-secret-that-is-at-least-32-bytes-long!";
    private static final SecretKey KEY =
            Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    public String generateToken(UserDetails user) {
        return generateToken(user, Duration.ofHours(1));
    }

    public String generateToken(UserDetails user, Duration ttl) {
        long now = System.currentTimeMillis();
        // Java 8 streams: turn the user's authorities into the plain
        // string list that goes into the "roles" claim.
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
}
