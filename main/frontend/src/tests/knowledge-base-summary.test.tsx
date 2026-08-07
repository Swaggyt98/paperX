// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { KnowledgeBaseSummary } from "@/components/knowledge-base/KnowledgeBaseSummary";
import type { KnowledgeBaseStats } from "@/types";

const sampleStats: KnowledgeBaseStats = {
  papersTotal: 12,
  papersParsed: 9,
  papersParsing: 2,
  papersFailed: 1,
  parseSuccessRate: 0.75,
  qaSessionsTotal: 4,
  retrievalHits7d: 17,
  citationHitRate7d: 0.6,
};

afterEach(cleanup);

describe("KnowledgeBaseSummary", () => {
  it("shows the loading placeholder while stats are still fetching", () => {
    render(
      <KnowledgeBaseSummary stats={null} loading={true} errorCode={null} />,
    );
    expect(screen.getByTestId("kb-summary-loading")).toBeTruthy();
  });

  it("shows an error block when the stats request fails", () => {
    render(
      <KnowledgeBaseSummary stats={null} loading={false} errorCode="KB_STATS_LOAD_FAILED" />,
    );
    const alert = screen.getByTestId("kb-summary-error");
    expect(alert).toBeTruthy();
    expect(alert.textContent).toContain("KB_STATS_LOAD_FAILED");
  });

  it("renders the dashboard numbers and the success rate ring when stats are present", () => {
    render(
      <KnowledgeBaseSummary stats={sampleStats} loading={false} errorCode={null} />,
    );
    const summary = screen.getByTestId("kb-summary");
    expect(summary).toBeTruthy();
    expect(summary.textContent).toContain("12");
    expect(summary.textContent).toContain("75%");
    expect(summary.textContent).toContain("60%");
    expect(summary.textContent).toContain("17");
  });

  it("renders a zero dashboard when the response is all zeros", () => {
    const zero: KnowledgeBaseStats = {
      papersTotal: 0,
      papersParsed: 0,
      papersParsing: 0,
      papersFailed: 0,
      parseSuccessRate: 0,
      qaSessionsTotal: 0,
      retrievalHits7d: 0,
      citationHitRate7d: 0,
    };
    render(
      <KnowledgeBaseSummary stats={zero} loading={false} errorCode={null} />,
    );
    expect(screen.getByTestId("kb-summary").textContent).toContain("0%");
  });

});
