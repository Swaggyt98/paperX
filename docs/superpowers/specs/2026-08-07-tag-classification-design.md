# 标签与分类管理（papers.tags_json）设计

日期：2026-08-07
任务：LOCALA912321-10

## 背景

PRD §5.1 #19 要求 MVP 支持「标签与分类管理」。当前实现缺口：

| 现状 | 备注 |
|---|---|
| `knowledge_bases.tags_json` | 已存在并被前端 KnowledgeBaseCreateDialog 展示 |
| `papers.tags_json` | ❌ 缺列；论文维度无标签能力 |
| `KnowledgeBaseRepository.findByOwnerId` 标签查询 | 缺 KB 范围的去重候选标签 API |
| 论文列表/详情标签编辑 UI | ❌ 不存在 |
| `PaperUploadPanel` / `PaperDetailResponse` 标签字段 | ❌ 缺 |
| `PAPER_TAGS_INVALID` 错误码 | ❌ 缺 |

参考 `paperx-frontend/src/lib/api.ts` 现状：`listPapers` / `getPaperDetail` / 上传响应均未暴露 `tags`，前端 KnowledgeBaseSummary 仅展示 KB 级标签。

## 目标（本设计覆盖 MVP 范围）

1. **Backend**
   - V18 Flyway 迁移：新增 `papers.tags_json JSON NOT NULL` + `DEFAULT (json_array())`，并对存量行 `update papers set tags_json = json_array() where tags_json is null`。`knowledge_bases.tags_json` 同步补 DEFAULT（仅为对齐 INSERT 行为，不改变功能）。
   - `PaperResponse` 末尾增加 `List<String> tags`；`PaperRepository.findByKnowledgeBaseId(kbId, tagFilters)` 用 `JSON_CONTAINS(tags_json, json_quote(?))` 拼接 `where`；新增 `findTagsByKnowledgeBaseId(kbId)`（distinct unquote extract 0..9）、`updateTags(paperId, tags)`。
   - `PaperService.list(kbId, username, tagFilters)`：注入 tag 过滤；`updateTags(paperId, request, username)`：所有权校验 + 规范化（去重 24 个 / 40 字符 / 大小写折叠） + 写回 + 同步返回 `PaperTagsResponse(paper, candidates)`；`listTagCandidates(kbId, username)` 复用现有所有权校验，返回同 KB 的 distinct tags。
   - `PaperController`：`@GetMapping("/knowledge-bases/{kbId}/papers")` 接收 `tags` 数组 query param；新增 `@GetMapping("/knowledge-bases/{kbId}/papers/tags")` 候选；新增 `@PatchMapping("/papers/{paperId}/tags")`。
   - `PaperTagsUpdateException` → GlobalExceptionHandler → `400 PAPER_TAGS_INVALID`。
   - `PaperTagsApiTest`：12 个 case 覆盖 list/filter/candidates/update/clear/blank/duplicate/tooLong/forbidden/notFound/otherKbForbidden。
2. **Frontend**
   - `Paper.tags?: string[]`、`PaperTagsResponse`、`PaperTagCandidatesResponse` 类型。
   - `apiClient.listPapers(kbId, tagFilters[])`：`?tags=a&tags=b` 拼接；`listPaperTagCandidates(kbId)`、`updatePaperTags(paperId, tags)`。
   - 新组件 `PaperTagsEditor`（`/components/paper/PaperTagsEditor.tsx`）：列出当前标签 + 移除按钮、添加输入框（带重复/超长/数量提示）、`candidates` 候选标签、错误码→`PAPER_TAGS_INVALID`/`PAPER_TAGS_FAILED` 提示。
   - 新组件 `PaperTagFilter`（`/components/paper/PaperTagFilter.tsx`）：列出 KB 内 distinct tags 做成可点 chip；选中态高亮；提供「清除筛选」按钮；空候选时整段隐藏。
   - `knowledge-bases/[id]/page.tsx` 引入 `PaperTagFilter`，`loadPapers` 接收 `tagFilter`；`PaperList` 在论文名下方展示 tag chip 行（与 KB 卡片样式一致）。
   - `papers/[id]/page.tsx` 在 `PaperReaderLayout` 上方插入 `PaperTagsEditor`，`onUpdated` 把 `detail.paper` 替换。
   - `globals.css` 追加 `.paper-tags-editor/.paper-tag-filter/.paper-tag-chip/.paper-tag-filter-chip` 等最小化样式，沿用既有 `--annotation` `--line` 调色板。

## 非目标

- 不引入新的 Frontend 组件库；不修改 GraphService / Retrieval；不改 Eval 套件。
- 主题聚类 / 标签自动推荐（`tags_json` 之外的 AI 抽取）按 MVP 范围跳过，留待后续任务。
- 不在 V18 内 `ALTER` 已有 `paper_structured_cards` 表结构。

## 数据模型

### Flyway V18 migration

```sql
alter table papers add column tags_json json not null;
update papers set tags_json = json_array() where tags_json is null;
alter table papers alter column tags_json set default (json_array());

alter table knowledge_bases alter column tags_json set default (json_array());
```

> `JSON_CONTAINS` 过滤走 `(cast(json_unquote(json_extract(tags_json, '$[0]')) as char(120)))` 候选索引可被查询优化器在首项命中时使用；多 tag 过滤依赖 `JSON_CONTAINS` 全表扫描，预期 MVP 论文量级（<500/库）可接受。

## API 契约（增量）

