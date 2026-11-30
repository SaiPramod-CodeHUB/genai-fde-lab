package com.saipramod.day06;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Runs once per request, BEFORE Spring Security's authorization checks.
 *
 * It reads "Authorization: Bearer &lt;token&gt;", verifies the token, and — only
 * if it verifies — puts an authenticated principal into the
 * SecurityContext. It never answers 401 itself: a missing or bad token
 * simply leaves the context empty, and the authorization rules in
 * SecurityConfig then decide (401 if unauthenticated, 403 if
 * authenticated but forbidden). That split is what makes the 401-vs-403
 * checkpoint meaningful.
 *
 * Ordering matters: this filter is registered with addFilterBefore(...,
 * UsernamePasswordAuthenticationFilter.class) so the context is populated
 * before any authorization decision is made. Registered after it, the
 * authorization check would run against an empty context and every
 * protected endpoint would 401 even with a valid token.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService users;

    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService users) {
        this.jwtService = jwtService;
        this.users = users;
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
                    // The token is genuine (signature verified), but the
                    // user must still exist — a token for a deleted user
                    // must not authenticate.
                    try {
                        users.loadUserByUsername(username);
                    } catch (UsernameNotFoundException e) {
                        chain.doFilter(request, response);
                        return;
                    }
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
                // Bad signature, expired, or malformed: leave the context
                // empty and let the authorization rules answer. A filter
                // must never let a bad token crash the chain.
            }
        }
        chain.doFilter(request, response);
    }
}
