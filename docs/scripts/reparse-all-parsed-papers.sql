-- PaperX AI 解析器 bbox 提取与全量重解析（一次性脚本）
-- 适用：2026-07-27 AI parser bbox 修补（commit ef72bc541 前所有论文 paper_paragraphs.bbox_json 都是 NULL）
-- 用途：给所有 PARSED 论文重新触发解析任务，让 AI Worker 用新 parser（含 bbox 提取）重写 paper_paragraphs.bbox_json
-- 注意：
--   1. 不需要重传 PDF（MinIO 对象还在）
--   2. Embedding 链路不重跑（Milvus 向量基于 chunk text，与 bbox 无关）
--   3. AI Worker 必须启动才会消费 RabbitMQ 任务
--   4. 解析是异步任务，157 篇论文可能需要几分钟到十几分钟处理

-- 1. 插入新的 PENDING 解析任务
INSERT INTO paper_parse_tasks (paper_id, status, created_at)
SELECT p.id, 'PENDING', current_timestamp
FROM papers p
WHERE p.status = 'PARSED'
  AND NOT EXISTS (
    SELECT 1 FROM paper_parse_tasks t
    WHERE t.paper_id = p.id AND t.status = 'PENDING'
  );

-- 2. 查看待解析数量
SELECT COUNT(*) AS pending_count
FROM paper_parse_tasks
WHERE status = 'PENDING';

-- 3. 处理完成后查看 bbox_json 填充情况
SELECT
  (SELECT COUNT(*) FROM paper_paragraphs) AS total_paragraphs,
  (SELECT COUNT(*) FROM paper_paragraphs WHERE bbox_json IS NOT NULL) AS with_bbox,
  (SELECT COUNT(*) FROM paper_paragraphs WHERE bbox_json IS NULL) AS without_bbox;

-- 4. 查看解析任务状态分布
SELECT status, COUNT(*) AS task_count
FROM paper_parse_tasks
GROUP BY status;