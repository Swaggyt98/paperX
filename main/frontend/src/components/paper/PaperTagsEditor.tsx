"use client";

import { useEffect, useMemo, useState } from "react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { Id, Paper, PaperTagsResponse } from "@/types";

type PaperTagsEditorProps = {
  knowledgeBaseId: Id;
  paper: Paper;
  onUpdated: (paper: Paper, candidates: string[]) => void;
};

const MAX_TAG_LENGTH = 40;
const MAX_TAGS = 24;

function normaliseDraft(value: string): string {
  return value.trim().toLowerCase().replace(/\s+/g, "-");
}

export function PaperTagsEditor({ knowledgeBaseId, paper, onUpdated }: PaperTagsEditorProps) {
  const initialTags = useMemo(() => Array.from(new Set((paper.tags ?? []).map(normaliseDraft))), [paper.tags, paper.id]);
  const [draft, setDraft] = useState("");
  const [candidates, setCandidates] = useState<string[]>([]);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    let cancelled = false;
    apiClient
      .listPaperTagCandidates(knowledgeBaseId)
      .then((response) => {
        if (cancelled) return;
        setCandidates(response.tags);
      })
      .catch(() => {
        if (cancelled) return;
        setCandidates([]);
      });
    return () => {
      cancelled = true;
    };
  }, [knowledgeBaseId]);

  const currentTags = paper.tags ?? [];
  const remaining = useMemo(() => {
    const used = new Set(currentTags.map(normaliseDraft));
    return candidates.filter((tag) => !used.has(normaliseDraft(tag)));
  }, [candidates, currentTags]);

  const draftError = (() => {
    const candidate = normaliseDraft(draft);
    if (candidate.length === 0) return null;
    if (candidate.length > MAX_TAG_LENGTH) return "Tag 超过 40 字符";
    if (currentTags.some((tag) => normaliseDraft(tag) === candidate)) return "Tag 已存在";
    if (currentTags.length >= MAX_TAGS) return "单篇论文最多 24 个标签";
    return null;
  })();

  async function commitTags(nextTags: string[]) {
    setSubmitting(true);
    setErrorCode(null);
    setErrorMessage(null);
    try {
      const response: PaperTagsResponse = await apiClient.updatePaperTags(paper.id, nextTags);
      setCandidates(response.candidates);
      onUpdated(response.paper, response.candidates);
      setDraft("");
    } catch (error) {
      if (error instanceof ApiClientError) {
        setErrorCode(error.code);
        setErrorMessage(error.message ?? null);
      } else {
        setErrorCode("PAPER_TAGS_FAILED");
        setErrorMessage("保存标签失败");
      }
    } finally {
      setSubmitting(false);
    }
  }

  function handleAdd() {
    const candidate = normaliseDraft(draft);
    if (!candidate || draftError) return;
    const deduped = Array.from(new Set([...currentTags, candidate].map(normaliseDraft)));
    void commitTags(deduped);
  }

  function handleRemove(tag: string) {
    const target = normaliseDraft(tag);
    const deduped = currentTags.filter((existing) => normaliseDraft(existing) !== target);
    void commitTags(deduped);
  }

  function handleApplySuggestion(tag: string) {
    if (currentTags.some((existing) => normaliseDraft(existing) === normaliseDraft(tag))) return;
    const deduped = Array.from(new Set([...currentTags, tag].map(normaliseDraft)));
    void commitTags(deduped);
  }

  return (
    <section className="paper-tags-editor" aria-label="论文标签">
      <h3>标签</h3>
      <div className="tag-row" data-testid="paper-tags-current">
        {currentTags.length === 0 ? (
          <span className="meta">尚未添加标签</span>
        ) : (
          currentTags.map((tag) => (
            <span key={tag} className="tag paper-tag">
              {tag}
              <button
                type="button"
                className="paper-tag-remove"
                aria-label={`移除 ${tag}`}
                disabled={submitting}
                onClick={() => handleRemove(tag)}
              >
                ×
              </button>
            </span>
          ))
        )}
      </div>
      <form
        className="paper-tags-form"
        onSubmit={(event) => {
          event.preventDefault();
          handleAdd();
        }}
      >
        <label>
          添加新标签
          <input
            className="input"
            value={draft}
            maxLength={MAX_TAG_LENGTH + 5}
            disabled={submitting}
            onChange={(event) => {
              setDraft(event.target.value);
              setErrorCode(null);
              setErrorMessage(null);
            }}
            placeholder="例如 rag / llm"
            aria-label="添加新标签"
          />
        </label>
        <button className="button button-secondary" type="submit" disabled={submitting || !draft.trim() || Boolean(draftError)}>
          {submitting ? "保存中…" : "添加"}
        </button>
      </form>
      {draftError ? <p className="error-text">{draftError}</p> : null}
      {errorCode ? (
        <p className="error-text">
          {errorMessage ? `${errorMessage}: ${errorCode}` : errorCode}
        </p>
      ) : null}
      {remaining.length > 0 ? (
        <div className="paper-tags-suggestions" aria-label="候选标签">
          <p className="meta">本知识库其他论文使用过：</p>
          <div className="tag-row">
            {remaining.map((tag) => (
              <button
                key={tag}
                type="button"
                className="tag paper-tag-suggestion"
                disabled={submitting}
                onClick={() => handleApplySuggestion(tag)}
              >
                {tag}
              </button>
            ))}
          </div>
        </div>
      ) : null}
    </section>
  );
}