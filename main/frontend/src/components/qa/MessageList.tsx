import { AnswerMessage } from "@/components/qa/AnswerMessage";
import type { Id, QaMessage } from "@/types";

type MessageListProps = {
  messages: QaMessage[];
  onRetry?: (question: string) => void;
  onDeleteMessage?: (messageId: Id) => void;
  deleting?: boolean;
};

export function MessageList({ messages, onRetry, onDeleteMessage, deleting }: MessageListProps) {
  if (messages.length === 0) {
    return (
      <div className="qa-empty-message">
        <h2>从一个可验证的问题开始</h2>
        <p>回答将标出证据强度，并把引用定位到论文原始段落。</p>
      </div>
    );
  }

  let previousQuestion = "";
  return (
    <div className="qa-message-list" aria-live="polite">
      <div className="qa-messages-inner">
        {messages.map((message) => {
        if (message.role === "USER") {
          previousQuestion = message.content;
          return (
            <article className="qa-message qa-message-user" key={message.messageId}>
              <div className="qa-message-header">
                <p className="qa-message-kicker">研究问题</p>
                {onDeleteMessage ? (
                  <button
                    className="button button-secondary button-tiny qa-message-delete-btn"
                    type="button"
                    disabled={deleting}
                    onClick={() => onDeleteMessage(message.messageId)}
                    aria-label="删除消息"
                  >
                    删除
                  </button>
                ) : null}
              </div>
              <p>{message.content}</p>
            </article>
          );
        }
        return (
          <div key={message.messageId}>
            <AnswerMessage message={message} previousQuestion={previousQuestion} onRetry={onRetry} />
            {onDeleteMessage ? (
              <div className="qa-message-actions">
                <button
                  className="button button-secondary button-tiny"
                  type="button"
                  disabled={deleting}
                  onClick={() => onDeleteMessage(message.messageId)}
                >
                  删除此回复
                </button>
              </div>
            ) : null}
          </div>
        );
        })}
      </div>
    </div>
  );
}
