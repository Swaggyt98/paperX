"use client";

import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { AnswerModeSelect } from "@/components/qa/AnswerModeSelect";
import { MessageList } from "@/components/qa/MessageList";
import { QaSessionList } from "@/components/qa/QaSessionList";
import { CitationPanel } from "@/components/qa/CitationPanel";
import { apiClient, ApiClientError } from "@/lib/api";
import type { AnswerMode, Id, QaMessage, QaSession } from "@/types";

type BusyAction = "loading" | "creating" | "sending" | "deleting";

export function QaWorkspace({ kbId, sidebarHeader }: { kbId: Id; sidebarHeader?: ReactNode }) {
  const [sessions, setSessions] = useState<QaSession[]>([]);
  const [selectedSessionId, setSelectedSessionId] = useState<Id | null>(null);
  const [messages, setMessages] = useState<QaMessage[]>([]);
  const [answerMode, setAnswerMode] = useState<AnswerMode>("concise");
  const [question, setQuestion] = useState("");
  const [loading, setLoading] = useState(true);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [busyAction, setBusyAction] = useState<BusyAction | null>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [confirmingDelete, setConfirmingDelete] = useState<Id | null>(null);
  const sessionRequestId = useRef(0);
  const operationId = useRef(0);
  const busyRef = useRef(false);
  const questionInput = useRef<HTMLTextAreaElement>(null);
  const busy = loading || busyAction !== null;
  const latestAnswer = [...messages].reverse().find((message) => message.role === "ASSISTANT");

  function rememberSession(session: QaSession) {
    setSessions((current) => {
      const next = current.map((item) => item.sessionId === session.sessionId ? { ...item, ...session } : item);
      if (!next.some((item) => item.sessionId === session.sessionId)) next.push(session);
      return [...next].sort((left, right) => {
        const byUpdatedAt = Date.parse(right.updatedAt || right.createdAt) - Date.parse(left.updatedAt || left.createdAt);
        return byUpdatedAt || Number(right.sessionId) - Number(left.sessionId);
      });
    });
  }

  const beginOperation = useCallback((action: BusyAction) => {
    if (busyRef.current) return null;
    busyRef.current = true;
    const id = ++operationId.current;
    setBusyAction(action);
    return id;
  }, []);

  const finishOperation = useCallback((id: number) => {
    if (id !== operationId.current) return;
    busyRef.current = false;
    setBusyAction(null);
  }, []);

  const loadSession = useCallback(async (sessionId: Id, guarded = true) => {
    const operation = guarded ? beginOperation("loading") : null;
    if (guarded && operation === null) return false;
    const requestId = ++sessionRequestId.current;
    setSelectedSessionId(sessionId);
    setMessages([]);
    setLoadingMessages(true);
    setErrorCode(null);
    try {
      const detail = await apiClient.getQaSession(sessionId);
      if (requestId === sessionRequestId.current) {
        rememberSession(detail.session);
        setMessages(detail.messages);
      }
      return true;
    } catch (error) {
      if (requestId === sessionRequestId.current) {
        setErrorCode(error instanceof ApiClientError ? error.code : "QA_SESSION_LOAD_FAILED");
      }
      throw error;
    } finally {
      if (requestId === sessionRequestId.current) setLoadingMessages(false);
      if (operation !== null) finishOperation(operation);
    }
  }, [beginOperation, finishOperation]);

  useEffect(() => {
    let cancelled = false;
    sessionRequestId.current += 1;
    operationId.current += 1;
    busyRef.current = false;
    setBusyAction(null);
    setLoading(true);
    setLoadingMessages(false);
    setSessions([]);
    setSelectedSessionId(null);
    setMessages([]);
    setErrorCode(null);
    setConfirmingDelete(null);
    apiClient
      .listQaSessions(kbId)
      .then(async (response) => {
        if (cancelled) return;
        setSessions(response.list);
        if (response.list[0]) await loadSession(response.list[0].sessionId);
      })
      .catch((error) => {
        if (!cancelled) setErrorCode(error instanceof ApiClientError ? error.code : "QA_SESSION_LIST_FAILED");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
      sessionRequestId.current += 1;
      operationId.current += 1;
      busyRef.current = false;
    };
  }, [kbId, loadSession]);

  async function createSession(title: string, operation: number): Promise<Id | null> {
    const response = await apiClient.createQaSession(kbId, title);
    if (operation !== operationId.current) return null;
    sessionRequestId.current += 1;
    const now = new Date().toISOString();
    const session: QaSession = {
      sessionId: response.sessionId,
      knowledgeBaseId: kbId,
      title,
      createdAt: now,
      updatedAt: now,
    };
    setSessions((current) => [session, ...current]);
    setSelectedSessionId(response.sessionId);
    setMessages([]);
    return response.sessionId;
  }

  async function handleCreate(title: string): Promise<boolean> {
    const operation = beginOperation("creating");
    if (operation === null) return false;
    setErrorCode(null);
    try {
      const sessionId = await createSession(title, operation);
      if (sessionId === null) return false;
      questionInput.current?.focus();
      return true;
    } catch (error) {
      if (operation !== operationId.current) return false;
      setErrorCode(error instanceof ApiClientError ? error.code : "QA_SESSION_CREATE_FAILED");
      return false;
    } finally {
      finishOperation(operation);
    }
  }

  async function handleSend(event: FormEvent) {
    event.preventDefault();
    const trimmedQuestion = question.trim();
    if (!trimmedQuestion) return;
    const operation = beginOperation("sending");
    if (operation === null) return;

    setErrorCode(null);
    let sessionId = selectedSessionId;
    try {
      if (sessionId === null) {
        sessionId = await createSession(trimmedQuestion.slice(0, 120), operation);
        if (sessionId === null) return;
      }
      await apiClient.sendQaMessage(sessionId, { question: trimmedQuestion, answerMode });
      if (operation !== operationId.current) return;
      setQuestion("");
      await loadSession(sessionId, false);
    } catch (error) {
      if (operation !== operationId.current) return;
      const sendErrorCode = error instanceof ApiClientError ? error.code : "QA_MESSAGE_SEND_FAILED";
      if (sessionId !== null) {
        try {
          await loadSession(sessionId, false);
        } catch {
          // loadSession already preserves the stable history-load error code.
        }
      }
      if (operation !== operationId.current) return;
      setErrorCode(sendErrorCode);
    } finally {
      finishOperation(operation);
    }
  }

  function retryQuestion(value: string) {
    setQuestion(value);
    requestAnimationFrame(() => questionInput.current?.focus());
  }

  async function handleDeleteSession(sessionId: Id) {
    const operation = beginOperation("deleting");
    if (operation === null) return;
    setConfirmingDelete(null);
    try {
      await apiClient.deleteQaSession(sessionId);
      if (operation !== operationId.current) return;
      setSessions((current) => current.filter((s) => s.sessionId !== sessionId));
      if (String(selectedSessionId) === String(sessionId)) {
        const remaining = sessions.filter((s) => s.sessionId !== sessionId);
        if (remaining[0]) {
          await loadSession(remaining[0].sessionId, false);
        } else {
          setSelectedSessionId(null);
          setMessages([]);
        }
      }
    } catch (error) {
      if (operation !== operationId.current) return;
      setErrorCode(error instanceof ApiClientError ? error.code : "QA_SESSION_DELETE_FAILED");
    } finally {
      finishOperation(operation);
    }
  }

  async function handleDeleteMessage(messageId: Id) {
    const operation = beginOperation("deleting");
    if (operation === null) return;
    try {
      await apiClient.deleteQaMessage(messageId);
      if (operation !== operationId.current) return;
      setMessages((current) => current.filter((m) => m.messageId !== messageId));
    } catch (error) {
      if (operation !== operationId.current) return;
      setErrorCode(error instanceof ApiClientError ? error.code : "QA_MESSAGE_DELETE_FAILED");
    } finally {
      finishOperation(operation);
    }
  }

  return (
    <div className="flex flex-1 min-h-0 overflow-hidden">
      <QaSessionList
        key={kbId}
        sessions={sessions}
        selectedSessionId={selectedSessionId}
        busy={busy}
        creating={busyAction === "creating"}
        onCreate={handleCreate}
        onSelect={(sessionId) => loadSession(sessionId).catch(() => undefined)}
        onDelete={handleDeleteSession}
        confirmingDelete={confirmingDelete}
        onRequestDelete={setConfirmingDelete}
        onCancelDelete={() => setConfirmingDelete(null)}
        header={sidebarHeader}
      />
      <section className="flex flex-1 flex-col min-w-0 min-h-0 bg-gradient-to-b from-[#fafafa] via-[#f3f0fc]/60 to-[#fafafa]" aria-busy={busy}>
        {errorCode ? <p className="error-text qa-error" role="alert">操作未完成：{errorCode}</p> : null}
        {loading ? <p className="qa-loading">正在加载会话…</p> : null}
        {loadingMessages ? <p className="qa-loading">正在恢复历史消息…</p> : (
          <MessageList
            messages={messages}
            onRetry={retryQuestion}
            onDeleteMessage={handleDeleteMessage}
            deleting={busyAction === "deleting"}
          />
        )}
        <div className="relative"><div className="absolute inset-[-24px] bg-gradient-to-br from-brand/15 to-blue-500/8 blur-[40px] rounded-[20px] pointer-events-none" /><form className="qa-composer relative z-10 border-t border-border bg-bg p-4" onSubmit={handleSend}>
          <div className="qa-composer-inner">
            <div className="qa-composer-row flex items-center gap-2">
              <label className="sr-only" htmlFor="qa-question">研究问题</label>
              <textarea id="qa-question" ref={questionInput} className="w-full resize-none rounded-2xl border border-border-strong bg-bg p-3.5 text-sm text-text shadow-md outline-none placeholder:text-[#9ca3af] leading-relaxed"
                maxLength={4000}
                placeholder="输入你的研究问题…"
                value={question}
                disabled={busy}
                onChange={(event) => setQuestion(event.target.value)}
              />
              <AnswerModeSelect value={answerMode} disabled={busy} onChange={setAnswerMode} />
              <button type="submit" aria-label="发送问题" className="ml-auto flex h-9 w-9 items-center justify-center rounded-[10px] bg-brand text-white transition-colors hover:bg-brand-hover disabled:opacity-40" disabled={busy || !question.trim()}>
                {busyAction === "sending" ? <svg className="h-4 w-4 animate-spin" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><polyline points="23 4 23 10 17 10"/><polyline points="1 20 1 14 7 14"/><path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15"/></svg> : <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><line x1="22" y1="2" x2="11" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/></svg>}
              </button>
            </div>
          </div>
          
        </form></div></section>
      <CitationPanel citations={latestAnswer?.citations ?? []} evidenceLevel={latestAnswer?.evidenceLevel ?? null} />
    </div>
  );
}
