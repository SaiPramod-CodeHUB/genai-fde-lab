package com.saipramod.day12;

import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

/**
 * The knowledge base: six short documents, one idea each, drawn from the
 * labs he has already built (fees, Kafka, security, virtual threads).
 *
 * One idea per document is the beginner form of CHUNKING: a vector can only
 * point at one place, so a document that mixes three ideas embeds to the
 * average of them and matches none of them well. Real RAG systems split
 * long texts into chunks for exactly this reason.
 */
public final class Corpus {

    private Corpus() {
    }

    public static List<Document> documents() {
        return List.of(
                new Document("International card payments cost a flat fee of 2.90 per transaction "
                        + "because cross-border processing and currency conversion add cost.",
                        Map.of("topic", "fees")),
                new Document("UPI payments are free in this system: the fee table charges 0 "
                        + "for UPI transfers, and cash costs a flat 0.50.",
                        Map.of("topic", "fees")),
                new Document("Duplicate Kafka messages are stopped by deduping on the business "
                        + "payment id: the ledger primary key refuses the second insert.",
                        Map.of("topic", "kafka")),
                new Document("A poison message that cannot be parsed is retried twice and then "
                        + "published to the dead letter topic so the partition never stalls.",
                        Map.of("topic", "kafka")),
                new Document("The gateway verifies the JWT at the edge and each service verifies "
                        + "it again, because a caller can bypass the gateway and hit the service "
                        + "port directly.",
                        Map.of("topic", "security")),
                new Document("Virtual threads must never be pooled; a virtual thread pinned inside "
                        + "a synchronized block cannot unmount from its carrier thread.",
                        Map.of("topic", "java")));
    }
}
