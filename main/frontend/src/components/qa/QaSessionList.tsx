import type { ReactNode } from "react";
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
  header?: ReactNode;
};

export function QaSessionList({
  sessions, selectedSessionId, busy, creating,
  onSelect, onCreate, onDelete, confirmingDelete, onRequestDelete, onCancelDelete, header,
}: QaSessionListProps) {
  return (
    <aside className="flex w-60 shrink-0 flex-col overflow-y-auto border-r border-border bg-bg" aria-label="问答会话">
      {header ? <div className="border-b border-border p-3">{header}</div> : null}
      <form
        className="flex flex-col gap-2 border-b border-border p-3"
        onSubmit={async (event) => {
          event.preventDefault();
          const form = event.currentTarget;
          const title = new FormData(form).get("title")?.toString().trim();
          if (!title) return;
          if (await onCreate(title)) form.reset();
        }}
      >
        <label className="sr-only" htmlFor="qa-session-title">新会话标题</label>
        <input id="qa-session-title" className="w-full rounded-md border border-border-strong bg-bg px-3 py-2 text-[13px] text-text outline-none placeholder:text-text-muted" name="title" maxLength={120} placeholder="例如：比较实验设置" disabled={busy} />
        <button className="flex items-center justify-center gap-1.5 rounded-md bg-brand py-2 text-[13px] font-medium text-white transition-colors hover:bg-brand-hover disabled:opacity-50" type="submit" disabled={busy}>
          <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/></svg>
          {creating ? "创建中…" : "新建会话"}
        </button>
      </form>

      <div className="px-3 pb-2 pt-3">
        <p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted">最近会话</p>
      </div>
      <div className="flex flex-1 flex-col gap-0.5 overflow-y-auto">
        {sessions.length === 0 ? <p className="px-3 py-2 text-xs text-text-muted">还没有会话</p> : null}
        {sessions.map((session) => (
          <div key={session.sessionId} className="group flex items-center gap-0.5">
            <button
              className={"flex flex-1 items-center gap-1.5 rounded-sm px-3 py-2 text-left text-[13px] transition-colors " +
                (String(session.sessionId) === String(selectedSessionId)
                  ? "bg-brand-soft font-medium text-brand"
                  : "text-text hover:bg-bg-subtle")}
              type="button"
              disabled={busy}
              onClick={() => onSelect(session.sessionId)}
            >
              <svg className="h-3.5 w-3.5 shrink-0" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M21 12c0 4.418-4.03 8-9 8a9.86 9.86 0 0 1-4.255-.949L3 20l1.395-3.72C3.512 15.042 3 13.574 3 12c0-4.418 4.03-8 9-8s9 3.582 9 8z"/></svg>
              <span className="qa-session-title truncate">{session.title}</span>
            </button>
            {confirmingDelete === session.sessionId ? (
              <span className="flex shrink-0 gap-1 pr-2">
                <button className="rounded px-1.5 py-0.5 text-[11px] font-bold text-danger hover:bg-danger/10" type="button" disabled={busy} onClick={() => onDelete(session.sessionId)}>确认</button>
                <button className="rounded px-1.5 py-0.5 text-[11px] text-text-muted hover:bg-bg-subtle" type="button" disabled={busy} onClick={onCancelDelete}>取消</button>
              </span>
            ) : (
              <button className="hidden shrink-0 rounded p-1 text-text-muted opacity-0 transition-colors hover:bg-danger/10 hover:text-danger group-hover:opacity-100" type="button" disabled={busy}
                onClick={(e) => { e.stopPropagation(); onRequestDelete(session.sessionId); }} aria-label="删除">
                <svg className="h-3 w-3" viewBox="0 0 14 14" fill="none" stroke="currentColor" strokeWidth="1.5"><line x1="2" y1="2" x2="12" y2="12" /><line x1="12" y1="2" x2="2" y2="12" /></svg>
              </button>
            )}
          </div>
        ))}
      </div>

      {/* Tool menu */}
      <div className="border-t border-border px-3 pb-3 pt-2">
        <p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted mb-1">工具</p>
        {[
          { label: "聊天", icon: "M21 12c0 4.418-4.03 8-9 8a9.86 9.86 0 0 1-4.255-.949L3 20l1.395-3.72C3.512 15.042 3 13.574 3 12c0-4.418 4.03-8 9-8s9 3.582 9 8z" },
          { label: "摘要", icon: "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6M8 13h8M8 17h6" },
          { label: "AI 检测", icon: "M11 11m-8 0a8 8 0 1 0 16 0 8 8 0 1 0-16 0M21 21l-4.35-4.35" },
          { label: "抽卡", icon: "M3 3h18v18H3zM9 12l2 2 4-4" },
          { label: "科研", icon: "M10 2v7.31M14 9.3V2M8.5 2h7M14 9.3a6.5 6.5 0 1 1-4 0" },
        ].map((tool) => (
          <div key={tool.label} className="flex cursor-pointer items-center gap-2 rounded-sm px-2.5 py-2 text-[13px] text-text-muted transition-colors hover:bg-bg-subtle">
            <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d={tool.icon}/></svg>
            {tool.label}
          </div>
        ))}
      </div>
    </aside>
  );
}
