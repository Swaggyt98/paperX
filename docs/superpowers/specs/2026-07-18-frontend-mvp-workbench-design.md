# PaperX Frontend MVP Workbench Design

Date: 2026-07-18

## Context

PaperX is a research assistant MVP for organizing papers into knowledge bases, parsing PDFs, and later asking evidence-bound questions over those papers. The frontend stack is fixed by the project TDD as Next.js, React, and TypeScript under `main/frontend`.

The first frontend design scope is the MVP main path:

1. Log in.
2. View personal knowledge bases.
3. Create a knowledge base.
4. Open a knowledge base workbench.
5. Upload a PDF with copyright confirmation.
6. See upload and parse status.
7. Enter the future QA flow from the knowledge base context.

This design intentionally does not make the first screen a marketing landing page. The product starts as a research workbench.

## Current Implementation State

The frontend currently contains minimal pages only:

- `/login`
- `/dashboard`
- `/knowledge-bases`
- `/papers`
- `/admin`

The backend currently supports the first part of the MVP path:

- `POST /api/v1/auth/login`
- `GET /api/v1/knowledge-bases`
- `POST /api/v1/knowledge-bases`
- `GET /api/v1/knowledge-bases/{kbId}/papers`
- `POST /api/v1/knowledge-bases/{kbId}/papers`
- `POST /api/v1/internal/paper-parse-tasks/{taskId}/callback`

QA, citations, graph, and admin are not ready as full frontend targets yet, so the first frontend pass must provide stable entry points without pretending those flows are complete.

## Chosen Approach

Use a "research project workbench" model.

The knowledge base is the primary product object. Each knowledge base represents a research project or focused literature set. The first screen after login is "My Research Libraries", not a generic dashboard. From there, users create or select a knowledge base and then work inside its detail page.

This approach fits the TDD and backend state better than paper-first or chat-first designs:

- It supports `FE-E2E-001`, `FE-E2E-002`, `FE-E2E-003`, and `PAPER-E2E-001` directly.
- It keeps QA, citation, and graph entry points attached to a clear knowledge base context.
- It can be implemented incrementally with the existing backend APIs.

## Visual Direction

PaperX should feel like a quiet, reliable research tool. It should be dense enough for repeated daily use, but not visually heavy.

Token direction:

- Background: `#F7F6F2`, a near-paper surface.
- Primary text: `#1F2933`, a soft ink color.
- Primary action: `#1F6F5B`, a restrained annotation green.
- Processing state: `#B7791F`.
- Success state: `#2F855A`.
- Failure state: `#C53030`.
- Divider and border: `#D8D4C8`.

Layout direction:

- App shell with left navigation, top context bar, and a main work area.
- No marketing hero on authenticated pages.
- Cards are used only for repeated knowledge base or paper items, not as nested page sections.
- Dense tables/lists are preferred over large decorative panels.
- UI copy uses direct product language: "Create knowledge base", "Upload PDF", "Parsing", "Parsed", "Failed".

The main aesthetic risk is the paper-and-annotation visual language: a warm paper base with compact ink-heavy content and green annotation actions. This gives PaperX a research-specific identity without drifting into generic AI dashboard styling.

## Routes

### `/login`

Purpose: authenticate and enter the MVP path.

Behavior:

- Show username and password fields.
- Submit to `POST /api/v1/auth/login`.
- Store `accessToken` for API calls.
- On success, navigate to `/knowledge-bases`.
- On `AUTH_INVALID_CREDENTIALS`, show a precise login error.

TDD mapping:

- `AUTH-E2E-001`

### `/knowledge-bases`

Purpose: show the user's personal research libraries and provide the create flow.

Behavior:

- Fetch `GET /api/v1/knowledge-bases` with the bearer token.
- Show only the current user's knowledge bases.
- Empty state directs the user to create the first knowledge base.
- Create knowledge base with fields from the TDD contract:
  - `name`
  - `researchArea`
  - `description`
  - `tags`
  - `visibility`
  - `domain`
- After creation, refresh the list and show the new knowledge base.
- Selecting a knowledge base navigates to `/knowledge-bases/[id]`.

TDD mapping:

- `FE-E2E-001`
- `FE-E2E-002`
- `KB-API-001`

### `/knowledge-bases/[id]`

Purpose: main research workbench for a single knowledge base.

Structure:

- Header: knowledge base name, research area, tags, paper count, parse status summary.
- Paper management area: upload panel, paper list, parse status filters.
- Research action area: QA entry point, recent upload status, and "not ready" states for later features.

Paper upload behavior:

1. User selects a PDF.
2. Frontend blocks non-PDF files.
3. User must check copyright confirmation.
4. Submit `multipart/form-data` to `POST /api/v1/knowledge-bases/{kbId}/papers`.
5. On success, refresh the paper list.
6. Papers with `PROCESSING` status are refreshed by lightweight polling.

Paper list behavior:

