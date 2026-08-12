// @vitest-environment jsdom

import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { CitationPanel } from "@/components/qa/CitationPanel";
import { KbCard } from "@/components/knowledge-base/KbCard";
import { StructuredCardPanel } from "@/components/paper/StructuredCardPanel";
import { layoutGraph } from "@/lib/graph-layout";

afterEach(cleanup);

describe("frontend redesign core pages", () => {
  it("renders knowledge-base statistics from API data", () => {
    render(
      <KbCard
        knowledgeBase={{
          id: 3001,
          ownerId: 1001,
          name: "注意力机制",
          researchArea: "NLP",
          description: "Transformer 研究",
          tags: ["Transformer"],
          visibility: "PRIVATE",
          domain: "computer-science",
        }}
        stats={{
          papersTotal: 42,
          papersParsed: 40,
          papersParsing: 1,
          papersFailed: 1,
          parseSuccessRate: 0.95,
          qaSessionsTotal: 3,
          retrievalHits7d: 8,
          citationHitRate7d: 0.8,
        }}
      />,
    );

    expect(screen.getByText("42")).toBeInTheDocument();
    expect(screen.getByText("40")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /注意力机制.*进入/ })).toHaveAttribute("href", "/knowledge-bases/3001");
  });

  it("renders the latest answer citations in the evidence panel", () => {
    render(
      <CitationPanel
        evidenceLevel="HIGH"
        citations={[{
          citationId: 6301,
          label: "C1",
          paperId: 4001,
          paperTitle: "Attention Is All You Need",
          paragraphId: 7001,
          pageNo: 3,
          quoteText: "Attention maps a query and key-value pairs to an output.",
          supportClaim: "Attention definition",
        }]}
      />,
    );

    expect(screen.getByRole("heading", { name: "引用证据" })).toBeInTheDocument();
    expect(screen.getByText("Attention Is All You Need")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "跳转到 PDF" })).toHaveAttribute(
      "href",
      "/papers/4001?page=3&paragraphId=7001&citationId=6301",
    );
  });

  it("renders all nine structured-card fields", () => {
    render(
      <StructuredCardPanel
        card={{
          paperId: 4001,
          researchProblem: "能否只使用注意力建模序列？",
          method: "Transformer",
          experimentSetup: "6 层编码器和解码器",
          datasets: "WMT 2014",
          baselines: "GNMT",
          results: "28.4 BLEU",
          conclusions: "注意力足以完成序列建模",
          limitations: "训练成本较高",
          recommendedQuestions: "长上下文如何扩展？",
          status: "SUCCEEDED",
          errorCode: null,
          errorMessage: null,
          generatedAt: "2026-08-12T00:00:00Z",
        }}
      />,
    );

    for (const label of ["研究问题", "方法", "实验设置", "数据集", "基线", "结果", "结论", "局限性", "推荐问题"]) {
      expect(screen.getByText(label)).toBeInTheDocument();
    }
  });

  it("places the highest-degree graph node in the center", () => {
    const result = layoutGraph(
      [
        { id: 1, label: "中心", nodeType: "PAPER" },
        { id: 2, label: "邻居 A", nodeType: "PAPER" },
        { id: 3, label: "邻居 B", nodeType: "PAPER" },
      ],
      [
        { id: 10, source: 1, target: 2, edgeType: "SIMILAR", weight: 1 },
        { id: 11, source: 1, target: 3, edgeType: "SIMILAR", weight: 0.8 },
      ],
    );

    expect(result.find((node) => node.id === 1)?.position).toEqual({ x: 0, y: 0 });
    expect(result.find((node) => node.id === 1)?.radius).toBeGreaterThan(
      result.find((node) => node.id === 2)?.radius ?? 0,
    );
  });
});
