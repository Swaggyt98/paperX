"use client";

import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { AnswerModeSelect } from "@/components/qa/AnswerModeSelect";
import { MessageList } from "@/components/qa/MessageList";
import { QaSessionList } from "@/components/qa/QaSessionList";
import { apiClient, ApiClientError } from "@/lib/api";
import type { AnswerMode, Id, QaMessage, QaSession } from "@/types";

type BusyAction = "loading" | "creating" | "sending" | "deleting";

export function QaWorkspace({ kbId }: { kbId: Id }) {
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
    <div className="qa-layout">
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
      />
      <section className="qa-main" aria-busy={busy}>
        <header className="qa-main-header">
          <div>
            <span className="eyebrow">GROUNDED RESEARCH</span>
            <h2>追溯到论文原文的回答</h2>
          </div>
          {selectedSessionId ? <span className="qa-session-id">Session {selectedSessionId}</span> : null}
        </header>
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
        <form className="qa-composer" onSubmit={handleSend}>
          <div className="qa-composer-inner">
            <div className="qa-composer-row">
              <label className="sr-only" htmlFor="qa-question">研究问题</label>
              <textarea
                id="qa-question"
                ref={questionInput}
                className="input"
                maxLength={4000}
                placeholder="输入你的研究问题…"
                value={question}
                disabled={busy}
                onChange={(event) => setQuestion(event.target.value)}
              />
              <AnswerModeSelect value={answerMode} disabled={busy} onChange={setAnswerMode} />
              <button className="button" type="submit" disabled={busy || !question.trim()}>
                {busyAction === "sending" ? "分析中…" : "发送问题"}
              </button>
            </div>
          </div>
          
        </form>
      </section>
    </div>
  );
}
