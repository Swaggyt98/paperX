"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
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
  const [loadErrorCode, setLoadErrorCode] = useState<string | null>(null);
  const [uploadErrorCode, setUploadErrorCode] = useState<string | null>(null);
  const refreshId = useRef(0);

  const processingCount = useMemo(() => papers.filter((paper) => paper.status === "PROCESSING").length, [papers]);

  const loadPapers = useCallback(async () => {
    const requestId = ++refreshId.current;

    try {
      const response = await apiClient.listPapers(kbId);
      if (requestId === refreshId.current) {
        setPapers(response.list);
        setLoadErrorCode(null);
      }
    } catch (error) {
      if (requestId === refreshId.current) {
        setLoadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED");
      }
      throw error;
    }
  }, [kbId]);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    loadPapers()
      .catch(() => undefined)
      .finally(() => setLoading(false));
  }, [loadPapers, router]);

  useEffect(() => {
    if (processingCount === 0) {
      return;
    }

    let cancelled = false;
    let timer: number | undefined;

    const poll = async () => {
      try {
        await loadPapers();
      } catch {
        // The refresh function records the stable error code for the active request.
      } finally {
        if (!cancelled) {
          timer = window.setTimeout(poll, 5000);
        }
      }
    };

    timer = window.setTimeout(poll, 5000);

    return () => {
      cancelled = true;
      if (timer !== undefined) {
        window.clearTimeout(timer);
      }
    };
  }, [loadPapers, processingCount]);

  async function handleUpload(file: File, copyrightConfirmed: boolean) {
    setUploadErrorCode(null);
    try {
      await apiClient.uploadPaper(kbId, file, copyrightConfirmed);
    } catch (error) {
      setUploadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_UPLOAD_FAILED");
      throw error;
    }

    try {
      await loadPapers();
    } catch {
      // The upload already succeeded, so the panel should reset instead of offering a retry.
    }
  }

  return (
    <AppShell title="知识库工作台" eyebrow={`Knowledge base ${kbId}`}>
      <section className="toolbar">
        <p className="meta">
          共 {papers.length} 篇论文 · {processingCount} 篇解析中
        </p>
      </section>
      {uploadErrorCode ? <p className="error-text">上传失败：{uploadErrorCode}</p> : null}
      {loadErrorCode ? <p className="error-text">加载或刷新失败：{loadErrorCode}</p> : null}
      <div className="grid-two">
        <section>
          <PaperUploadPanel onUpload={handleUpload} />
          {loading ? <p>正在加载论文</p> : <PaperList papers={papers} />}
        </section>
        <AskEntryPanel kbId={kbId} />
      </div>
    </AppShell>
  );
}