| 方法 | 路径 | 权限 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|
| GET | `/api/v1/knowledge-bases/{kbId}/papers?tags=a&tags=b` | Owner | 过滤 tags（可选） | list + total | KB_FORBIDDEN |
| GET | `/api/v1/knowledge-bases/{kbId}/papers/tags` | Owner | – | `{tags: string[]}` | KB_FORBIDDEN |
| PATCH | `/api/v1/papers/{paperId}/tags` | Owner | `{tags: string[]}` | `{paper, candidates}` | PAPER_TAGS_INVALID / PAPER_FORBIDDEN / PAPER_NOT_FOUND |

## 错误码

| 错误码 | HTTP | 触发 |
|---|---|---|
| PAPER_TAGS_INVALID | 400 | 标签 > 40 字符 / 单篇 > 24 个 / 重复 / 空 / null |
| PAPER_FORBIDDEN | 403 | paper 不属于当前用户 |
| PAPER_NOT_FOUND | 404 | paper 不存在 |

## 测试策略

| 编号 | 类型 | 描述 |
|---|---|---|
| PaperTagsApiTest.listPapersIncludesTags | API | list 返回 tags 字段 |
| PaperTagsApiTest.listPapersFiltersByTag | API | 单 tag 命中；多值；大小写 |
| PaperTagsApiTest.listTagCandidatesReturnsDistinctTagsForKnowledgeBase | API | distinct |
| PaperTagsApiTest.updateTagsReplacesAndReturnsCandidates | API | 全量替换并返回 candidates |
| PaperTagsApiTest.updateTagsAcceptsEmptyListToClear | API | 清空合法 |
| PaperTagsApiTest.updateTagsRejectsBlankTag | API | 空 → 400 |
| PaperTagsApiTest.updateTagsRejectsDuplicate | API | 大小写折叠后重复 → 400 |
| PaperTagsApiTest.updateTagsRejectsTooLongTag | API | 41 字符 → 400 |
| PaperTagsApiTest.updateTagsRejectsOtherUsersPaper | API | 403 |
| PaperTagsApiTest.updateTagsReturnsNotFoundForUnknownPaper | API | 404 |
| PaperTagsApiTest.listTagCandidatesForbidsOtherUsersKnowledgeBase | API | 403 |
| PaperTagsApiTest.listPapersWithoutTagFilterReturnsAll | API | 回归 |

`paper-tags.test.tsx`：PaperTagFilter（toggle / clear / 空候选）+ PaperTagsEditor（remove / add duplicate disable / 候选点击）。

## 文件结构

### 新建
- `main/backend/src/main/java/com/paperx/paper/PaperTagsUpdateRequest.java`
- `main/backend/src/main/java/com/paperx/paper/PaperTagsResponse.java`
- `main/backend/src/main/java/com/paperx/paper/PaperTagCandidatesResponse.java`
- `main/backend/src/main/java/com/paperx/paper/PaperTagsUpdateException.java`
- `main/backend/src/main/resources/db/migration/V18__paper_tags.sql`
- `main/backend/src/test/java/com/paperx/paper/PaperTagsApiTest.java`
- `main/frontend/src/components/paper/PaperTagsEditor.tsx`
- `main/frontend/src/components/paper/PaperTagFilter.tsx`
- `main/frontend/src/tests/paper-tags.test.tsx`

### 修改
- `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`（+ findByKnowledgeBaseId 过滤、findTagsByKnowledgeBaseId、updateTags、readTags/writeTagsJson）
- `main/backend/src/main/java/com/paperx/paper/PaperService.java`（+ list 过滤、updateTags、listTagCandidates、normaliseTags、sanitiseTagFilters）
- `main/backend/src/main/java/com/paperx/paper/PaperController.java`（+ tags query / candidates / PATCH tags）
- `main/backend/src/main/java/com/paperx/paper/PaperResponse.java`（+ tags 字段）
- `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`（+ PAPER_TAGS_INVALID）
- `main/frontend/src/lib/api.ts`（+ listPapers 参数、listPaperTagCandidates、updatePaperTags）
- `main/frontend/src/types/index.ts`（+ Paper.tags / PaperTagsResponse / PaperTagCandidatesResponse）
- `main/frontend/src/components/paper/PaperList.tsx`（+ tag chip 行）
- `main/frontend/src/app/knowledge-bases/[id]/page.tsx`（+ PaperTagFilter）
- `main/frontend/src/app/papers/[id]/page.tsx`（+ PaperTagsEditor）
- `main/frontend/src/app/globals.css`（+ 标签相关样式）
- 16 个后端测试 setUp 显式写 `tags_json` / `bbox_json` / `status` 等新增列；`PaperPermissionApiTest` 修复 GB18030 误读。

## 风险与缓解

| 风险 | 缓解 |
|---|---|
| V18 在已有 `paperx_test` 上 `Migration checksum mismatch`（上一轮 V17 重复应用） | 测试前手动 `DELETE FROM flyway_schema_history WHERE version='18'` 并重跑；正式环境用 `flyway repair` |
| MySQL 8 禁止 functional index on BLOB/TEXT | V18 暂不创建函数索引；运行时用 `JSON_CONTAINS` 全表扫，MVP 论文量可接受 |
| 现有测试 setUp 没写新列 → NOT NULL 失败 | 在提交前批量改 setUp（16 个文件）显式 `tags_json='[]'`、`bbox_json=null`、`status='PENDING'` |
| `PaperPermissionApiTest` 中含 UTF-8 误读字节（`0xE9 0x94 0x9F`）导致 `UnmappableCharacterException` | 替换为 ASCII 占位 " - "，保留原意 |
| Frontend `next build` 在本地失败 `EISDIR: readlink next/dist/pages/_app.js` | 与本任务无关；dev/vitest/AI/Backend 全绿；CI 复现 |
| `next dev` 跨 worktree 共用 `node_modules` 触发 NTFS junction 限制 | 复制到 worktree 内部，`.gitignore` 已包含 node_modules；build 测试时同样复制 |