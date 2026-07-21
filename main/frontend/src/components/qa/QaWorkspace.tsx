"use client";

import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { AnswerModeSelect } from "@/components/qa/AnswerModeSelect";
import { MessageList } from "@/components/qa/MessageList";
import { QaSessionList } from "@/components/qa/QaSessionList";
import { apiClient, ApiClientError } from "@/lib/api";
import type { AnswerMode, Id, QaMessage, QaSession } from "@/types";

export function QaWorkspace({ kbId }: { kbId: Id }) {
  const [sessions, setSessions] = useState<QaSession[]>([]);
  const [selectedSessionId, setSelectedSessionId] = useState<Id | null>(null);
  const [messages, setMessages] = useState<QaMessage[]>([]);
  const [answerMode, setAnswerMode] = useState<AnswerMode>("concise");
  const [question, setQuestion] = useState("");
  const [loading, setLoading] = useState(true);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [creating, setCreating] = useState(false);
  const [sending, setSending] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const sessionRequestId = useRef(0);
  const questionInput = useRef<HTMLTextAreaElement>(null);

  const loadSession = useCallback(async (sessionId: Id) => {
    const requestId = ++sessionRequestId.current;
    setSelectedSessionId(sessionId);
    setLoadingMessages(true);
    setErrorCode(null);
    try {
      const detail = await apiClient.getQaSession(sessionId);
      if (requestId === sessionRequestId.current) setMessages(detail.messages);
    } catch (error) {
      if (requestId === sessionRequestId.current) {
        setErrorCode(error instanceof ApiClientError ? error.code : "QA_SESSION_LOAD_FAILED");
      }
      throw error;
    } finally {
      if (requestId === sessionRequestId.current) setLoadingMessages(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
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
    };
  }, [kbId, loadSession]);

  async function createSession(title: string): Promise<Id> {
    const response = await apiClient.createQaSession(kbId, title);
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

  async function handleCreate(title: string) {
    setCreating(true);
    setErrorCode(null);
    try {
      await createSession(title);
      questionInput.current?.focus();
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "QA_SESSION_CREATE_FAILED");
    } finally {
      setCreating(false);
    }
  }

  async function handleSend(event: FormEvent) {
    event.preventDefault();
    const trimmedQuestion = question.trim();
    if (!trimmedQuestion || sending) return;

    setSending(true);
    setErrorCode(null);
    let sessionId = selectedSessionId;
    try {
      if (sessionId === null) sessionId = await createSession(trimmedQuestion.slice(0, 120));
      await apiClient.sendQaMessage(sessionId, { question: trimmedQuestion, answerMode });
      setQuestion("");
      await loadSession(sessionId);
    } catch (error) {
      const sendErrorCode = error instanceof ApiClientError ? error.code : "QA_MESSAGE_SEND_FAILED";
      if (sessionId !== null) {
        try {
          await loadSession(sessionId);
        } catch {
          // loadSession already preserves the stable history-load error code.
        }
      }
      setErrorCode(sendErrorCode);
    } finally {
      setSending(false);
    }
  }

  function retryQuestion(value: string) {
    setQuestion(value);
    requestAnimationFrame(() => questionInput.current?.focus());
  }

  return (
    <div className="qa-layout">
      <QaSessionList
        sessions={sessions}
        selectedSessionId={selectedSessionId}
        creating={creating}
        onCreate={handleCreate}
        onSelect={(sessionId) => loadSession(sessionId).catch(() => undefined)}
      />
      <section className="qa-main" aria-busy={sending || loadingMessages}>
        <header className="qa-main-header">
          <div>
            <span className="eyebrow">GROUNDED RESEARCH</span>
            <h2>追溯到论文原文的回答</h2>
          </div>
          {selectedSessionId ? <span className="qa-session-id">Session {selectedSessionId}</span> : null}
        </header>
        {errorCode ? <p className="error-text qa-error" role="alert">操作未完成：{errorCode}</p> : null}
        {loading ? <p className="qa-loading">正在加载会话…</p> : null}
        {loadingMessages ? <p className="qa-loading">正在恢复历史消息…</p> : <MessageList messages={messages} onRetry={retryQuestion} />}
        <form className="qa-composer" onSubmit={handleSend}>
          <label htmlFor="qa-question">研究问题</label>
          <textarea
            id="qa-question"
            ref={questionInput}
            className="input"
            maxLength={4000}
            placeholder="例如：这些论文如何比较不同注意力机制？"
            value={question}
            disabled={sending}
            onChange={(event) => setQuestion(event.target.value)}
          />
          <div className="qa-composer-actions">
            <AnswerModeSelect value={answerMode} disabled={sending} onChange={setAnswerMode} />
            <button className="button" type="submit" disabled={sending || !question.trim()}>
              {sending ? "正在分析证据…" : "发送问题"}
            </button>
          </div>
          <p className="meta">只基于当前个人知识库；证据不足时会明确拒答。</p>
        </form>
      </section>
    </div>
  );
}
