### Task 3: Immutable QA citation location snapshots

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/qa/QaRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/citation/CitationRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/citation/CitationService.java`
- Modify: `main/backend/src/main/java/com/paperx/citation/CitationResponse.java`
- Modify: `main/backend/src/test/java/com/paperx/qa/QaMessageApiTest.java`
- Modify: `main/backend/src/test/java/com/paperx/citation/CitationApiTest.java`

**Interfaces:**
- Consumes: validated paragraph `location_json` from Task 2。
- Produces: `GET /api/v1/citations/{citationId}` with nullable `PdfLocation location` copied from `qa_citations.location_json`。

- [ ] **Step 1: Write failing snapshot tests**

Insert a paragraph with location A, generate an answer citation, then update the paragraph to location B. Assert the stored citation and API still return A:

```java
assertThat(objectMapper.readTree(jdbcTemplate.queryForObject(
        "select location_json from qa_citations where message_id=?",
        String.class, messageId))).isEqualTo(locationA);

mockMvc.perform(get("/api/v1/citations/{id}", citationId)
        .header("Authorization", "Bearer " + token))
        .andExpect(jsonPath("$.location.lineRects[0][0]").value(72.0));
```

Keep existing owner/other-user assertions and add `jsonPath("$.location").doesNotExist()` for a citation whose snapshot is SQL NULL.

- [ ] **Step 2: Run the citation tests and verify the current query returns paragraph state**

Run `mvn '-Dtest=QaMessageApiTest,CitationApiTest' test`.

Expected: FAIL because the old repository stores/selects `bbox_json` and `CitationRepository` reads `pp` instead of the citation snapshot.

- [ ] **Step 3: Rename QA internal records and copy `location_json` during insert**

Change `ParagraphCandidate` and `ValidatedCitation` property `bboxJson` to `locationJson`. Use:

```sql
select pp.id as paragraph_id, pp.page_no, pp.text, pp.location_json,
       p.id as paper_id, p.original_filename
```

and:

```sql
insert into qa_citations
(message_id, paper_id, paragraph_id, page_no, quote_text, location_json, support_claim, citation_label)
values (?, ?, ?, ?, ?, cast(? as json), ?, ?)
```

- [ ] **Step 4: Return the citation-owned snapshot**

`CitationRepository.find` must select `c.quote_text` and `c.location_json`, while retaining the paragraph join only for same-paper and ownership integrity. Return:

```java
public record CitationResponse(
        Long citationId,
        String quoteText,
        Long paperId,
        String paperTitle,
        Long paragraphId,
        Integer pageNo,
        PdfLocation location
) {}
```

Deserialize with `objectMapper.readValue(locationJson, PdfLocation.class)`; a malformed stored value throws `IllegalStateException("Stored citation location is invalid.", exception)`.

- [ ] **Step 5: Run QA/citation tests and commit**

Run `mvn '-Dtest=QaMessageApiTest,CitationApiTest,QaSessionApiTest' test`.

Expected: PASS, including snapshot immutability and cross-user rejection.

Commit:

```powershell
git add main/backend/src/main/java/com/paperx/qa main/backend/src/main/java/com/paperx/citation main/backend/src/test/java/com/paperx/qa main/backend/src/test/java/com/paperx/citation
git commit -m "feat(citation): snapshot line-level PDF locations"
```

---

