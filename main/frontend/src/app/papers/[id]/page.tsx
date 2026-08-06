"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperReaderLayout } from "@/components/paper/PaperReaderLayout";
import { PaperTagsEditor } from "@/components/paper/PaperTagsEditor";
import { apiClient } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { CitationDetail, Id, PaperDetailResponse } from "@/types";

function positivePage(value: string | null): number | null {
  if (!value) return null;
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}

function samePaper(left: Id, right: Id): boolean {
  return String(left) === String(right);
}

export default function PaperDetailPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const searchParams = useSearchParams();
  const paperId = params.id as Id;
  const targetPageNo = positivePage(searchParams.get("page"));
  const targetParagraphId = searchParams.get("paragraphId");
  const citationId = searchParams.get("citationId");
  const [detail, setDetail] = useState<PaperDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [citationDetail, setCitationDetail] = useState<CitationDetail | null>(null);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    let cancelled = false;
    apiClient
      .getPaperDetail(paperId)
      .then((paperDetail) => {
        if (cancelled) return;
        setDetail(paperDetail);
        setErrorCode(null);
      })
      .catch(() => {
        if (!cancelled) setErrorCode("PAPER_DETAIL_LOAD_FAILED");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [paperId, router]);

  useEffect(() => {
    if (!citationId) {
      setCitationDetail(null);
      return;
    }
    let cancelled = false;
    apiClient
      .getCitation(citationId)
      .then((next) => {
        if (cancelled) return;
        setCitationDetail(next);
      })
      .catch(() => {
        if (!cancelled) setCitationDetail(null);
      });
    return () => {
      cancelled = true;
    };
  }, [citationId]);

  const citationBbox =
    citationDetail && citationDetail.bbox && samePaper(citationDetail.paperId, paperId)
      ? { pageNo: citationDetail.pageNo, bbox: citationDetail.bbox }
      : null;

  return (
    <AppShell title="论文详情" eyebrow={`Paper ${paperId}`}>
      {loading ? <p>正在加载论文详情</p> : null}
      {errorCode ? <p className="error-text">加载论文详情失败：{errorCode}</p> : null}
      {detail ? (
        <div className="paper-detail-stack">
          <PaperTagsEditor
            knowledgeBaseId={detail.paper.knowledgeBaseId ?? 0}
            paper={detail.paper}
            onUpdated={(updated) => setDetail({ ...detail, paper: updated })}
          />
          <PaperReaderLayout
            detail={detail}
            targetPageNo={targetPageNo}
            targetParagraphId={targetParagraphId}
            citationBbox={citationBbox}
          />
        </div>
      ) : null}
    </AppShell>
  );
}