import type { PaperStructuredCard } from "@/types";

const fields: Array<[keyof PaperStructuredCard, string]> = [
  ["researchProblem", "研究问题"],
  ["method", "方法"],
  ["experimentSetup", "实验设置"],
  ["datasets", "数据集"],
  ["baselines", "基线"],
  ["results", "结果"],
  ["conclusions", "结论"],
  ["limitations", "局限性"],
  ["recommendedQuestions", "推荐问题"],
];

export function StructuredCardPanel({ card }: { card: PaperStructuredCard | null }) {
  if (!card || card.status === "PENDING") {
    return <p className="rounded-md bg-bg-subtle p-4 text-sm text-text-muted">结构化卡片生成中，论文解析与问答不受影响。</p>;
  }
  if (card.status === "FAILED") {
    return <p className="rounded-md bg-danger/5 p-4 text-sm text-danger">结构化卡片生成失败：{card.errorCode ?? "CARD_MODEL_FAILED"}</p>;
  }

  return (
    <section aria-label="结构化卡片" className="space-y-4">
      {fields.map(([key, label]) => (
        <div key={key}>
          <h3 className="mb-1.5 text-xs font-semibold text-text-muted">{label}</h3>
          <p className="rounded-md border border-border bg-bg-subtle px-3 py-2.5 text-[13px] leading-relaxed text-text">
            {String(card[key] || "暂无内容")}
          </p>
        </div>
      ))}
    </section>
  );
}
