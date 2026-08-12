// @vitest-environment jsdom

import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import KnowledgeBaseWorkbenchPage from "@/app/knowledge-bases/[id]/page";

vi.mock("next/navigation", () => ({
  useParams: () => ({ id: "3001" }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}));

vi.mock("@/lib/auth", () => ({ hasAccessToken: () => true }));

vi.mock("@/lib/api", () => ({
  ApiClientError: class ApiClientError extends Error {},
  apiClient: {
    listPapers: vi.fn().mockResolvedValue({
      list: [{ id: 4001, originalFilename: "attention.pdf", status: "PARSED", fileSize: 0, pageCount: 15 }],
      total: 1,
    }),
    getKnowledgeBaseStats: vi.fn().mockResolvedValue({
      papersTotal: 1,
      papersParsed: 1,
      papersParsing: 0,
      papersFailed: 0,
      parseSuccessRate: 1,
      qaSessionsTotal: 0,
      retrievalHits7d: 0,
      citationHitRate7d: 0,
    }),
    listKnowledgeBases: vi.fn().mockResolvedValue({
      list: [{ id: 3001, name: "注意力机制", researchArea: "NLP", tags: ["Transformer"] }],
      total: 1,
    }),
    uploadPaper: vi.fn(),
    batchDeletePapers: vi.fn(),
  },
}));

afterEach(cleanup);

it("keeps only paper tabs and single-paper quick actions in the detail workspace", async () => {
  render(<KnowledgeBaseWorkbenchPage />);

  expect(await screen.findByRole("button", { name: /^论文$/ })).toBeInTheDocument();
  expect(screen.getByRole("button", { name: /^统计$/ })).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: /^问答$/ })).not.toBeInTheDocument();
  expect(screen.queryByRole("button", { name: /^图谱$/ })).not.toBeInTheDocument();
  expect(await screen.findByRole("button", { name: "PDF 在线预览" })).toBeInTheDocument();
  expect(screen.getByRole("button", { name: /PDF 翻译.*即将上线/ })).toBeDisabled();
  expect(screen.getByRole("button", { name: /AI 精读.*即将上线/ })).toBeDisabled();
  expect(screen.queryByRole("button", { name: "用此知识库提问" })).not.toBeInTheDocument();
});
