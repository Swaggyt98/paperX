# PaperX Frontend Reading and AI Workspace Redesign

Date: 2026-07-24

## Background

PaperX has completed the core MVP flow for login, knowledge base creation, PDF upload, parsing, paragraph storage, RAG indexing, QA/Agent answers, citations, deletion, and multi-file upload. The current frontend still reads like an engineering workbench: the paper detail page exposes parsed paragraphs as the main reading surface, and the QA entry lives inside a knowledge base detail page without enough global navigation or orientation.

Before starting the next backend-heavy MVP module, this phase improves the product surface so the existing capabilities feel coherent to real researchers. The design follows the PRD goal of a personal paper knowledge base with readable PDF, traceable citations, and an AI assistant centered on each user's selected knowledge base.

## Goals

1. Turn the paper detail page into a reading-first page with online PDF preview as the primary surface.
2. Remove the right-side parsed paragraph list from the paper detail page and replace it with an AI tool panel.
3. Add a global AI conversation entry in the main navigation.
4. Route knowledge-base QA entry into a unified AI conversation area.
5. Let the AI conversation area choose a knowledge base, defaulting to the source knowledge base when entered from a knowledge base page.
6. Improve visual polish while preserving the existing MVP functionality and data contracts.

## Non-Goals

This phase does not implement the backend or AI behavior for paper translation, intensive reading, review generation, experiment table extraction, or other new tools. It only creates clear, stable entry points and disabled or placeholder states.

This phase does not rebuild the PDF parser, MinerU integration, citation bbox persistence, knowledge graphs, admin system, or QA/Agent logic.

This phase does not introduce a marketing landing page. The first authenticated screen remains a working product surface.

## Selected Approach

Use a focused frontend redesign over the existing Next.js App Router app:

- Keep the current backend APIs unchanged.
- Reuse `apiClient.getPaperDetail`, `listKnowledgeBases`, QA session APIs, and existing auth guard behavior.
- Add a unified `/ai-chat` page for global AI conversation.
- Keep `/knowledge-bases/{kbId}/qa` as a compatibility route, but redirect or render through the unified AI chat experience with `kbId` preselected.
- Replace the paper detail paragraph panel with a PDF preview plus AI tool buttons.

This is the recommended path because it improves the user's perceived product quality without delaying the next MVP modules behind backend migrations or model prompts.

## Information Architecture

### Global Navigation

The authenticated side navigation becomes:

- `研究库`
- `AI 对话区`
- `论文`
- `后台`

`AI 对话区` links to `/ai-chat`. If the user enters directly, the page prompts them to select a knowledge base before sending a question.

### Knowledge Base Workbench

The knowledge base detail page keeps upload, paper list, management, polling, and delete behavior. The QA entry becomes a clearer command:

- Primary action: `用这个知识库提问`
- Target route: `/ai-chat?kbId={kbId}`

The page should also show lightweight stats already available from local paper state:

- Total papers
- Processing papers
- Parsed or indexed papers where the current data supports it

### AI Conversation Area

The unified AI chat page has one job: ask questions against a selected knowledge base.

Entry behavior:

- From `/ai-chat?kbId={kbId}`: preselect that knowledge base.
- From `/ai-chat`: load the user's knowledge bases and require selection before chat input is enabled.
- From the old `/knowledge-bases/{kbId}/qa`: route into the same experience with that `kbId`.

Layout:

```text
AI 对话区
Knowledge base select

Session list | Current conversation
             | Messages, citations, answer mode, input
```

The existing `QaWorkspace` can be reused after wrapping it with a selector and empty states. The selector must not create a session by itself; it only determines which knowledge base subsequent QA actions use.

### Paper Detail Page

The paper detail page becomes a reading page:

```text
Paper title, status, metadata, actions

PDF preview                         AI tools
                                    Paper translation
                                    Intensive reading
                                    AI Q&A
                                    Generate review
                                    Extract experiment tables
                                    Locate citations
```

The parsed paragraph list is removed from the visible right panel. Paragraph data can remain in the API response because citations and later highlighting may still rely on it, but the UI should not present it as the main reading experience.

## Paper Detail UX

### PDF Preview

The PDF preview should be the dominant area. Use a browser-native PDF embed first:

- Render an `<iframe>` or `<object>` pointing at a backend PDF viewing URL if one exists.
- If no PDF viewing URL exists yet, render a polished preview placeholder with filename, parse status, and a clear disabled state: `PDF 预览接口待接入`.

The current backend has object storage for PDFs but no confirmed user-facing PDF stream endpoint in the reviewed context. Therefore implementation should first check for an existing endpoint before adding one. If adding a PDF stream endpoint is needed, it must stay inside `main/backend/src/main/java/com/paperx/paper/` and validate paper ownership.

### AI Tool Panel

The right-side panel contains tool buttons:

- `论文翻译`
- `论文精读`
- `AI问答`
- `生成综述`
- `提取实验表格`
- `查看引用位置`

Behavior:

- `AI问答` links to `/ai-chat?kbId={paper.knowledgeBaseId}` when the paper detail response includes the knowledge base ID.
- Unimplemented tools render as disabled or open a lightweight placeholder state saying `即将开放`.
- Buttons should use icons where the existing frontend dependencies support them; if no icon library is installed, use clean text buttons for this phase rather than adding a dependency only for icons.

### Citation Compatibility

