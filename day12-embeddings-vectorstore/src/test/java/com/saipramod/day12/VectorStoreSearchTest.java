package com.saipramod.day12;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The offline proof: no API key, no network. A fake EmbeddingModel returns
 * hand-placed vectors, so the geometry is deterministic:
 *
 *   "alpha card fee"    -> (1, 0, 0)
 *   "beta kafka dedupe" -> (0, 1, 0)
 *   "card fee question" -> (0.9, 0.1, 0)   <- close to alpha, far from beta
 *
 * Cosine similarity ranks alpha first. If the store searched by KEYWORDS
 * instead of vectors, this test could not pass — "card fee question" shares
 * words with both sides of the corpus design here only through the vectors.
 * Everything downstream of the fake — SimpleVectorStore, SearchRequest,
 * cosine ranking — runs for real.
 */
class VectorStoreSearchTest {

    static class FakeEmbeddingModel implements EmbeddingModel {

        private static final Map<String, float[]> VECTORS = Map.of(
                "alpha card fee", new float[]{1f, 0f, 0f},
                "beta kafka dedupe", new float[]{0f, 1f, 0f},
                "card fee question", new float[]{0.9f, 0.1f, 0f});

        // In Spring AI 1.0 the embed(...) overloads are ABSTRACT on
        // EmbeddingModel — a hand-written fake must implement all of them,
        // not just call(). SimpleVectorStore reaches the model through
        // embed(Document) for stored docs and embed(String) for queries.
        @Override
        public float[] embed(String text) {
            return VECTORS.getOrDefault(text, new float[]{0f, 0f, 1f});
        }

        @Override
        public float[] embed(Document document) {
            return embed(document.getText());
        }

        @Override
        public List<float[]> embed(List<String> texts) {
            return texts.stream().map(this::embed).toList();
        }

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            List<Embedding> out = new ArrayList<>();
            int index = 0;
            for (String input : request.getInstructions()) {
                out.add(new Embedding(embed(input), index++));
            }
            return new EmbeddingResponse(out);
        }
    }

    @Test
    void nearestDocumentWins() {
        VectorStore store = SimpleVectorStore.builder(new FakeEmbeddingModel()).build();
        store.add(List.of(
                new Document("alpha card fee", Map.of("topic", "fees")),
                new Document("beta kafka dedupe", Map.of("topic", "kafka"))));

        List<Document> hits = store.similaritySearch(SearchRequest.builder()
                .query("card fee question")
                .topK(1)
                .build());

        assertEquals(1, hits.size());
        assertEquals("alpha card fee", hits.get(0).getText());
    }
}
