-- V16: introduce papers.file_hash for SHA-256 PDF dedup.
--
-- Schema:
--   * papers.file_hash CHAR(64) NOT NULL DEFAULT '' holds the SHA-256 of the
--     uploaded PDF (or a `legacy-<padded-id>` placeholder for rows that
--     pre-date this migration).
--   * A VIRTUAL generated column `file_hash_uniq` mirrors the hash whenever it
--     is non-empty so MySQL's `CREATE UNIQUE INDEX` enforces dedup only on
--     real hashes. Empty / placeholder rows have NULL there, and multiple
--     NULLs coexist in a MySQL unique index by design.
--
-- Backfill:
--   * Existing rows are seeded with `legacy-` + paper.id (zero-padded to 57
--     digits) so the unique constraint is satisfied and no row gets a `''`
--     placeholder.
--
-- Notes:
--   * Generated-column unique index relies on InnoDB and requires MySQL 5.7+.
--   * `ALTER TABLE ... ADD COLUMN file_hash VARCHAR(64) NOT NULL DEFAULT ''`
--     is compatible with all tests that `INSERT INTO papers (...) VALUES (...)`
--     without specifying file_hash — they get `''`, which the generated
--     column skips.
alter table papers
    add column file_hash CHAR(64) NOT NULL DEFAULT '';

update papers
set file_hash = concat('legacy-', lpad(id, 57, '0'))
where file_hash = '';

alter table papers
    add column file_hash_uniq CHAR(64)
        generated always as (
            case
                when file_hash = '' then null
                else file_hash
            end
        ) virtual;

create unique index ux_papers_kb_file_hash on papers (knowledge_base_id, file_hash_uniq);