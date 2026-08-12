import Link from "next/link";
import type { Id } from "@/types";

type PaperAiToolRailProps = {
  knowledgeBaseId?: Id;
};

const reservedTools = ["论文翻译", "论文精读", "生成综述", "提取实验表格", "查看引用位置"];

export function PaperAiToolRail({ knowledgeBaseId }: PaperAiToolRailProps) {
  return (
    <section className="p-5" aria-label="AI 工具">
      <h2 className="mb-3 font-serif text-base font-semibold text-[var(--color-accent-deep)]">AI 工具</h2>
      <div className="grid gap-2">
        {knowledgeBaseId ? (
          <Link className="rounded-md border border-brand bg-brand px-3 py-2.5 text-[13px] font-medium text-white" href={`/ai-chat?kbId=${knowledgeBaseId}`}>
            基于此论文提问
          </Link>
        ) : (
          <button className="rounded-md border border-border bg-bg-subtle px-3 py-2.5 text-left text-[13px] text-text-muted" type="button" disabled>
            基于此论文提问
          </button>
        )}
        {reservedTools.map((tool) => (
          <button className="rounded-md border border-border bg-bg px-3 py-2.5 text-left text-[13px] text-text disabled:text-text-muted" type="button" disabled title="即将开放" key={tool}>
            {tool}
          </button>
        ))}
      </div>
    </section>
  );
}
