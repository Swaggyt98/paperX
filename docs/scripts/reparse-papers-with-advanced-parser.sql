-- docs/scripts/reparse-papers-with-advanced-parser.sql
-- 论文一键 reparse 走 Docling 主路径；不影响 Embedding / Milvus 数据。
-- 用法：mysql paperx < reparse-papers-with-advanced-parser.sql

INSERT INTO paper_parse_tasks (paper_id, status, created_at)
SELECT p.id, 'PENDING', NOW(3)
FROM papers p
WHERE p.status = 'PARSED';
