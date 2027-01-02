# DocMind Backend — Postman Collections

Import-ready **Postman Collection v2.1.0** suite covering every endpoint in `docmind-backend`, plus automated `pm.test(...)` assertions, environment variable chaining, and negative/edge-case tests.

## Files Included

| File | Description | Requests |
| --- | --- | --- |
| `DocMind-Local.postman_environment.json` | Local environment (`baseUrl`, `documentId`, `conversationId`, `traceId`, `missingId`) | — |
| `DocMind-Health-And-Docs.postman_collection.json` | Actuator (`health`, `info`, `metrics`) + OpenAPI (`/v3/api-docs`, `/swagger-ui.html`) | 5 |
| `DocMind-Document-Management.postman_collection.json` | All 10 `DocumentController` endpoints + 5 negative/validation tests | 15 |
| `DocMind-AI-Chat-RAG.postman_collection.json` | All 6 `ChatController` endpoints (including multi-turn follow-up + SSE stream) + 4 negative/validation tests | 11 |

---

## 1. Import into Postman

1. Open Postman → click **Import**.
2. Drag and drop all four `*.json` files from `api-collection/`.
3. In the top-right environment selector, choose **DocMind Local**.
4. Verify `baseUrl` is set to:
   ```
   http://localhost:8081/docmind/api/v1
   ```
   (Change the port or host if your server runs elsewhere.)

---

## 2. Attaching Sample Files (`data/`)

Postman stores relative `src` references (`data/acmecloud-*`) inside the multipart upload requests. Depending on your Postman **Working Directory** setting:

- **Recommended:** Open Postman **Settings → General → Working directory** and set it to the repository root (`docmind-backend`).
- **Alternative:** Open each upload request → **Body → form-data** → re-select the file manually:
  - `01 - Upload Document (PDF + Metadata)` → `file`: `data/acmecloud-architecture-guide.pdf`
  - `02 - Batch Upload Documents` → `files`:
    - `data/acmecloud-security-policy.docx`
    - `data/acmecloud-onboarding-notes.txt`
    - `data/acmecloud-rag-faq.md`
    - `data/acmecloud-service-catalog.csv`
  - `ERR - Malformed Metadata JSON on Upload (400)` → `file`: `data/acmecloud-onboarding-notes.txt`

---

## 3. Recommended End-to-End Execution Order

1. **Health & Docs**
   - `Actuator Health` → confirm `status: "UP"`
   - `OpenAPI 3 JSON Specification` → confirm paths include `/documents` and `/chat/ask`
2. **Document Management (`Document Endpoints`)**
   - `01 - Upload Document (PDF + Metadata)` → saves `documentId` automatically
   - `02 - Batch Upload Documents` → ingests the remaining 4 sample formats
   - `03 - List Documents` → verify pagination and optional filters
   - `04 - Get Document Details`
   - `05 - List Document Chunks`
   - `06 - Semantic Search`
   - `07 - Update Document Metadata`
   - `08 - Reindex Document Embeddings`
   - *(Keep `09` and `10` until AFTER you finish testing AI Chat & RAG!)*
3. **AI Chat & RAG (`Chat & RAG Endpoints`)**
   - `01 - Ask RAG Question (New Conversation)` → saves `conversationId` automatically
   - `02 - Ask RAG Follow-Up` → reuses `conversationId` with bounded 10-message history
   - `03 - Stream RAG Answer (SSE)` → streams `metadata`, `token`, and `done` events
   - `04 - Direct LLM Chat (No RAG)` → verifies `sources: []`
   - `05 - List Conversations`
   - `06 - Get Conversation History`
   - `07 - Delete Conversation` → cleans up `conversationId`
4. **Cleanup & Negative Tests**
   - `Document Management → 09 - Delete Document Embeddings Only`
   - `Document Management → 10 - Delete Document & Embeddings`
   - Run both `Negative & Edge-Case Tests` folders to verify `400` and `404` `ApiResponse<Void>` error payloads (nested `error.errorCode`, `error.fieldErrors`, `success: false`) and `X-Trace-Id` propagation.

> **Unified Response Envelope (`ApiResponse<T>`):** All 15 JSON endpoints wrap their payload in `{ success, status, message, data, path, traceId, timestamp }` on success, or `{ success: false, status, message, error: { error, errorCode, fieldErrors }, path, traceId, timestamp }` on error. `POST /chat/stream` intentionally streams raw Server-Sent Events (`text/event-stream`).

---

## 4. Testing SSE Streaming (`POST /chat/stream`) in Postman

- The request sets `Accept: text/event-stream`.
- Spring emits named Server-Sent Events in order:
  1. `event:metadata` — JSON with `conversationId`, `model`, and retrieved `sources`
  2. `event:token` — incremental answer text chunks
  3. `event:done` — JSON with `conversationId`, persisted `messageId`, and `model`
  4. `event:error` — JSON with `errorCode` and safe `message` if retrieval or the LLM fails at runtime
- To watch chunks arrive live from a terminal:
  ```bash
  curl -N -X POST http://localhost:8081/docmind/api/v1/chat/stream \
    -H "Content-Type: application/json" \
    -H "Accept: text/event-stream" \
    -d '{"message":"Summarize AcmeCloud SLA and pgvector setup.","topK":5,"similarityThreshold":0.2}'
  ```

> **Note:** By default (`SPRING_PROFILES_ACTIVE=ollama`), embedding/chat endpoints call local Ollama (`http://localhost:11434/v1`, `llama3.2` + `nomic-embed-text`, 768 dims). If you switch to `dev`/`prod` (OpenAI), a funded `OPENAI_API_KEY` is required. When the AI backend is unreachable or rejects credentials/quota, the backend safely returns HTTP `502` (`VECTOR_STORE_ERROR` or `AI_SERVICE_ERROR`) — or emits an `event:error` frame on `/chat/stream`.
