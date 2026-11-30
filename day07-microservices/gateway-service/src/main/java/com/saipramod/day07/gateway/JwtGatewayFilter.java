package com.saipramod.day07.gateway;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

/**
 * Edge authentication: runs for EVERY request the gateway receives
 * (GlobalFilter), before routing (order -100 = early).
 *
 * Public paths (/auth/** — you need it to GET a token — and the
 * gateway's own /actuator/**) pass straight through. Everything else
 * must carry a Bearer token that verifies against the shared secret;
 * missing, malformed, tampered or expired → 401 right here, and the
 * request is never routed. On success the caller's name is added as
 * the X-User header for downstream services and logs.
 *
 * Why check here AND in payment-service? Defence in depth, and the
 * honest production answer: the gateway check protects the edge and
 * keeps junk traffic off the services, but a service must never trust
 * "the gateway already checked" — anyone who can reach the service's
 * port directly bypasses the gateway entirely (you will prove exactly
 * that in the run: port 8082 answers curl directly). So each service
 * verifies for itself. Two checks, two different threat models.
 */
@Component
public class JwtGatewayFilter implements GlobalFilter, Ordered {

    // MUST match auth-service (signs) and payment-service (verifies)
    // byte for byte. Production: injected from a secret manager, and
    // asymmetric keys so verifiers never hold signing power.
    private static final String SECRET =
            "day07-dev-secret-that-is-at-least-32-bytes-long!";
    private static final SecretKey KEY =
            Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (path.startsWith("/auth/") || path.startsWith("/actuator/")) {
            return chain.filter(exchange);
        }
        String header = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            return unauthorized(exchange);
        }
        try {
            var claims = Jwts.parser()
                    .verifyWith(KEY)
                    .build()
                    .parseSignedClaims(header.substring(7))
                    .getPayload();
            ServerHttpRequest mutated = exchange.getRequest().mutate()
                    .header("X-User", claims.getSubject())
                    .build();
            return chain.filter(exchange.mutate().request(mutated).build());
        } catch (JwtException | IllegalArgumentException e) {
            return unauthorized(exchange);
        }
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
