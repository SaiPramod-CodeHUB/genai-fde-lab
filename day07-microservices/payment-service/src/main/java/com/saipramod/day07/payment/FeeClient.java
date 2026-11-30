package com.saipramod.day07.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * The inter-service call: payment-service asking fee-service for a fee.
 *
 * Built on java.net.http.HttpClient — the standard HTTP client that
 * arrived in Java 11. Before it, this class would have needed
 * HttpURLConnection (painful) or a third-party library. Spring's
 * RestClient/WebClient are the framework alternatives; HttpClient is
 * used here deliberately, so the Java 11 feature is visible in the
 * code and there is no framework magic between you and the wire.
 *
 * What this class does NOT have — deliberately, and it matters:
 * no timeout tuning beyond defaults, no retry, no circuit breaker.
 * If fee-service is down, quote() throws and the request fails. In
 * Phase 2's Resilience4j day this exact call gets a circuit breaker
 * and a fallback; today you just need to be able to SAY what breaks
 * without them (see notes.md).
 */
@Component
public class FeeClient {

    // One client, reused for every call: HttpClient is thread-safe and
    // keeps a connection pool — creating one per request would throw
    // that away and pay a fresh TCP connection per fee.
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private final String feeServiceUrl;

    public FeeClient(@Value("${fee.service.url}") String feeServiceUrl) {
        this.feeServiceUrl = feeServiceUrl;
    }

    /** Asks fee-service for the fee on one payment. */
    public double quote(String type, boolean international, double amount) {
        // `var` (Java 11): the type is obvious from the right-hand side,
        // so it is inferred instead of repeated.
        // Text block (Java 17): the JSON body written as readable
        // multi-line text instead of one escaped string; .formatted
        // fills the three values.
        var body = """
                {"type":"%s","international":%s,"amount":%s}
                """.formatted(type, international, amount);
        var request = HttpRequest.newBuilder(URI.create(feeServiceUrl + "/fees/quote"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException(
                        "fee-service answered " + response.statusCode() + ": " + response.body());
            }
            return json.readTree(response.body()).get("fee").asDouble();
        } catch (IOException e) {
            // Includes "connection refused" when fee-service is down —
            // the failure mode the Phase 2 circuit breaker will tame.
            throw new IllegalStateException("fee-service unreachable: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while calling fee-service", e);
        }
    }
}
