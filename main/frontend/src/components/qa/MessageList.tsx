import { AnswerMessage } from "@/components/qa/AnswerMessage";
import type { QaMessage } from "@/types";

export function MessageList({ messages, onRetry }: { messages: QaMessage[]; onRetry: (question: string) => void }) {
  if (messages.length === 0) {
    return (
      <div className="qa-empty-message">
        <span aria-hidden="true">C1</span>
        <h2>从一个可验证的问题开始</h2>
        <p>回答将标出证据强度，并把引用定位到论文原始段落。</p>
      </div>
    );
  }

  let previousQuestion = "";
  return (
    <div className="qa-message-list" aria-live="polite">
      {messages.map((message) => {
        if (message.role === "USER") {
          previousQuestion = message.content;
          return (
            <article className="qa-message qa-message-user" key={message.messageId}>
              <p className="qa-message-kicker">研究问题</p>
              <p>{message.content}</p>
            </article>
          );
        }
        return <AnswerMessage key={message.messageId} message={message} previousQuestion={previousQuestion} onRetry={onRetry} />;
      })}
    </div>
  );
}
