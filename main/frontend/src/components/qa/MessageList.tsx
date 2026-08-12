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
      <div className="flex flex-1 items-center justify-center px-6 py-16 text-center">
        <div>
          <h2 className="font-serif text-xl font-semibold text-text">从一个可验证的问题开始</h2>
          <p className="mt-2 max-w-md text-sm text-text-muted">回答将标出证据强度，并把引用定位到论文原始段落。</p>
        </div>
      </div>
    );
  }

  let previousQuestion = "";
  return (
    <div className="flex-1 overflow-y-auto px-12 py-8" aria-live="polite">
      <div className="mx-auto max-w-[760px]">
        {messages.map((message) => {
          if (message.role === "USER") {
            previousQuestion = message.content;
            return (
              <div key={message.messageId} className="mb-6 flex flex-row-reverse items-start gap-3">
                <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-brand to-purple-400 text-[13px] font-medium text-white">研</div>
                <div className="max-w-[680px] rounded-2xl rounded-tr-md bg-brand-soft px-4 py-3.5 text-sm leading-relaxed text-text">
                  {message.content}
                </div>
                {onDeleteMessage ? (
                  <button className="mt-1 shrink-0 rounded px-1.5 py-0.5 text-[11px] text-text-muted opacity-0 transition-opacity hover:bg-danger/10 hover:text-danger group-hover:opacity-100" type="button" disabled={deleting} onClick={() => onDeleteMessage(message.messageId)} aria-label="删除消息">删除</button>
                ) : null}
              </div>
            );
          }
          return (
            <div key={message.messageId}>
              <AnswerMessage message={message} previousQuestion={previousQuestion} onRetry={onRetry} />
              {onDeleteMessage ? (
                <div className="mb-6 mt-1 flex justify-end">
                  <button className="rounded px-2 py-0.5 text-[11px] text-text-muted transition-colors hover:text-danger" type="button" disabled={deleting} onClick={() => onDeleteMessage(message.messageId)}>删除此回答</button>
                </div>
              ) : null}
            </div>
          );
        })}
      </div>
    </div>
  );
}