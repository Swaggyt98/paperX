import type { Id, QaSession } from "@/types";

type QaSessionListProps = {
  sessions: QaSession[];
  selectedSessionId: Id | null;
  busy: boolean;
  creating: boolean;
  onSelect: (sessionId: Id) => void;
  onCreate: (title: string) => Promise<boolean>;
  onDelete: (sessionId: Id) => void;
  confirmingDelete: Id | null;
  onRequestDelete: (sessionId: Id) => void;
  onCancelDelete: () => void;
};

export function QaSessionList({
  sessions,
  selectedSessionId,
  busy,
  creating,
  onSelect,
  onCreate,
  onDelete,
  confirmingDelete,
  onRequestDelete,
  onCancelDelete,
}: QaSessionListProps) {
  return (
    <aside className="qa-session-rail" aria-label="问答会话">
      <div className="qa-rail-heading">
        <span className="eyebrow">SESSION NOTES</span>
        <h2>历史会话</h2>
      </div>
      <form
        className="qa-new-session"
        onSubmit={async (event) => {
          event.preventDefault();
          const form = event.currentTarget;
          const title = new FormData(form).get("title")?.toString().trim();
          if (!title) return;
          if (await onCreate(title)) form.reset();
        }}
      >
        <label htmlFor="qa-session-title">新会话标题</label>
        <input id="qa-session-title" className="input" name="title" maxLength={120} placeholder="例如：比较实验设置" disabled={busy} />
        <button className="button button-secondary" type="submit" disabled={busy}>
          {creating ? "正在创建…" : "新建会话"}
        </button>
      </form>
      <div className="qa-session-list">
        {sessions.length === 0 ? <p className="empty-state">还没有会话。首次发送问题时才会创建。</p> : null}
        {sessions.map((session) => (
          <div className="qa-session-row" key={session.sessionId}>
            <button
              aria-current={String(session.sessionId) === String(selectedSessionId) ? "page" : undefined}
              className="qa-session-item"
              type="button"
              disabled={busy}
              onClick={() => onSelect(session.sessionId)}
            >
              <strong>{session.title}</strong>
              {session.updatedAt ? <span>{new Date(session.updatedAt).toLocaleDateString("zh-CN")}</span> : null}
            </button>
            {confirmingDelete === session.sessionId ? (
              <div className="qa-session-delete-confirm">
                <button
                  className="button button-danger button-tiny"
                  type="button"
                  disabled={busy}
                  onClick={() => onDelete(session.sessionId)}
                >
                  确认
                </button>
                <button
                  className="button button-secondary button-tiny"
                  type="button"
                  disabled={busy}
                  onClick={onCancelDelete}
                >
                  取消
                </button>
              </div>
            ) : (
              <button
                className="button button-secondary button-tiny qa-session-delete-btn"
                type="button"
                disabled={busy}
                onClick={() => onRequestDelete(session.sessionId)}
                aria-label="删除会话"
              >
                删除
              </button>
            )}
          </div>
        ))}
      </div>
    </aside>
  );
}
