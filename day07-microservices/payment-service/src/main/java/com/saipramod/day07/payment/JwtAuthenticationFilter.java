package com.saipramod.day07.payment;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Runs once per request, BEFORE authorization. Reads
 * "Authorization: Bearer <token>", verifies it, and — only if it
 * verifies — puts the caller into the SecurityContext. It never
 * answers 401 itself: a missing/bad token leaves the context empty and
 * SecurityConfig's rules answer (401 unauthenticated, 403 forbidden).
 *
 * THE DIFFERENCE FROM DAY 6 — the whole point of this file:
 * Day 6's filter loaded the user from a UserDetailsService to check
 * the user still exists, because Day 6's app OWNED its users. This
 * service owns no users and has no user store to check against. The
 * verified signature IS the trust: auth-service signed "this is user,
 * roles [ROLE_USER]" and the signature proves auth-service really said
 * it. Authorities are taken straight from the token's roles claim.
 *
 * The trade-off to be able to say out loud: a token for a user deleted
 * at the auth service keeps working here until it expires. That is why
 * lifetimes are short (1 hour here) — expiry is the revocation
 * mechanism in a stateless system.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                Claims claims = jwtService.parse(token);
                String username = claims.getSubject();
                if (username != null
                        && SecurityContextHolder.getContext().getAuthentication() == null) {
                    @SuppressWarnings("unchecked")
                    List<String> roles = claims.get("roles", List.class);
                    List<SimpleGrantedAuthority> authorities = roles == null
                            ? List.of()
                            : roles.stream().map(SimpleGrantedAuthority::new).toList();
                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(username, null, authorities);
                    auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (JwtException | IllegalArgumentException e) {
                // Bad signature, expired, or malformed: leave the
                // context empty and let the authorization rules answer.
                // A filter must never let a bad token crash the chain.
            }
        }
        chain.doFilter(request, response);
    }
}
