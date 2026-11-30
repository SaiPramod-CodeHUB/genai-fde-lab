package com.saipramod.day06;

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

/** The only public endpoint that issues tokens. */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthenticationManager authManager;
    private final JwtService jwtService;

    public AuthController(AuthenticationManager authManager, JwtService jwtService) {
        this.authManager = authManager;
        this.jwtService = jwtService;
    }

    /**
     * POST /auth/login {"username":"user","password":"user123"}
     * → 200 {"token":"eyJ..."} on success, 401 {"error":"Bad credentials"}
     * on a wrong password or unknown user.
     *
     * The optional "expirySeconds" is a lab knob, not a production
     * feature: it lets the expiry checkpoint mint a 2-second token and
     * watch it die. Default lifetime is 1 hour.
     */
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

    public record LoginRequest(String username, String password, Long expirySeconds) {
    }
}
