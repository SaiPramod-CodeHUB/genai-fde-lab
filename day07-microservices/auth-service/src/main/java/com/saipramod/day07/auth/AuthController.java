package com.saipramod.day07.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Map;

/**
 * POST /auth/login {"username":"user","password":"user123"}
 *   → 200 {"token":"eyJ..."}        on success
 *   → 401 {"error":"Bad credentials"} on wrong password / unknown user
 *
 * The optional "expirySeconds" is a lab knob (same as Day 6): it mints
 * a short-lived token so the expiry checkpoint can watch it die.
 * Default lifetime is 1 hour.
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthenticationManager authManager;
    private final JwtService jwtService;

    public AuthController(AuthenticationManager authManager, JwtService jwtService) {
        this.authManager = authManager;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@RequestBody LoginRequest request) {
        try {
            Authentication auth = authManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            request.username(), request.password()));
            UserDetails user = (UserDetails) auth.getPrincipal();
            Duration ttl = request.expirySeconds() != null
                    ? Duration.ofSeconds(request.expirySeconds())
                    : Duration.ofHours(1);
            String token = jwtService.generateToken(user, ttl);
            return ResponseEntity.ok(Map.of("token", token));
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Bad credentials"));
        }
    }

    /** Java 17 record as the request DTO: immutable, no boilerplate,
     *  Jackson binds JSON fields to the components by name. */
    public record LoginRequest(String username, String password, Long expirySeconds) {
    }
}
