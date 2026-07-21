import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { CitationList } from "@/components/citation/CitationList";
import { EvidenceBadge } from "@/components/qa/EvidenceBadge";
import type { QaMessage } from "@/types";

type AnswerMessageProps = {
  message: QaMessage;
  previousQuestion?: string;
  onRetry?: (question: string) => void;
};

export function AnswerMessage({ message, previousQuestion, onRetry }: AnswerMessageProps) {
  if (message.status === "FAILED") {
    return (
      <article className="qa-message qa-message-answer qa-message-failed">
        <p className="qa-message-kicker">回答失败</p>
        <h3>这次没有生成回答</h3>
        <p>错误代码：{message.errorCode ?? "QA_RESPONSE_FAILED"}</p>
        {previousQuestion && onRetry ? (
          <button className="button button-secondary" type="button" onClick={() => onRetry(previousQuestion)}>
            重新编辑问题
          </button>
        ) : null}
      </article>
    );
  }

  const refused = message.status === "REFUSED";
  return (
    <article className={`qa-message qa-message-answer${refused ? " qa-message-refused" : ""}`}>
      <div className="qa-answer-heading">
        <p className="qa-message-kicker">{refused ? "证据审查" : "基于论文证据"}</p>
        {message.evidenceLevel ? <EvidenceBadge level={message.evidenceLevel} /> : null}
      </div>
      {refused ? <h3>证据不足，未生成结论</h3> : null}
      <div className="qa-markdown">
        <ReactMarkdown
          remarkPlugins={[remarkGfm]}
          components={{
            a: ({ children }) => <span>{children}</span>,
            img: ({ alt }) => <span>{alt}</span>,
          }}
        >
          {message.content}
        </ReactMarkdown>
      </div>
      {message.uncertainty ? (
        <section className="qa-note">
          <strong>不确定性</strong>
          <p>{message.uncertainty}</p>
        </section>
      ) : null}
      {message.missingEvidence.length ? (
        <section className="qa-note">
          <strong>当前缺少的证据</strong>
          <ul>{message.missingEvidence.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}</ul>
        </section>
      ) : null}
      {message.suggestedPaperDirections.length ? (
        <section className="qa-note">
          <strong>建议补充</strong>
          <ul>{message.suggestedPaperDirections.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}</ul>
        </section>
      ) : null}
      <CitationList citations={message.citations} />
    </article>
  );
}
