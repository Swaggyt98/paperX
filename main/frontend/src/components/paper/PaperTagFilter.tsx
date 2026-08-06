"use client";

import { useEffect, useMemo, useState } from "react";
import { apiClient } from "@/lib/api";
import type { Id } from "@/types";

type PaperTagFilterProps = {
  knowledgeBaseId: Id;
  selected: string[];
  onChange: (next: string[]) => void;
};

function normalise(value: string): string {
  return value.trim().toLowerCase();
}

export function PaperTagFilter({ knowledgeBaseId, selected, onChange }: PaperTagFilterProps) {
  const [candidates, setCandidates] = useState<string[]>([]);
  const [loaded, setLoaded] = useState(false);

  useEffect(() => {
    let cancelled = false;
    apiClient
      .listPaperTagCandidates(knowledgeBaseId)
      .then((response) => {
        if (cancelled) return;
        setCandidates(response.tags);
        setLoaded(true);
      })
      .catch(() => {
        if (cancelled) return;
        setLoaded(true);
      });
    return () => {
      cancelled = true;
    };
  }, [knowledgeBaseId]);

  const selectedSet = useMemo(() => new Set(selected.map(normalise)), [selected]);

  function toggle(tag: string) {
    const key = normalise(tag);
    if (selectedSet.has(key)) {
      onChange(selected.filter((existing) => normalise(existing) !== key));
    } else {
      onChange([...selected, key]);
    }
  }

  function clear() {
    onChange([]);
  }

  if (loaded && candidates.length === 0) {
    return null;
  }

  return (
    <section className="paper-tag-filter" aria-label="按标签筛选论文">
      <div className="tag-row" data-testid="paper-tag-filter-list">
        {candidates.map((tag) => {
          const key = normalise(tag);
          const active = selectedSet.has(key);
          return (
            <button
              key={tag}
              type="button"
              className={active ? "tag paper-tag-filter-chip is-active" : "tag paper-tag-filter-chip"}
              aria-pressed={active}
              onClick={() => toggle(tag)}
            >
              {tag}
            </button>
          );
        })}
      </div>
      {selected.length > 0 ? (
        <button type="button" className="paper-tag-filter-clear" onClick={clear}>
          清除筛选
        </button>
      ) : null}
    </section>
  );
}