Existing citation links currently navigate to `/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}`. This must keep working.

When `paragraphId` is present:

- The page may show a compact citation-location banner near the PDF preview.
- If visible paragraph rendering is removed, the page should still preserve the target page number and provide a stable message such as `已定位到第 {pageNo} 页引用位置`.
- Full bbox overlay is not required in this frontend beautification phase.

## Visual Direction

Subject: an AI researcher's personal paper desk.

Audience: graduate students, researchers, and lab members doing repeated reading and evidence-grounded QA.

Single job: make PDF reading and knowledge-base QA feel like the center of the product.

### Palette

- `Ink`: `#17202A` for primary text and navigational chrome.
- `Paper`: `#F7F8F5` for the app background.
- `Surface`: `#FFFFFF` for panels and PDF surfaces.
- `Signal`: `#2F6F73` for selected states, primary actions, and AI affordances.
- `Amber`: `#C8832B` for warning, pending, and citation-location accents.

The palette should avoid a one-note blue, purple, beige, or dark-slate theme. The strongest color should be used sparingly for actions and selection.

### Typography

Use the existing app font stack unless the project already has a font-loading pattern. The redesign should improve hierarchy through size, weight, spacing, and layout before adding font dependencies.

### Layout Signature

The signature element is a "research instrument rail": the PDF is treated as the document under inspection, and the AI tools sit in a narrow right rail like instruments next to the paper. This makes the page feel specific to research reading rather than a generic dashboard.

## Component Boundaries

Create or reshape frontend components under existing directories:

- `main/frontend/src/components/paper/PaperReaderLayout.tsx`: paper detail layout and reading shell.
- `main/frontend/src/components/paper/PdfPreviewPanel.tsx`: PDF preview or preview placeholder.
- `main/frontend/src/components/paper/PaperAiToolRail.tsx`: AI tool buttons and placeholder states.
- `main/frontend/src/app/ai-chat/page.tsx`: unified AI conversation page.
- `main/frontend/src/components/qa/KnowledgeBaseSelector.tsx`: knowledge base selector for AI chat.
- Reuse `main/frontend/src/components/qa/QaWorkspace.tsx` for the actual chat once a knowledge base is selected.
- Update `main/frontend/src/components/app/AppShell.tsx` navigation.
- Update `main/frontend/src/components/qa/AskEntryPanel.tsx` to link to `/ai-chat?kbId={kbId}`.

Keep backend changes out of this phase unless an existing PDF stream endpoint is absent and the team decides true iframe preview is required immediately.

## Data Flow

### Paper Detail

1. User opens `/papers/{paperId}`.
2. Page loads `apiClient.getPaperDetail(paperId)`.
3. `PaperReaderLayout` receives paper metadata and optional query params.
4. `PdfPreviewPanel` renders a real preview only if a safe PDF URL is available; otherwise it renders the planned placeholder.
5. `PaperAiToolRail` renders tool buttons. `AI问答` navigates to `/ai-chat?kbId={knowledgeBaseId}`.

### AI Chat

1. User opens `/ai-chat` or `/ai-chat?kbId={kbId}`.
2. Page loads available knowledge bases.
3. If `kbId` exists and belongs to the user, it is selected.
4. If no knowledge base is selected, the page shows a selection empty state.
5. Once selected, `QaWorkspace` renders using that knowledge base ID.

## Error Handling

- If paper detail loading fails, preserve the existing stable error code display.
- If no PDF preview endpoint is available, do not show a broken iframe. Show a deliberate placeholder.
- If `/ai-chat?kbId={kbId}` references an inaccessible or missing knowledge base, show `无法访问该知识库，请重新选择`.
- If the user has no knowledge bases, show an empty state linking to `/knowledge-bases`.
- Disabled tool buttons must explain that the tool is reserved for a later module, not appear broken.

## Testing

Frontend unit/component tests should cover:

- `AppShell` includes `AI 对话区` navigation.
- Knowledge base QA entry links to `/ai-chat?kbId={kbId}`.
- Paper detail renders PDF preview placeholder when no preview URL is available.
- Paper detail renders AI tool rail and no longer renders the parsed paragraph list by default.
- `AI问答` tool links to the selected paper's knowledge base chat route.
- `/ai-chat?kbId={kbId}` preselects that knowledge base and renders `QaWorkspace`.
- `/ai-chat` without selection shows the knowledge base selection prompt.

Manual verification should cover:

- Login and open a knowledge base.
- Click `用这个知识库提问`; confirm AI chat opens with that knowledge base selected.
- Open the nav `AI 对话区`; confirm knowledge base selection is available.
- Open a paper detail page; confirm PDF preview area and AI tool rail are visible, and the old right-side paragraph list is gone.

## Acceptance Criteria

This phase is complete when:

- Authenticated navigation includes `AI 对话区`.
- Knowledge base QA entry routes to unified AI chat with source knowledge base preselected.
- Direct AI chat entry supports selecting a knowledge base before chatting.
- Paper detail page is visually centered on PDF preview and AI tools.
- Parsed paragraphs are not displayed as the right-side primary content.
- Existing QA conversation behavior still works after selecting a knowledge base.
- Frontend unit tests and production build pass.

## Progress Update Rule

After implementation and verification, update the `AGENTS.md` development progress table with date, scope, status, design path, plan path, and commit IDs. Mark the feature as completed only after the corresponding tests or manual acceptance pass.
