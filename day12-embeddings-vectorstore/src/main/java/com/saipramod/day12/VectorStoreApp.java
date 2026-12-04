package com.saipramod.day12;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.File;
import java.util.List;

/**
 * Day 12 — embeddings + VectorStore in one run:
 *   1) The embedding model turns each document into a vector of floats.
 *   2) The VectorStore keeps (document, vector, metadata) together.
 *   3) A search embeds the QUESTION the same way and ranks documents by
 *      cosine similarity — nearest meaning wins, keywords are irrelevant.
 *   4) A similarity threshold refuses off-topic questions instead of
 *      returning the least-wrong document — the grounding RAG stands on.
 */
@SpringBootApplication
public class VectorStoreApp implements CommandLineRunner {

    private final EmbeddingModel embeddingModel;

    // The OpenAI starter auto-configures an EmbeddingModel bean
    // (text-embedding-3-small, per application.properties).
    public VectorStoreApp(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public static void main(String[] args) {
        SpringApplication.run(VectorStoreApp.class, args);
    }

    @Override
    public void run(String... args) {
        try {
            // One tiny embedding call answers "how wide is a vector here?"
            System.out.println("Embedding dimensions: " + embeddingModel.dimensions());

            // Declared as SimpleVectorStore, not the VectorStore interface:
            // save(File) is SimpleVectorStore's own extra, NOT part of the
            // portable VectorStore contract (add / similaritySearch).
            SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel).build();
            List<Document> docs = Corpus.documents();
            store.add(docs);
            System.out.println("Stored " + docs.size() + " documents");

            // SimpleVectorStore can persist to a JSON file — the shape of
            // persistence, not the scale of it. Production stores (PgVector,
            // Redis, Pinecone) sit behind this same VectorStore interface.
            File file = new File("vector-store.json");
            store.save(file);
            System.out.println("Saved store to " + file.getName());

            search(store, "Why does an international card payment cost more?", 0.0);
            search(store, "How do we stop the same payment being processed twice?", 0.0);
            search(store, "What happens to a message that is not valid JSON?", 0.0);
            // Off-topic ON PURPOSE, with a threshold: expect no hits.
            search(store, "What is the capital of France?", 0.75);
        } catch (Exception e) {
            // No key / no network: the day still proves itself offline —
            // the stub-embedding test runs the same store + search code.
            System.out.println("LIVE EMBEDDING FAILED: " + e.getMessage());
            System.out.println("The offline stub test (mvn test) is the no-key proof that the search path works.");
        }
    }

    private void search(VectorStore store, String query, double threshold) {
        List<Document> hits = store.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(2)
                .similarityThreshold(threshold)
                .build());
        System.out.println("Q: " + query + "  (threshold " + threshold + ")");
        if (hits.isEmpty()) {
            System.out.println("  -> no hits above threshold");
        }
        for (Document hit : hits) {
            System.out.printf("  -> score=%.3f topic=%s | %s%n",
                    hit.getScore(), hit.getMetadata().get("topic"), hit.getText());
        }
    }
}
