package com.saipramod.day07.payment;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * payment-service's security rules — deliberately much smaller than
 * auth-service's. No users bean, no PasswordEncoder, no
 * AuthenticationManager: this service authenticates TOKENS, not
 * people. The JWT filter runs before UsernamePasswordAuthenticationFilter
 * so the SecurityContext is populated before authorization decides.
 *
 * Stateless + CSRF disabled for the same reason as Day 6: the token is
 * carried explicitly in a header, there are no cookies and no session.
 * /actuator/health stays public so the gateway and any health checker
 * can ask "are you up" without a token; everything else needs one.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           JwtAuthenticationFilter jwtFilter)
            throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Without an entry point, Spring Security answers an
                // unauthenticated request with 403 (its default is a
                // "forbidden" entry point when no login mechanism is
                // configured). An API should say 401 — "you are not
                // authenticated" — and keep 403 for "authenticated but
                // not allowed". This one bean is the difference.
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(auth -> auth
                        // The ERROR dispatch must be permitted: when a
                        // controller throws, the container re-dispatches
                        // to /error — if that dispatch needs auth, every
                        // real 500 is masked as a 403 and you debug the
                        // wrong thing (this exact trap fired during the
                        // Day 7 verification runs; see notes.md).
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
