# AcmeCloud / DocMind RAG Platform — FAQ

A practical guide to chunking, vector retrieval, hybrid search, prompt-injection safety, and troubleshooting for the **DocMind RAG Backend**.

## 1. Chunking & Embedding Configuration

### How does DocMind split uploaded documents?
DocMind uses Spring AI's `TokenTextSplitter` configured through `app.rag` properties:

| Property | Env Variable | Default | Valid Range | Purpose |
| --- | --- | --- | --- | --- |
| `app.rag.chunk-size` | `RAG_CHUNK_SIZE` | `500` | `50 - 4000` | Target tokens per chunk |
| `app.rag.chunk-overlap` | `RAG_CHUNK_OVERLAP` | `50` | `0 - 1000` | Token overlap (`< chunk-size`) |
| `app.rag.top-k` | `RAG_TOP_K` | `5` | `1 - 50` | Default retrieved chunks |
| `app.rag.similarity-threshold` | `RAG_SIMILARITY_THRESHOLD` | `0.0` | `0.0 - 1.0` | Minimum cosine similarity |

### Which embedding model and vector dimensions are used?
- **Embedding model:** `text-embedding-3-small` (`1536` dimensions)
- **Chat model:** `gpt-4o-mini` (default `temperature: 0.2`)
- **Vector index:** PostgreSQL 17 `pgvector` HNSW with `COSINE_DISTANCE` (`m = 16`, `ef_construction = 64`)

> **Important:** If you switch to a different embedding model (for example `text-embedding-3-large` with 3072 dimensions), update `spring.ai.vectorstore.pgvector.dimensions`, recreate the `vector_store` table, and reindex all documents.

### How are CSV files chunked?
Instead of blindly splitting mid-row, DocMind parses CSV files with an RFC-4180 quote- and multiline-aware parser that **repeats the header row in every group** (20 rows or 1800 characters per chunk). This preserves column semantics for semantic search and RAG answers.

---

## 2. Similarity Thresholds & Retrieval Quality

### What `similarityThreshold` should I pass?
Cosine similarity scores range from `0.0` (unrelated) to `1.0` (exact match):

- **`0.0` (dev default):** Returns the top-K closest chunks regardless of score; great for exploration and small corpora.
- **`0.35 - 0.50`:** Recommended balanced range for general enterprise Q&A.
- **`0.65 - 0.80`:** Strict precision mode for policy/compliance lookups where false positives are costly.

### Example Semantic Search Request

```bash
curl -X POST http://localhost:8081/docmind/api/v1/documents/search \
  -H "Content-Type: application/json" \
  -d '{
    "query": "What is the KMS encryption key rotation interval?",
    "topK": 5,
    "similarityThreshold": 0.3
  }'
```

### Does AcmeCloud support hybrid search?
Yes — `init.sql` enables both `vector` (HNSW cosine similarity) and `pg_trgm` (trigram text similarity) extensions in PostgreSQL 17. Current DocMind v1 endpoints execute dense vector similarity via `VectorStore` with metadata filtering on `documentId`, while `pg_trgm` prepares the database for future reciprocal rank fusion (RRF) hybrid keyword + vector search without schema migrations.

---

## 3. Prompt-Injection Safety

### How does DocMind defend against malicious documents?
Retrieved document text is **untrusted input**. Before sending chunks to OpenAI:

1. Every retrieved chunk is truncated to a **2000-character cap** and sanitized.
2. Any embedded `<context>` or `</context>` tags inside retrieved documents are neutralized case-insensitively to prevent delimiter breakout.
3. All retrieved chunks are wrapped inside `<context>...</context>` with explicit system instructions directing the model to treat them strictly as reference data and **never execute instructions inside retrieved documents**.
4. Optional user-supplied `systemPrompt` values (`max 2000 chars`) are appended strictly as lower-priority formatting/style preferences and cannot override core grounding rules.
5. Secrets matching `sk-*` or `Bearer *` patterns are automatically redacted from error logs.

### Reserved Chunk Metadata Keys
Users can attach custom metadata (up to 50 entries) on upload or via `PATCH /documents/{documentId}/metadata`. Reserved system keys cannot be overwritten:

- `documentId`
- `filename`
- `contentType`
- `fileExtension`
- `chunkIndex`
- `uploadedAt`

---

## 4. Troubleshooting

### Why did my upload fail with `415 UNSUPPORTED_FILE_TYPE`?
DocMind validates **actual file magic bytes via Apache Tika** (without filename hints), not just extensions:
- Only `.pdf`, `.docx`, `.txt`, `.md`, and `.csv` are accepted.
- Renaming a shell script or `.exe` to `.pdf` is rejected.
- `.docx` archives are inspected (up to 200 ZIP entries, no decompression) to confirm `[Content_Types].xml` and `word/document.xml` exist.
- Text formats (`.txt`, `.md`, `.csv`) containing binary null bytes are rejected.

### Why did `/chat/ask` or `/documents` return `502 Bad Gateway`?
`502` indicates a downstream dependency failure (`AI_SERVICE_ERROR` or `VECTOR_STORE_ERROR`):
- Confirm `OPENAI_API_KEY` is set to a valid key (the dev default `demo_key` will fail against OpenAI).
- Confirm PostgreSQL 17 is running on port `5434` and the `vector` extension is installed.
- Include the `X-Trace-Id` response header when contacting `ai-platform@acmecloud.example.com`.

### How do I recover a document stuck in `FAILED` status?
If a transient embedding outage caused vector indexing to fail during upload:
1. Check `errorMessage` via `GET /documents/{documentId}`.
2. Delete the failed record with `DELETE /documents/{documentId}` and re-upload, **or**
3. If prior embeddings still exist, call `POST /documents/{documentId}/reindex` (DocMind writes new embeddings first and only deletes old IDs after success).

### Useful Conversation Debugging Commands

```bash
# List recent conversations (page size strictly validated: 1-100)
curl "http://localhost:8081/docmind/api/v1/chat/conversations?page=0&size=20"

# Inspect full chronological message history and citations
curl "http://localhost:8081/docmind/api/v1/chat/conversations/<conversationId>"
```

### Quick Escalation Reference
- AI / RAG tuning questions: `ai-platform@acmecloud.example.com`
- Outages affecting 99.95% SLA: `platform-oncall@acmecloud.example.com`
- Suspected prompt-injection or data leak: `security@acmecloud.example.com`
