"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, PaperDetailResponse } from "@/types";

export default function PaperDetailPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const paperId = params.id as Id;
  const [detail, setDetail] = useState<PaperDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [targetParagraphId, setTargetParagraphId] = useState<string | null>(null);

  useEffect(() => {
    setTargetParagraphId(new URLSearchParams(window.location.search).get("paragraphId"));
  }, []);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    let cancelled = false;
    apiClient
      .getPaperDetail(paperId)
      .then((response) => {
        if (!cancelled) {
          setDetail(response);
          setErrorCode(null);
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_DETAIL_LOAD_FAILED");
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [paperId, router]);

  useEffect(() => {
    if (!detail || !targetParagraphId) return;
    const target = document.getElementById(`paragraph-${targetParagraphId}`);
    target?.scrollIntoView({ block: "center" });
    target?.focus({ preventScroll: true });
  }, [detail, targetParagraphId]);

  return (
    <AppShell title="论文详情" eyebrow={`Paper ${paperId}`}>
      {loading ? <p>正在加载论文详情</p> : null}
      {errorCode ? <p className="error-text">加载论文详情失败：{errorCode}</p> : null}
      {detail ? (
        <div className="grid-two">
          <section className="panel">
            <div className="toolbar">
              <div>
                <h2>{detail.paper.originalFilename}</h2>
                <p className="meta">
                  {detail.paper.pageCount ?? 0} 页 · {detail.paragraphs.length} 段 · {detail.paper.fileSize ?? 0} B
                </p>
              </div>
              <PaperStatusBadge status={detail.paper.status} />
            </div>
          </section>

          <section className="panel">
            <h2>解析段落</h2>
            {detail.paragraphs.length === 0 ? (
              <p className="empty-state">还没有解析段落。</p>
            ) : (
              <div className="stack">
                {detail.paragraphs.map((paragraph) => (
                  <article
                    className={`paragraph-item${String(paragraph.id) === targetParagraphId ? " paragraph-target" : ""}`}
                    id={`paragraph-${paragraph.id}`}
                    key={paragraph.id}
                    tabIndex={-1}
                  >
                    <p className="meta">
                      第 {paragraph.pageNo} 页 · 第 {paragraph.paragraphIndex + 1} 段
                    </p>
                    <p>{paragraph.text}</p>
                  </article>
                ))}
              </div>
            )}
          </section>
        </div>
      ) : null}
    </AppShell>
  );
}
