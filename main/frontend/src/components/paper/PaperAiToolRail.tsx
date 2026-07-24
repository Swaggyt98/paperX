import Link from "next/link";
import type { Id } from "@/types";

type PaperAiToolRailProps = {
  knowledgeBaseId?: Id;
};

const reservedTools = ["论文翻译", "论文精读", "生成综述", "提取实验表格", "查看引用位置"];

export function PaperAiToolRail({ knowledgeBaseId }: PaperAiToolRailProps) {
  return (
    <aside className="paper-tool-rail" aria-label="AI 工具">
      <div>
        <span className="eyebrow">AI TOOLS</span>
        <h2>围绕这篇论文工作</h2>
      </div>
      <div className="paper-tool-list">
        {knowledgeBaseId ? (
          <Link className="paper-tool-button paper-tool-primary" href={`/ai-chat?kbId=${knowledgeBaseId}`}>
            AI问答
          </Link>
        ) : (
          <button className="paper-tool-button paper-tool-primary" type="button" disabled>
            AI问答
          </button>
        )}
        {reservedTools.map((tool) => (
          <button className="paper-tool-button" type="button" disabled title="即将开放" key={tool}>
            {tool}
          </button>
        ))}
      </div>
      <p className="meta">工具入口已保留，具体能力将在后续模块接入。</p>
    </aside>
  );
}