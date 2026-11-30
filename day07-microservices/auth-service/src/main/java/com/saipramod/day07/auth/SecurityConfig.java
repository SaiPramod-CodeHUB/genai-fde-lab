package com.saipramod.day07.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The user store and the password rules live HERE and nowhere else.
 *
 * Notice what this config does NOT have: no JWT filter. This service
 * issues tokens; it does not consume them. Its only endpoints are
 * /auth/login (must be public — it is how you GET a token) and
 * /actuator/health. Compare payment-service's SecurityConfig: no users,
 * no passwords, no AuthenticationManager — just a filter that verifies
 * signatures. Same framework, opposite halves of the problem.
 *
 * Passwords are stored as BCrypt hashes, never plain text: the
 * authentication provider compares the presented password against the
 * stored hash with matches(). Storing the raw "user123" while a
 * BCryptPasswordEncoder is configured makes every login fail with
 * "Encoded password does not look like BCrypt".
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Two demo users, in memory. A real auth service reads these from
     *  a database (or an identity provider like Keycloak/Okta owns them
     *  entirely — see notes.md). In-memory is right for the lab: the
     *  lesson is the token flow, not user CRUD. */
    @Bean
    public UserDetailsService users(PasswordEncoder encoder) {
        UserDetails user = User.withUsername("user")
                .password(encoder.encode("user123"))
                .roles("USER")
                .build();
        UserDetails admin = User.withUsername("admin")
                .password(encoder.encode("admin123"))
                .roles("ADMIN")
                .build();
        return new InMemoryUserDetailsManager(user, admin);
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config)
            throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // No cookies anywhere in this system, so nothing for a
                // CSRF attack to ride on (same reasoning as Day 6).
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/auth/**", "/actuator/health").permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }
}
