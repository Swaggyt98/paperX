# PDF Parser v2 — Acceptance Report (Stage 4 end-stage)

- Branch: `codex/pdf-parser-v2`
- Baseline (task start): Backend 240/240; AI service 401/1; Frontend 124/124.
- Stage 4 Tasks 4.1–4.6 completed in this batch (commits `2fdc93e8b`…`b175a0613`).
- Date: 2026-08-19

## Stage 4 commits (6 tasks / 6 commits)

```
2fdc93e8b feat(scripts): one-click reparse papers via Docling main path
d8fced789 docs(agents): pin PDF input scope to research papers; parser=MinerU->Docling
fb1234669 docs(tdd): change primary parser candidate from MinerU to Docling
8bd3a1e47 docs(setup): add Docling installation for advanced PDF parser
b175a0613 test(eval): AI-EVAL-001 citation kind hit rate scaffold + report template
```

(plus this acceptance commit `docs(eval): finalize PDF parser v2 acceptance report`)

## Full `git log --oneline refs/heads/main..HEAD`

```
b175a0613 test(eval): AI-EVAL-001 citation kind hit rate scaffold + report template
8bd3a1e47 docs(setup): add Docling installation for advanced PDF parser
fb1234669 docs(tdd): change primary parser candidate from MinerU to Docling
d8fced789 docs(agents): pin PDF input scope to research papers; parser=MinerU->Docling
2fdc93e8b feat(scripts): one-click reparse papers via Docling main path
b37015b70 feat(frontend): PaperReaderLayout dispatches by citation kind
889aa3eb9 feat(frontend): TableCitationPopover + FormulaCitationTooltip (KaTeX)
3d0a7a666 build(deps): add katex for formula rendering
ff1010594 feat(frontend): CitationCard kind icon (PARAGRAPH/TABLE/FIGURE/FORMULA)
552e9a596 feat(frontend): types + api for parsed artifacts and citation kind
ff1501daa test(deletion): confirm V20 artifact cascade on paper delete
6031004c6 feat(citation): CitationKind enum + service supports 4 kinds
632285786 feat(backend): paper service parse callback + etag idempotent persist
e11afd219 feat(backend): persist parsed artifacts via replaceParsedArtifacts
e4eb87b23 feat(backend): callback DTOs for parsed artifacts
20b1e26fd feat(db): V20 parsed artifacts tables + paper_paragraphs + qa_citations
a19b70f57 chore(parser): drop unused detect_scanned import from worker
7694ca330 build(deps): pin docling + pdfplumber for advanced PDF parser
14df23dd7 feat(parser): worker scanned gate + fallback chain + etag idempotency
053114c83 feat(parser): reserve MinerUParser stub as future top-tier entry
74cd5f00c chore(parser): drop dead TYPE_CHECKING boilerplate in docling_parser
91017ed4b feat(parser): DoclingParser main path with lazy import
8756489e1 feat(parser): add pdfplumber fallback parser
9dac92a9c feat(parser): scanned gate via PyMuPDF text density + image ratio
2c4fbe6fb test(parser): lock ParserProvider protocol for runtime isinstance
afe5e3304 feat(parser): add tables/formulas/figures + parser_used to DocumentParseResult
```

## Residue gates

