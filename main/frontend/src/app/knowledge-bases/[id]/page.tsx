"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperList } from "@/components/paper/PaperList";
import { PaperUploadPanel } from "@/components/paper/PaperUploadPanel";
import { AskEntryPanel } from "@/components/qa/AskEntryPanel";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, Paper } from "@/types";

export default function KnowledgeBaseWorkbenchPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const kbId = params.id as Id;
  const [papers, setPapers] = useState<Paper[]>([]);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  const processingCount = useMemo(() => papers.filter((paper) => paper.status === "PROCESSING").length, [papers]);

  const loadPapers = useCallback(async () => {
    const response = await apiClient.listPapers(kbId);
    setPapers(response.list);
  }, [kbId]);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    loadPapers()
      .catch((error) => setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED"))
      .finally(() => setLoading(false));
  }, [loadPapers, router]);

  useEffect(() => {
    if (processingCount === 0) {
      return;
    }

    const timer = window.setInterval(() => {
      loadPapers().catch((error) => setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED"));
    }, 5000);

    return () => window.clearInterval(timer);
  }, [loadPapers, processingCount]);

  async function handleUpload(file: File, copyrightConfirmed: boolean) {
    setErrorCode(null);
    try {
      await apiClient.uploadPaper(kbId, file, copyrightConfirmed);
      await loadPapers();
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_UPLOAD_FAILED");
    }
  }

  return (
    <AppShell title="知识库工作台" eyebrow={`Knowledge base ${kbId}`}>
      <section className="toolbar">
        <p className="meta">
          共 {papers.length} 篇论文 · {processingCount} 篇解析中
        </p>
      </section>
      {errorCode ? <p className="error-text">操作失败：{errorCode}</p> : null}
      <div className="grid-two">
        <section>
          <PaperUploadPanel onUpload={handleUpload} />
          {loading ? <p>正在加载论文</p> : <PaperList papers={papers} />}
        </section>
        <AskEntryPanel />
      </div>
    </AppShell>
  );
}
