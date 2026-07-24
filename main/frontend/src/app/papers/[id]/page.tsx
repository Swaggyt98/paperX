"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperReaderLayout } from "@/components/paper/PaperReaderLayout";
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

  return (
    <AppShell title="论文详情" eyebrow={`Paper ${paperId}`}>
      {loading ? <p>正在加载论文详情</p> : null}
      {errorCode ? <p className="error-text">加载论文详情失败：{errorCode}</p> : null}
      {detail ? (
        <PaperReaderLayout detail={detail} targetPageNo={null} targetParagraphId={targetParagraphId} />
      ) : null}
    </AppShell>
  );
}