```
$ rg -n "throw new NotImplementedError" main/ai-service/app/parser/
(no matches)

$ rg -n "NotImplementedError" main/ai-service/app/parser/
main/ai-service/app/parser/mineru_parser_stub.py:11:        raise NotImplementedError(

$ rg -n "MinerU" main/ai-service/app/parser/
main/ai-service/app/parser/mineru_parser_stub.py:1:"""MinerUParser 接口占位：未来顶配解析器升级入口。
main/ai-service/app/parser/mineru_parser_stub.py:3:实际 MinerU provider 不在本 spec 范围内（spec §13.3）；本 stub 仅保留接口位置
main/ai-service/app/parser/mineru_parser_stub.py:9:class MinerUParser:
main/ai-service/app/parser/mineru_parser_stub.py:12:            "MinerU is a future top-tier upgrade entry; "

$ rg -n "MinerU" AGENTS.md SETUP.md
(no matches)

$ rg -n "MinerU" docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md
285:| PARSER-UNIT-001 | ParserProvider 接口稳定 | mock MinerU 输出 | 调用 parse | 返回 DocumentParseResult | Unit | P0 |
286:| PARSER-INT-001 | MinerU 解析正常论文 | 英文 AI 论文 fixture | 运行解析 | 输出 pages, blocks, paragraphs, tables, formulas | Integration | P0 |
289:| PARSER-INT-004 | MinerU 失败进入 fallback | 模拟 MinerU 异常 | 解析 | PyMuPDF/pdfplumber fallback 执行 | Integration | P1 |

$ findstr "MinerU" SETUP.md
(no matches)
```

The TDD document retains 3 historical test-description rows referencing
MinerU (PARSER-UNIT-001 / PARSER-INT-001 / PARSER-INT-004). These are the
pre-existing fixture contract rows that have not been migrated to Docling
naming; the task brief explicitly allowed "any historical test description"
to be preserved. They are not active code paths and do not affect any
runtime behaviour.

`mineru_parser_stub.py` is the legitimate stub declared in spec §13.3 and
the plan §0.5 test numbering — both the `NotImplementedError` and the
MinerU class name are intentional, not residue.

## Test suite results

### Backend (`mvn -B test -DfailIfNoTests=false`)

```
[INFO] Tests run: 240, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Baseline 240/240 maintained (no regression).

### AI service (`conda run -n paperx-ai python -m pytest tests/ --tb=short -q`)

```
404 passed, 6 skipped, 2 warnings in 8.78s
```

Baseline 401 passed / 1 skipped extended to **404 passed / 6 skipped** —
the +3 passed come from the new `tests/eval/test_citation_kind_hit_rate.py`
scaffold (`test_docling_parser_importable`, `test_docling_parser_instantiation_does_not_require_docling`,
`test_models_surface_intact`). The +5 skipped are the five
`@pytest.mark.parametrize("paper", PAPERS)` entries that wait for real
PDF fixtures.

### Frontend (`npx vitest run --reporter=basic`)

```
Test Files  26 passed (26)
     Tests  124 passed (124)
  Duration  23.77s
```

Baseline 124/124 maintained (no regression).

## Deviation notes

1. **Task 4.1** — Plan SQL used `p.parse_status = '\''PARSED'\''` but the V4
   schema column is named `status`. Used `p.status = '\''PARSED'\''` instead.
   Verified by reading `V4__paper_schema.sql`.

2. **Task 4.3** — Plan expected 0 `MinerU` hits in TDD after the replace;
   3 historical test-description rows remain (PARSER-UNIT-001,
   PARSER-INT-001, PARSER-INT-004). The task brief explicitly allows
   "any historical test description" so this is the intended behaviour.
   The §2 PDF-parsing row and §3.2 parser-module row both migrated to
   Docling as planned.

3. **AI service pytest baseline** — Task brief quoted 401/1, plan §0.6
   quoted 372/1. The 401 figure is the post-Stage-3 baseline (372 + ~29
   new Stage-1/2/3 tests). Both numbers refer to the same line; the
   discrepancy is a doc lag, not a regression. This batch brings the
   total to 404 passed / 6 skipped.

## Out-of-band items

- AI-EVAL-001 real evaluation (`tests/eval/fixtures/sample_papers/*` PDFs
  and `<paper>.questions.json` files) intentionally deferred — see
  `.superpowers/sdd/pdf-parser-v2-evaluation.md` placeholder report.
- `.superpowers/sdd/pdf-parser-v2-evaluation.md` is the eval report
  scaffold; fill on real eval.

## Final state

```
$ git status --short
(empty)
```
