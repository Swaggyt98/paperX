import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { useState } from "react";
import { CitationList } from "@/components/citation/CitationList";
import { EvidenceBadge } from "@/components/qa/EvidenceBadge";
import type { QaMessage } from "@/types";

type AnswerMessageProps = {
  message: QaMessage;
  previousQuestion?: string;
  onRetry?: (question: string) => void;
};

export function AnswerMessage({ message, previousQuestion, onRetry }: AnswerMessageProps) {
  const [citationsOpen, setCitationsOpen] = useState(false);

  if (message.status === "FAILED") {
    return (
      <div className="mb-6 flex items-start gap-3">
        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[var(--color-accent)] text-[13px] font-medium text-[var(--color-accent-deep)]">AI</div>
        <div className="max-w-[680px] rounded-2xl border border-border bg-bg px-4 py-3.5 text-sm leading-relaxed">
          <p className="font-semibold text-danger">回答失败</p>
          <p className="mt-1 text-text-muted">错误代码：{message.errorCode ?? "QA_RESPONSE_FAILED"}</p>
          {previousQuestion && onRetry ? (
            <button className="mt-2 rounded-md border border-border-strong bg-bg px-3 py-1.5 text-xs font-medium text-text transition-colors hover:bg-brand-soft hover:text-brand" type="button" onClick={() => onRetry(previousQuestion)}>
              重新编辑问题
            </button>
          ) : null}
        </div>
      </div>
    );
  }

  const refused = message.status === "REFUSED";
  const hasCitations = message.citations.length > 0;
  const uniquePapers = new Set(message.citations.map(c => c.paperId)).size;

  return (
    <div className="mb-6 flex items-start gap-3">
      <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[var(--color-accent)] text-[13px] font-medium text-[var(--color-accent-deep)]">AI</div>
      <div className="max-w-[680px] rounded-2xl border border-border bg-bg px-4 py-3.5 text-sm leading-relaxed">
        {refused ? (
          <>
            <p className="font-semibold text-warning">证据不足，未生成结论</p>
            <div className="mt-2 text-text-muted">
              <ReactMarkdown remarkPlugins={[remarkGfm]} components={{ a: ({ children }) => <span>{children}</span>, img: ({ alt }) => <span>{alt}</span> }}>
                {message.content}
              </ReactMarkdown>
            </div>
          </>
        ) : (
          <>
            {message.evidenceLevel ? (
              <div className="mb-2 flex items-center gap-2">
                <EvidenceBadge level={message.evidenceLevel} />
              </div>
            ) : null}
            <div className="prose prose-sm max-w-none text-text">
              <ReactMarkdown remarkPlugins={[remarkGfm]} components={{ a: ({ children }) => <span>{children}</span>, img: ({ alt }) => <span>{alt}</span> }}>
                {message.content}
              </ReactMarkdown>
            </div>
            {message.uncertainty ? (
              <div className="mt-3 rounded-md border border-warning/30 bg-warning/5 p-3 text-xs leading-relaxed">
                <strong className="text-warning">不确定性</strong>
                <p className="mt-1 text-text-muted">{message.uncertainty}</p>
              </div>
            ) : null}
          </>
        )}

        {hasCitations ? (
          <button
            onClick={() => setCitationsOpen(!citationsOpen)}
            className="mt-3 flex w-full items-center gap-1.5 rounded-md border border-border bg-bg-subtle px-3 py-2 text-xs text-text-muted transition-colors hover:bg-brand-soft"
          >
            <svg className="h-3 w-3" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M3 21c0-3 1.85-5.36 5.08-6"/><path d="M21 21c0-3-1.85-5.36-5.08-6"/><path d="M9 8a3 3 0 1 1 6 0 3 3 0 0 1-6 0z"/><path d="M3 3v4M21 3v4"/></svg>
            <b className="font-semibold text-brand">{message.citations.length} 条引用</b>
            <span>· 来自 {uniquePapers} 篇论文</span>
            <svg className={"ml-auto h-3 w-3 transition-transform " + (citationsOpen ? "rotate-180" : "")} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="m6 9 6 6 6-6"/></svg>
          </button>
        ) : null}
        {citationsOpen && hasCitations ? (
          <div className="mt-2">
            <CitationList citations={message.citations} />
          </div>
        ) : null}
      </div>
    </div>
  );
}