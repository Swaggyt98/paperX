import Link from "next/link";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import type { Id, Paper } from "@/types";

type PaperListProps = {
  papers: Paper[];
  manageMode: boolean;
  selected: Set<Id>;
  onSelectionChange: (paperId: Id, checked: boolean) => void;
};

export function PaperList({ papers, manageMode, selected, onSelectionChange }: PaperListProps) {
  const allSelected = manageMode && papers.length > 0 && papers.every((p) => selected.has(p.id));

  if (papers.length === 0) {
    return <p className="empty-state">{'\u8fd8\u6ca1\u6709\u8bba\u6587\u3002\u4e0a\u4f20\u7b2c\u4e00\u7bc7 PDF \u540e\u4f1a\u663e\u793a\u89e3\u6790\u72b6\u6001\u3002'}</p>;
  }

  return (
    <table className="table">
      <thead>
        <tr>
          {manageMode ? (
            <th className="col-check">
              <input
                type="checkbox"
                checked={allSelected}
                onChange={(e) => {
                  papers.forEach((p) => onSelectionChange(p.id, e.target.checked));
                }}
              />
            </th>
          ) : null}
          <th>{'\u8bba\u6587'}</th>
          <th>{'\u72b6\u6001'}</th>
          <th>{'\u5927\u5c0f'}</th>
          <th>{'\u4e0a\u4f20\u65f6\u95f4'}</th>
        </tr>
      </thead>
      <tbody>
        {papers.map((paper) => (
          <tr key={paper.id} className={manageMode && selected.has(paper.id) ? "paper-row-selected" : ""}>
            {manageMode ? (
              <td className="col-check">
                <input
                  type="checkbox"
                  checked={selected.has(paper.id)}
                  onChange={(e) => onSelectionChange(paper.id, e.target.checked)}
                />
              </td>
            ) : null}
            <td>
              <Link href={`/papers/${paper.id}`}>{paper.originalFilename}</Link>
              {paper.status === "FAILED" && paper.errorCode ? <p className="error-text">{paper.errorCode}</p> : null}
            </td>
            <td>
              <PaperStatusBadge status={paper.status} />
            </td>
            <td>{paper.fileSize != null ? `${paper.fileSize} B` : '\u672a\u77e5'}</td>
            <td>{paper.createdAt ?? '\u672a\u77e5'}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}