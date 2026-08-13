# Task 3: Immutable QA citation location snapshots

Date: 2026-08-13

## Scope

- QA copies validated `paper_paragraphs.location_json` into `qa_citations.location_json` when it saves an answer citation.
- Citation detail reads `qa_citations.quote_text` and `qa_citations.location_json`; the paragraph join remains solely for same-paper integrity and ownership isolation.
- The API exposes nullable `PdfLocation location` and omits it when the stored JSON value is SQL `NULL`.

## TDD evidence

- RED: `mvn '-Dtest=QaMessageApiTest,CitationApiTest' test` failed before production changes. QA citation creation returned `502` from the removed `pp.bbox_json` query, and citation detail failed with `BadSqlGrammarException` from `pp.bbox_json`.
- GREEN: `mvn '-Dtest=QaMessageApiTest,CitationApiTest,QaSessionApiTest' test` completed with 41 tests, 0 failures, 0 errors.
- Full regression: `mvn test` completed with 211 tests, 0 failures, 0 errors.

## Tests added or updated

- Answer creation stores location snapshot A; after paragraph location changes to B, both SQL and `GET /api/v1/citations/{id}` still return A.
- Citation detail uses its own stored text and location rather than mutable paragraph data.
- A SQL `NULL` citation snapshot omits `location`; existing other-user access rejection remains covered.

## Files changed

- `main/backend/src/main/java/com/paperx/qa/QaRepository.java`
- `main/backend/src/main/java/com/paperx/citation/CitationRepository.java`
- `main/backend/src/main/java/com/paperx/citation/CitationService.java`
- `main/backend/src/main/java/com/paperx/citation/CitationResponse.java`
- `main/backend/src/test/java/com/paperx/qa/QaMessageApiTest.java`
- `main/backend/src/test/java/com/paperx/citation/CitationApiTest.java`

## Concerns

- No functional concerns found. Maven retains pre-existing warnings about Mockito dynamic agent loading, deprecated test mocks, and Flyway's MySQL 8.4 support notice; none caused test failures.
