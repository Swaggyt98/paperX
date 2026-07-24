"use client";

import { useEffect, useMemo, useState } from "react";
import { Suspense } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { KnowledgeBaseSelector } from "@/components/qa/KnowledgeBaseSelector";
import { QaWorkspace } from "@/components/qa/QaWorkspace";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, KnowledgeBase } from "@/types";

function AiChatPageInner() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const initialKbId = searchParams.get("kbId");
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBase[]>([]);
  const [selectedKbId, setSelectedKbId] = useState<Id | null>(initialKbId);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  useEffect(() => {
    if (!hasAccessToken()) { router.replace("/login"); return; }
    let cancelled = false;
    apiClient.listKnowledgeBases()
      .then((response) => {
        if (cancelled) return;
        setKnowledgeBases(response.list);
        const exists = initialKbId && response.list.some((kb) => String(kb.id) === String(initialKbId));
        setSelectedKbId(exists ? initialKbId : null);
        setErrorCode(initialKbId && !exists ? "KB_NOT_FOUND" : null);
      })
      .catch((error) => { if (!cancelled) setErrorCode(error instanceof ApiClientError ? error.code : "KB_LIST_LOAD_FAILED"); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [initialKbId, router]);

  const selectedKb = useMemo(
    () => knowledgeBases.find((kb) => String(kb.id) === String(selectedKbId)) ?? null,
    [knowledgeBases, selectedKbId],
  );

  return (
    <AppShell title="AI 对话区" eyebrow="Grounded chat">
      <div className="ai-chat-page">
        {loading ? (
          <div className="ai-chat-welcome">
            <p className="ai-chat-welcome-icon">...</p>
            <h2>正在加载…</h2>
          </div>
        ) : errorCode ? (
          <div className="ai-chat-welcome">
            <p className="error-text">{errorCode === "KB_NOT_FOUND" ? "无法访问该知识库" : errorCode}</p>
          </div>
        ) : selectedKb ? (
          <>
            <KnowledgeBaseSelector knowledgeBases={knowledgeBases} selectedId={selectedKbId} onSelect={setSelectedKbId} />
            <QaWorkspace kbId={selectedKb.id} />
          </>
        ) : knowledgeBases.length > 0 ? (
          <div className="ai-chat-welcome">
            <p className="ai-chat-welcome-icon">💬</p>
            <h2>你想了解什么？</h2>
            <p className="ai-chat-welcome-hint">在上方选择一个知识库，然后基于论文原文提问</p>
            <KnowledgeBaseSelector knowledgeBases={knowledgeBases} selectedId={selectedKbId} onSelect={setSelectedKbId} />
          </div>
        ) : (
          <div className="ai-chat-welcome">
            <p className="ai-chat-welcome-icon">📖</p>
            <h2>还没有知识库</h2>
            <p className="ai-chat-welcome-hint">创建知识库并上传论文后，就可以在这里提问了</p>
          </div>
        )}
      </div>
    </AppShell>
  );
}

export default function AiChatPage() {
  return (
    <Suspense fallback={<div className="ai-chat-welcome"><h2>正在加载 AI 对话区…</h2></div>}>
      <AiChatPageInner />
    </Suspense>
  );
}
