-- Runs automatically once when PostgreSQL initializes an empty data directory.
-- Enables extensions and built-in functions needed for Spring AI PgVector RAG:
--   - vector:     vector data type, HNSW/IVFFlat indexes, distance functions
--                 (cosine_distance, l2_distance, inner_product, vector_dims, etc.)
--   - hstore:     key-value metadata storage used by Spring AI PgVectorStore
--   - uuid-ossp:  UUID generation functions (uuid_generate_v4, etc.)
--   - pg_trgm:    trigram similarity functions for hybrid keyword + vector search

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS hstore;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS pg_trgm;
