-- V18: per-paper tags for the MVP 标签与分类管理 feature.
--
-- * papers.tags_json stores a JSON array of free-form tag strings, mirroring
--   knowledge_bases.tags_json. The default is an empty array so the column
--   is NOT NULL-safe for legacy rows AND for test fixtures that omit the
--   column entirely.
-- * knowledge_bases.tags_json keeps its existing NOT NULL contract; we
--   add a JSON_ARRAY() default to align insert behaviour and remove the
--   test-fixture friction that came from FORCED column values. The
--   KnowledgeBaseRepository create path always supplies the column, so
--   the default is a backstop rather than a behavioural change.
-- * PaperRepository serialises tags via Jackson, matching
--   KnowledgeBaseRepository.

alter table papers
    add column tags_json json not null;

update papers
set tags_json = json_array()
where tags_json is null;

alter table papers
    alter column tags_json set default (json_array());

alter table knowledge_bases
    alter column tags_json set default (json_array());