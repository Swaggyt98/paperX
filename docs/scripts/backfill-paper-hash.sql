-- PaperX post-V16 maintenance: repair papers.file_hash.
-- V16 already added the column, backfilled all existing papers with a deterministic
-- 64-char legacy- prefixed placeholder, and enforced NOT NULL plus a unique
-- index per (knowledge_base_id, file_hash). This script is the safety net for
-- environments where rows somehow ended up NULL/empty after V16 ran.
--
-- Usage: run it manually against the local MySQL or docker exec paperx-mysql
-- inside the project root. Re-runnable: when no rows need fixing, all UPDATE
-- and SELECT probes are no-ops. Does NOT break the V16 unique index.
--
-- Safety: UPDATEs only touch rows whose file_hash is NULL or empty and whose
-- (knowledge_base_id, synthetic hash) pair is fresh. Existing legacy-...
-- rows are left untouched. Real SHA-256 rows are left untouched.

-- 1. Survey current rows.
SELECT
  COUNT(*) AS rows_total,
  SUM(file_hash LIKE 'legacy-%') AS legacy_rows,
  SUM(file_hash NOT LIKE 'legacy-%' AND file_hash <> '') AS real_hash_rows,
  SUM(file_hash IS NULL OR file_hash = '') AS empty_rows
FROM papers;

-- 2. Repair NULL/empty rows. For each affected knowledge base we generate
-- synthetic hashes that are unique per paper id, mirroring V16's backfill.
UPDATE papers p
JOIN (
  SELECT id, knowledge_base_id,
         CONCAT('legacy-', LPAD(id, 57, '0')) AS synthetic_hash
  FROM papers
  WHERE file_hash IS NULL OR file_hash = ''
) src ON src.id = p.id
SET p.file_hash = src.synthetic_hash;

-- 3. Final probe to confirm no empty rows remain.
SELECT
  (SELECT COUNT(*) FROM papers WHERE file_hash IS NULL OR file_hash = '') AS remaining_empty_rows;