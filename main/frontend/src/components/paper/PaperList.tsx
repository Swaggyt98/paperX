import Link from "next/link";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import type { Id, Paper } from "@/types";

type PaperListProps = {
  papers: Paper[];
  manageMode: boolean;
  selected: Set<Id>;
  onSelectionChange: (paperId: Id, checked: boolean) => void;
  activePaperId?: Id | null;
  onPaperSelect?: (paper: Paper) => void;
};

function formatSize(bytes: number | null): string {
  if (bytes == null) return "未知";
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + " KB";
  return (bytes / (1024 * 1024)).toFixed(2) + " MB";
}

function formatTime(iso: string | null): string {
  if (!iso) return "未知";
  const d = new Date(iso);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return y + "/" + m + "/" + day;
}

export function PaperList({ papers, manageMode, selected, onSelectionChange, activePaperId, onPaperSelect }: PaperListProps) {
  const allSelected = manageMode && papers.length > 0 && papers.every((p) => selected.has(p.id));

  if (papers.length === 0) {
    return <p className="py-8 text-center text-sm text-text-muted">还没有论文。上传第一篇 PDF 后会显示解析状态。</p>;
  }

  return (
    <div>
      {manageMode ? (
        <div className="mb-3 flex items-center gap-3">
          <label className="flex items-center gap-2 text-[13px] text-text-muted cursor-pointer">
            <input type="checkbox" checked={allSelected} onChange={(e) => { papers.forEach((p) => onSelectionChange(p.id, e.target.checked)); }} className="w-4 h-4 accent-brand" />
            全选
          </label>
        </div>
      ) : null}
      {papers.map((paper) => (
        <div
          key={paper.id}
          className={"mb-2 flex items-center gap-4 rounded-md border bg-bg p-3.5 transition-colors hover:border-brand " + (String(activePaperId) === String(paper.id) ? "border-brand bg-brand-soft/30" : "border-border")}
          onClick={() => onPaperSelect?.(paper)}
        >
          {manageMode ? (
            <input type="checkbox" checked={selected.has(paper.id)} onChange={(e) => onSelectionChange(paper.id, e.target.checked)} className="w-4 h-4 shrink-0 accent-brand" />
          ) : null}
          {/* Paper icon */}
          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded bg-gradient-to-br from-amber-200 to-amber-400 text-amber-900">
            <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/><path d="M8 13h8M8 17h6"/></svg>
          </div>
          {/* Info */}
          <div className="min-w-0 flex-1">
            <Link href={"/papers/" + paper.id} onClick={(event) => event.stopPropagation()} className="text-sm font-medium text-text hover:text-brand transition-colors">{paper.originalFilename}</Link>
            <div className="mt-1 flex gap-2.5 text-xs text-text-muted">
              <span>{formatSize(paper.fileSize ?? null)}</span>
              <span>·</span>
              <span>{formatTime(paper.createdAt ?? null)}</span>
              {paper.pageCount ? <><span>·</span><span>{paper.pageCount} 页</span></> : null}
            </div>
          </div>
          {/* Status pill */}
          <PaperStatusBadge status={paper.status} />
          {/* Actions */}
          <div className="flex gap-1.5 shrink-0">
            <Link href={"/papers/" + paper.id} className="flex h-7 w-7 items-center justify-center rounded-md bg-bg-subtle text-text-muted transition-colors hover:bg-brand-soft hover:text-brand" title="查看">
              <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
            </Link>
            <button className="flex h-7 w-7 items-center justify-center rounded-md bg-bg-subtle text-text-muted transition-colors hover:bg-brand-soft hover:text-brand" title="提问">
              <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M21 12c0 4.418-4.03 8-9 8a9.86 9.86 0 0 1-4.255-.949L3 20l1.395-3.72C3.512 15.042 3 13.574 3 12c0-4.418 4.03-8 9-8s9 3.582 9 8z"/></svg>
            </button>
          </div>
        </div>
      ))}
    <div className="paper-list-container">
      <table className="table paper-table">
        <thead>
          <tr>
            {manageMode ? (
              <th className="col-check">
                <input type="checkbox" checked={allSelected}
                  onChange={(e) => { papers.forEach((p) => onSelectionChange(p.id, e.target.checked)); }} />
              </th>
            ) : null}
            <th className="col-name">论文</th>
            <th className="col-status">状态</th>
            <th className="col-size">大小</th>
            <th className="col-time">上传时间</th>
          </tr>
        </thead>
        <tbody>
          {papers.map((paper) => (
            <tr key={paper.id} className={manageMode && selected.has(paper.id) ? "paper-row-selected" : ""}>
              {manageMode ? (
                <td className="col-check">
                  <input type="checkbox" checked={selected.has(paper.id)}
                    onChange={(e) => onSelectionChange(paper.id, e.target.checked)} />
                </td>
              ) : null}
              <td className="col-name">
                <Link href={"/papers/" + paper.id}>{paper.originalFilename}</Link>
                {paper.status === "FAILED" && paper.errorCode ? <p className="error-text">{paper.errorCode}</p> : null}
                {paper.tags && paper.tags.length > 0 ? (
                  <div className="tag-row paper-tag-row" data-testid={"paper-tags-" + paper.id}>
                    {paper.tags.map((tag) => (
                      <span key={tag} className="tag paper-tag-chip">{tag}</span>
                    ))}
                  </div>
                ) : null}
              </td>
              <td className="col-status"><PaperStatusBadge status={paper.status} /></td>
              <td className="col-size">{formatSize(paper.fileSize ?? null)}</td>
              <td className="col-time">{formatTime(paper.createdAt ?? null)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
