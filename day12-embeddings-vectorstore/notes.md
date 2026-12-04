# Day 12 — Embeddings + VectorStore

**The one idea of the day:** an embedding turns text into a list of floats
(a vector) positioned so that *similar meaning = nearby vectors*. Search
stops being keyword matching and becomes geometry: embed the question,
measure the angle to every stored document, return the nearest ones. That
retrieval step — find the right passages before the model answers — is the
R in RAG, and it is what Day 13 wires into a full pipeline.

## The flow

```
 Corpus.documents()          EmbeddingModel            SimpleVectorStore
 (6 docs, 1 idea each)       text-embedding-3-small    (doc, vector, metadata)
        |                          |                          |
        +-------- embed ---------->+------ add() ------------>+
                                                              |
 question --embed--> query vector ---- similaritySearch ---->+
                                                              |
                                          cosine similarity per doc,
                                          threshold filter, topK cut
                                                              |
                                                              v
                                              ranked hits + scores
```

## Concepts, pinned down

- **Embedding** — a function text → float[]. text-embedding-3-small returns
  **1536** numbers per text. The numbers are not readable features; only
  their *geometry* carries meaning.
- **Cosine similarity** — the cosine of the angle between two vectors:
  1.0 = same direction (same meaning), 0 = unrelated, negative = opposite.
  It ignores vector length, so a long and a short text about the same idea
  still score high.
- **VectorStore** — Spring AI's interface for (document, vector, metadata)
  storage + similarity search. SimpleVectorStore (in-memory + JSON file)
  today; PgVector / Redis / Pinecone sit behind the SAME interface in
  production — swapping stores is a dependency + config change, not a
  rewrite. That portability is the point of the abstraction.
- **Chunking** — one idea per document in the corpus is chunking in its
  simplest form. A vector points at one place; a document mixing three
  ideas embeds to their average and matches none of them well.
- **Metadata** — every document carries `topic`. Stores can filter on it
  ("search only kafka docs") so retrieval respects structure, not just
  similarity.
- **Threshold** — a minimum score below which a hit is refused. The France
  question at threshold 0.75 must return NOTHING: returning the least-wrong
  document to an off-topic question is how RAG systems hallucinate with
  citations. Refusing is a feature.

## What breaks, and why

| Symptom | Root cause | Fix |
|---|---|---|
| 401 on the first embedding call | `OPENAI_API_KEY` unset in THIS terminal (exports don't survive new tabs) | `echo $OPENAI_API_KEY \| cut -c1-4` → `sk-p…`; export again if blank |
| ReactiveWebServerFactory startup failure | (Day 11's trap) spring-webflux on the classpath, Boot guesses REACTIVE | Already fixed here from minute one: `spring.main.web-application-type=none` |
| Off-topic question returns a confident hit | No threshold (or threshold 0.0) — topK always returns SOMETHING | Set a similarity threshold and treat "no hits" as an answer |
| A long document never wins its own topic | It embeds to the average of its ideas | Chunk: one idea per document/chunk |
| Search "feels random" after re-embedding | Documents and query embedded by DIFFERENT models/versions — vectors from different spaces are incomparable | One embedding model per store; re-embed everything when the model changes |
| `The method save(File) is undefined for the type VectorStore` (his Dec 4 run) | `save(File)` belongs to **SimpleVectorStore**, not the `VectorStore` interface — the interface is the portable contract (add/search); persistence-to-file is this implementation's extra | Declare the variable as `SimpleVectorStore` when you need its extras. Lesson: an interface shows you the contract, never the implementation's bonus features |
| `FakeEmbeddingModel must implement the inherited abstract method EmbeddingModel.embed(Document)` (his Dec 4 test run) | In Spring AI 1.0, `EmbeddingModel.embed(...)` overloads (String / Document / List) are **abstract** — only `call`, `embedForResponse`, `dimensions` carry defaults. A hand-written fake that implements only `call()` does not compile | Implement all three `embed` overloads in the fake, all reading the same vector map. Lesson: when you fake a framework interface, read its abstract methods first — the defaults are fewer than you assume |

## Version honesty (from the Nov 29 Spring AI 2.1 delta note)
This lab builds on Spring AI **1.0.0**. What is actually new in 2.1 for this
topic: `VectorStore.upsert` and similarity search with **bring-your-own
vectors** across 11 stores. Embeddings, VectorStore, similaritySearch,
thresholds — all 1.x features. In an interview: "I built on 1.0; 2.1 adds
upsert and BYO-vector search" — never claim the 1.x basics as 2.1 news.

## Runbook (Mac)

```bash
cd ~/workspace/genai-fde-lab/day12-embeddings-vectorstore
mvn -q clean compile          # checkpoint: BUILD SUCCESS
echo $OPENAI_API_KEY | cut -c1-4   # checkpoint: sk-p…
mvn -q spring-boot:run        # checkpoints below
mvn test                      # checkpoint: VectorStoreSearchTest passes
```

Expected run output:
1. `Embedding dimensions: 1536`
2. `Stored 6 documents` + `Saved store to vector-store.json`
3. Q1 (international card cost) → top hit = the 2.90 cross-border document
4. Q2 (processed twice) → top hit = the dedupe / primary-key document
5. Q3 (not valid JSON) → top hit = the poison / dead-letter document
6. Q4 (capital of France, threshold 0.75) → `no hits above threshold`

## Interview defence lines (first person)
1. "An embedding is a coordinate for meaning. I don't search text, I search
   geometry — cosine similarity between the question's vector and each
   stored chunk's vector."
2. "Chunking decides retrieval quality before any model is involved: one
   idea per chunk, because a vector can only point at one place."
3. "I always set a similarity threshold. A RAG system that must return
   something will eventually return something wrong, with a citation
   attached. 'No hits' is a valid, honest answer."
4. "VectorStore is an interface for a reason: SimpleVectorStore in the lab,
   PgVector in production, same code. And documents and queries must be
   embedded by the same model — vectors from different models live in
   different spaces."

## YOUR WORDS (write these yourself — graded, not copied)
- Embedding vs keyword search — why does the France question need a
  threshold, in your words:
- Why must the corpus and the question use the SAME embedding model:
- Chunking, one sentence:
