import Link from "next/link";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import type { Paper } from "@/types";

export function PaperList({ papers }: { papers: Paper[] }) {
  if (papers.length === 0) {
    return <p className="empty-state">还没有论文。上传第一篇 PDF 后会显示解析状态。</p>;
  }

  return (
    <table className="table">
      <thead>
        <tr>
          <th>论文</th>
          <th>状态</th>
          <th>大小</th>
          <th>上传时间</th>
        </tr>
      </thead>
      <tbody>
        {papers.map((paper) => (
          <tr key={paper.id}>
            <td>
              <Link href={`/papers/${paper.id}`}>{paper.originalFilename}</Link>
              {paper.status === "FAILED" && paper.errorCode ? <p className="error-text">{paper.errorCode}</p> : null}
            </td>
            <td>
              <PaperStatusBadge status={paper.status} />
            </td>
            <td>{paper.fileSize != null ? `${paper.fileSize} B` : "未知"}</td>
            <td>{paper.createdAt ?? "未知"}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
