# DocMind / AcmeCloud Sample Dataset

This directory contains five cohesive, valid sample documents representing the fictional **AcmeCloud Platform** powered by the **DocMind RAG Backend**. Every file exercises a distinct parser supported by DocMind (`PDF`, `DOCX`, `TXT`, `MD`, and `CSV`) and cross-references shared facts so you can test semantic search, multi-document RAG answers, and citation accuracy end to end.

## Sample Files

| File | Format | Size (bytes) | Parser Used | Key Facts Included |
| --- | --- | ---: | --- | --- |
| `acmecloud-architecture-guide.pdf` | PDF 1.6 (3 pages) | 6,470 | `PagePdfDocumentReader` (PDFBox) | Deployment regions (`us-east-1`, `eu-central-1`, `ap-south-1`), **99.95%** uptime SLA, RTO 5 min / RPO < 60s, PostgreSQL 17 + `pgvector` HNSW tuning (`m=16`, `ef_construction=64`, `ef_search=40/100`), API rate limits (60/120/30/240 rpm), OAuth 2.0 / OIDC JWT auth flow (15-min TTL, 7-day refresh) |
| `acmecloud-security-policy.docx` | OOXML DOCX | 4,265 | `TikaDocumentReader` (Apache Tika) | **AES-256-GCM** encryption at rest, **TLS 1.3** in transit, **90-day** KMS key rotation (4-hr emergency), **15-minute** SEV-1 incident acknowledgement SLA, **7-year** SOC 2 Type II audit log retention, ingestion & prompt-injection controls |
| `acmecloud-onboarding-notes.txt` | Plain Text (UTF-8) | 4,584 | `TextReader` (UTF-8) | Local setup checklist (JDK 21, Maven, Docker, `.env`, `init.sql`), Windows `Asia/Calcutta` timezone note, first-week tasks, `.example.com` team contacts, 4-step incident escalation playbook, PR conventions |
| `acmecloud-rag-faq.md` | Markdown (UTF-8) | 6,085 | `TextReader` (UTF-8) | `TokenTextSplitter` (`chunk-size=500`, `chunk-overlap=50`), `text-embedding-3-small` (1536 dims), `similarityThreshold` guidance, RFC-4180 CSV chunking, `<context>...</context>` prompt-injection safety, reserved metadata keys, troubleshooting `415` / `502` / `FAILED` |
| `acmecloud-service-catalog.csv` | CSV (RFC-4180, 18 rows) | 2,531 | Header-aware CSV parser | 18 AcmeCloud microservices (`service_name,owner_team,tier,port,region,sla_percent,database,notes`) including quoted commas in `notes` to exercise RFC-4180 parsing |

## Suggested Test Queries

Use these queries with `POST /docmind/api/v1/documents/search`, `POST /docmind/api/v1/chat/ask`, or `POST /docmind/api/v1/chat/stream` after uploading the files:

1. **Single-document (PDF):** *"What are AcmeCloud's deployment regions, RTO/RPO targets, and pgvector HNSW tuning parameters?"*
   - Expected facts: `us-east-1`, `eu-central-1`, `ap-south-1`; RTO 5 min, RPO < 60s; `m=16`, `ef_construction=64`, `ef_search=40` (default) / `100` (high recall).
2. **Single-document (DOCX):** *"What encryption standards, key rotation interval, and audit log retention period are required by security policy?"*
   - Expected facts: AES-256-GCM at rest, TLS 1.3 in transit, 90-day KMS key rotation, 7-year SOC 2 Type II retention.
3. **Single-document (TXT):** *"Who should I contact for a SEV-1 outage, and what is the first-week onboarding task on Day 3?"*
   - Expected facts: `platform-oncall@acmecloud.example.com` and `security@acmecloud.example.com` (15-min SLA); Day 3 is testing semantic search (`POST /documents/search`).
4. **Single-document (MD):** *"How does DocMind protect against prompt injection inside retrieved documents, and which metadata keys are reserved?"*
   - Expected facts: 2000-char chunk cap, case-insensitive `<context>`/`</context>` tag neutralization, untrusted-data framing; reserved keys `documentId`, `filename`, `contentType`, `fileExtension`, `chunkIndex`, `uploadedAt`.
5. **Single-document (CSV):** *"Which tier-1 services run in `eu-central-1` or use PostgreSQL 17 + pgvector, and what ports do they listen on?"*
   - Expected facts: `docmind-backend` (8081, `us-east-1`, pgvector), `dr-replicator` (8096, `eu-central-1`, pgvector), `tenant-admin-api` (8095), `kms-proxy` (8086), etc.
6. **Cross-document synthesis (PDF + DOCX + CSV):** *"Compare DocMind's SLA, authentication flow, and rate limits across the architecture guide, security policy, and service catalog."*
   - Expected citations spanning `acmecloud-architecture-guide.pdf`, `acmecloud-security-policy.docx`, and `acmecloud-service-catalog.csv`.

## Quick Upload Examples

```bash
# Single PDF upload with custom metadata
curl -X POST "http://localhost:8081/docmind/api/v1/documents" \
  -F "file=@data/acmecloud-architecture-guide.pdf" \
  -F 'metadata={"department":"platform","product":"acmecloud"}'

# Batch upload of all remaining sample files
curl -X POST "http://localhost:8081/docmind/api/v1/documents/batch" \
  -F "files=@data/acmecloud-security-policy.docx" \
  -F "files=@data/acmecloud-onboarding-notes.txt" \
  -F "files=@data/acmecloud-rag-faq.md" \
  -F "files=@data/acmecloud-service-catalog.csv"
```

> **Note:** All email addresses use the reserved `.example.com` placeholder domain. No real secrets or customer data are included in this directory.
