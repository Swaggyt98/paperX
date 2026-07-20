# Task 4 Report: Backend QA Schema, Sessions, and History API

## Status

Completed on 2026-07-20. Implemented only Task 4: Flyway QA persistence schema, authenticated session creation/list/detail APIs, current-user/current-knowledge-base ownership checks, validation, stable errors, history ordering, and the seven answer-mode wire values. No AI client, question submission, answer/citation persistence, fallback, async QA, or citation endpoint was added.

## Files

- Added `main/backend/src/main/resources/db/migration/V10__qa_schema.sql`.
- Added QA request/response/access/enum/exception records and `QaRepository`, `QaSessionService`, `QaController` under `main/backend/src/main/java/com/paperx/qa/`.
- Added `main/backend/src/main/java/com/paperx/knowledgebase/KnowledgeBaseForbiddenException.java` so Task 4 can return the required stable `KB_FORBIDDEN` body.
- Updated `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`.
- Added `main/backend/src/test/java/com/paperx/qa/QaSessionApiTest.java` with 12 tests.

## RED Evidence

| Command | Exact result |
| --- | --- |
| `cd main/backend; mvn -Dtest=QaSessionApiTest test` | Exit 1; 10 tests, 0 failures, 10 errors. Expected cause: V10 did not exist, so setup failed on missing `retrieval_records`. |
| `cd main/backend; mvn -Dtest=QaSessionApiTest test` after adding the enum wire-contract test | Exit 1 during `testCompile`; three missing-symbol errors for `QaAnswerMode`. |
| `cd main/backend; mvn -Dtest=QaSessionApiTest#rejectsSessionWhoseKnowledgeBaseIsNoLongerOwnedBySessionUser test` with the current-KB-owner guard deliberately removed | Exit 1; 1 test, 1 failure, 0 errors; expected 403 but received 200. |

## GREEN and Full-Suite Evidence

| Command | Exact result |
| --- | --- |
| `cd main/backend; mvn -Dtest=QaSessionApiTest test` | Exit 0; 12 tests, 0 failures, 0 errors, 0 skipped; `BUILD SUCCESS`, 13.925 s. |
| `cd main/backend; mvn test` | Exit 0; 42 tests, 0 failures, 0 errors, 0 skipped; `BUILD SUCCESS`, 15.612 s. |

## Self-Review

- Flyway: verified the exact four-table schema against MySQL `SHOW CREATE TABLE`; required composite indexes, two unique constraints, all FKs, and specified delete cascades are present.
- Transactions: create is transactional; list/get/`requireOwned` are read-only transactions; Task 5 long-running AI work is absent.
- Ownership/IDOR: all routes inherit JWT authentication; create/list first resolve the KB and return `KB_FORBIDDEN` for another owner; get distinguishes unknown session (404) from another owner's session (403) exactly as specified and also rechecks the KB's current owner.
- Ordering/API: list is intentionally unpaginated for Task 4 and ordered by `updated_at desc, id desc`; messages use `created_at, id`; create returns only `sessionId`; list returns `list/total`; detail returns `session/messages`, with empty per-message `citations` until Task 5.
- SQL is parameterized. QA test teardown leaves zero sessions. Search confirmed no Task 5 AI, answer persistence, fallback, RabbitMQ, or citation-service code leaked into this task.

## Concerns

- Existing Maven output still contains the repository's Mockito dynamic-agent warnings, Flyway's MySQL 8.4 support warning, and the intentional Rabbit publish-failure test log; all 42 tests pass.
- `AGENTS.md` progress was not changed because the overall QA/Agent MVP remains incomplete; this commit completes only its Task 4 backend slice.
