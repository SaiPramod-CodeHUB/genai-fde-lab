package com.saipramod.day07.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * auth-service — the ONLY service that knows users and passwords.
 *
 * Its whole job: check a username + password once, then hand back a
 * signed JWT. After that it is out of the conversation — every other
 * service verifies the token's signature itself and never calls back
 * here per request. That is the point of JWT in a microservices
 * system: authentication happens once, verification is local and free.
 */
@SpringBootApplication
public class AuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }
}
