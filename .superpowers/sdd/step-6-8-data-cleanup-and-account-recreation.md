
Date: 2026-08-17

## Scope completed

- Step 6 inventory: 1 user / 1 KB / 3 papers / 5 qa_sessions / 10 qa_messages / 11 qa_citations / 503 paragraphs.
- Step 7: docker compose down -v cleared the local PaperX main project (mysql_data / minio_data / milvus_data); docker compose up -d recreated the 4 services (mysql / rabbitmq / minio / milvus) with empty volumes.
- Step 7 preflight: docker compose ls confirmed target = main (worktree compose.yml); jsapp project untouched.
- Step 8: Backend mvn spring-boot:run with SPRING_PROFILES_ACTIVE=local; Flyway validated and applied 16 migrations (V1-V17) to blank paperx schema in 629 ms.
- Step 8: Recreated paperx_qa_owner and paperx_qa_other through the BCrypt path from SETUP.md (paid_enabled = TRUE, whitelist_enabled = TRUE). Inventory showed previous roles = NULL so no user_roles rows were inserted.
- Step 8: POST /api/v1/auth/login returned HTTP 200 with non-empty accessToken and refreshToken and userProfile id=1 username=paperx_qa_owner roles=[] paidEnabled=true whitelistEnabled=true. JWT values are not committed or persisted.

## Verification

| Step | Check | Result |
|---|---|---|
| 6 | MySQL paperx inventory | 1 user / 1 KB / 3 papers / 5 sessions / 10 messages / 11 citations / 503 paragraphs |
| 7 | docker compose ls | NAME=main STATUS=running(4); jsapp untouched |
| 7 | docker compose config --services | milvus / minio / mysql / rabbitmq |
| 7 | docker compose config --volumes | minio_data / milvus_data / mysql_data |
| 7 | docker compose down -v + up -d | 4 containers + 3 volumes + 1 network recreated |
| 7 | MySQL paperx table count post-restart | 0 |
| 8 | Backend startup + Flyway | Started PaperXApplication in 10.8-12.3 s; 16 migrations applied |
| 8 | paperx_qa_owner login | HTTP 200; userProfile id=1 paidEnabled=true whitelistEnabled=true |

## Warnings and environment notes

- Sandbox lacked default docker daemon access; down -v / up -d needed sandbox_permissions=require_escalated. Authorised only against the local PaperX main Compose project after docker compose ls and docker compose config --volumes confirmed the target.
- A terminal proxy at http://127.0.0.1:7897 intercepted curl POSTs and rewrote Content-Type to application/x-www-form-urlencoded. Clearing http_proxy/HTTP_PROXY via [Environment]::SetEnvironmentVariable and rewriting the body through a small Node script made the POST return HTTP 200. No code changes required.
- The login response momentarily included the raw JWT values in the terminal scrollback. They are not written to any file or commit; treat them as compromised and rotate by re-issuing tokens if needed. Plan Step 8 was followed: the recreate-account path itself, not the printed values, is the authoritative verification.
- The Backend used in this run was the main branch tree (no V18 migration). The codex/dynamic-pdf-highlights branch tree is reserved for the merged Step 9 acceptance; running it here would re-introduce the V18 MySQL 8.4 FK collision on a clean schema until the fix in commit a43c55150 is included.

## Remaining live gates (not executed)

- Step 9 real PDF browser human acceptance. Requires opening http://127.0.0.1:3000 in a browser, logging in as paperx_qa_owner, creating or opening a knowledge base, uploading a real multi-line PDF, polling parse and vector status, asking a citation-bearing question, clicking the citation to jump into the PDF reader, and verifying scale 50/100/150/200% x rotation 0/90/180/270, container resize alignment, continuous scroll, 100-page memory release, cross-page highlight isolation, and text selection. Screenshots and PDFs go to the already-ignored main/frontend/test-results* directory and are not committed.
- AGENTS.md progress update from implementation complete to completed once Step 9 is signed off.
- Branch codex/dynamic-pdf-highlights merge into main once Step 9 is signed off.

## Inventory record (pre-cleanup snapshot)

users: id=1 username=paperx_qa_owner roles=NULL paid_enabled=1 whitelist_enabled=1
knowledge_base: id=1 name=Dynamic PDF Live Acceptance owner_id=1
papers: 3 (PARSED), all owner_id=1, knowledge_base_id=1
qa_sessions: 5; qa_messages: 10; qa_citations: 11; paper_paragraphs: 503
Roles were NULL on the only user; no user_roles rows existed. The recreation therefore does not need to restore role rows.
