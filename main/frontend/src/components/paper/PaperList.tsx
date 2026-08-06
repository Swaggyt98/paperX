import Link from "next/link";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import type { Id, Paper } from "@/types";

type PaperListProps = {
  papers: Paper[];
  manageMode: boolean;
  selected: Set<Id>;
  onSelectionChange: (paperId: Id, checked: boolean) => void;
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

export function PaperList({ papers, manageMode, selected, onSelectionChange }: PaperListProps) {
  const allSelected = manageMode && papers.length > 0 && papers.every((p) => selected.has(p.id));

  if (papers.length === 0) {
    return <p className="empty-state">还没有论文。上传第一篇 PDF 后会显示解析状态。</p>;
  }

  return (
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