- Fetch `GET /api/v1/knowledge-bases/{kbId}/papers`.
- Show filename/title, file size, created time, and status.
- Status badge variants:
  - `PROCESSING`
  - `PARSED`
  - `FAILED`
- Failed papers show a stable error entry point. If the backend returns an error code later, display that code.

QA entry behavior:

- Show a stable "Ask this knowledge base" entry point.
- If QA API is not implemented, show disabled or not-ready state.
- Keep the component boundary ready for `QA-E2E-001`.

TDD mapping:

- `FE-E2E-003`
- `PAPER-E2E-001`
- `PAPER-E2E-002`
- `FE-UNIT-002`

### `/papers/[id]`

Purpose: reserved path for future paper detail.

First version:

- Provide a simple route target from the paper list.
- Show not-ready state if paper detail API is unavailable.

Later version:

- PDF viewer.
- Reading card.
- Summary, method, experiment tables, limitations.
- Citation highlighting.

TDD mapping for later:

- `FE-E2E-004`
- `CITE-E2E-001`
- `CITE-E2E-002`

### `/dashboard`

Purpose: avoid duplicating the main product home.

Behavior:

- Redirect to `/knowledge-bases` or show a minimal alias.

### `/admin`

Purpose: reserve the admin route without treating it as first-scope work.

Behavior:

- Show a not-ready state or gated shell until admin APIs are implemented.

## Component Boundaries

Components should live under `main/frontend/src/components` and follow existing project directory rules.

Initial components:

- `auth/LoginForm`
- `knowledge-base/KnowledgeBaseList`
- `knowledge-base/KnowledgeBaseCreateDialog`
- `knowledge-base/KnowledgeBaseSummary`
- `paper/PaperUploadPanel`
- `paper/PaperList`
- `paper/PaperStatusBadge`
- `qa/AskEntryPanel`

Shared client and types:

- `main/frontend/src/lib/api.ts`
- `main/frontend/src/lib/auth.ts`
- `main/frontend/src/types/index.ts`

The API client should expose typed functions for only the APIs that exist now:

- `login`
- `listKnowledgeBases`
- `createKnowledgeBase`
- `listPapers`
- `uploadPaper`

## Data Flow

Authentication:

- `LoginForm` calls `login`.
- The returned `accessToken` is stored for subsequent requests.
- Protected pages redirect to `/login` if no token is available.

Knowledge bases:

- `/knowledge-bases` loads via `listKnowledgeBases`.
- Creation calls `createKnowledgeBase`, then refreshes the list.

Papers:

- `/knowledge-bases/[id]` loads papers via `listPapers`.
- Upload calls `uploadPaper`.
- On upload success, the list refreshes immediately.
- If any paper is `PROCESSING`, the page polls at a modest interval and stops polling when no processing papers remain.

## Error Handling

Errors must use stable product language and preserve backend error codes where available.

Cases:

- Missing token: redirect to `/login`.
- `AUTH_INVALID_CREDENTIALS`: show a login-specific error.
- Non-PDF file: block before upload.
- Missing copyright confirmation: block before upload and remain compatible with `PAPER_COPYRIGHT_REQUIRED`.
- Upload failure: show backend error code when present.
- Unauthorized or forbidden API response: route to login or show access-denied state depending on status.
- Parse failure: paper list shows `FAILED` and a visible reason entry point.

## Testing Plan

Initial frontend tests should match TDD numbering and focus on MVP flow.

E2E:

- `AUTH-E2E-001`: login redirects to `/knowledge-bases`.
- `FE-E2E-001`: knowledge base page displays only the current user's knowledge bases.
- `FE-E2E-002`: creating a knowledge base makes it appear on the page.
- `FE-E2E-003`: knowledge base detail shows paper list, upload, stats, and QA entry.
- `PAPER-E2E-001`: uploading a PDF shows `PROCESSING`, then updates to success or failure after refresh.

Unit:

- `FE-UNIT-002`: upload component blocks non-PDF files.

Deferred:

- `FE-UNIT-001`: citation component rendering waits for citation API and UI contract work.
- `QA-E2E-001`: waits for QA API implementation.
- `FE-E2E-004`: waits for paper detail and parse artifact APIs.

## Non-Goals For This Design

This first frontend design does not implement:

- Full paper detail reading card.
- PDF rendering and bbox highlight.
- QA answer rendering.
- Citation expansion.
- Graph visualization.
- Admin workflows.
- WebSocket-based parse updates.
- Public visibility behavior for knowledge bases.

These features remain part of the product direction, but they should be designed and implemented after their backend/API contracts are ready.

## Acceptance Criteria

The design is ready for implementation when:

- The first authenticated route is `/knowledge-bases`.
- The knowledge base remains the core navigation object.
- The upload flow performs front-end PDF and copyright validation.
- Paper parse status is visible and refreshable.
- The UI exposes future QA entry without mocking completed AI behavior.
- The first tests can map directly to the TDD IDs listed above.
