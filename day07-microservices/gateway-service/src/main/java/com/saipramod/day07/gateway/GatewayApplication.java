package com.saipramod.day07.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * gateway-service — the single front door (port 8080).
 *
 * Clients talk ONLY to this. It routes by path (see application.yml):
 * /auth/** to auth-service, /payments/** and /customers/** to
 * payment-service — and it verifies the JWT before routing, so an
 * unauthenticated request dies at the edge and never reaches a
 * service. There is deliberately NO route to fee-service: not every
 * service is public, and the gateway is where that decision is
 * enforced.
 *
 * Why a gateway at all, when clients could call services directly?
 * One address to configure, one place for cross-cutting rules (auth
 * check, later: rate limiting, request logging, tracing headers), and
 * the internal topology (ports, hosts, how many services exist) stays
 * hidden and changeable behind it. The cost: one more hop, and a
 * component that must itself be scaled and kept up.
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
