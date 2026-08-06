"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { AdminParseFailure } from "@/types";

export function AdminParseFailuresPanel() {
  const [failures, setFailures] = useState<AdminParseFailure[]>([]);
  const [loading, setLoading] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function loadFailures() {
    setLoading(true);
    setErrorCode(null);
    setErrorMessage(null);
    try {
      const response = await apiClient.listAdminParseFailures(50);
      setFailures(response.list);
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "ADMIN_PARSE_FAILURES_FAILED");
      setErrorMessage("加载解析失败列表失败");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadFailures();
  }, []);

  return (
    <section className="panel">
      <header className="panel-header">
        <h2>解析失败 · {failures.length}</h2>
        <button type="button" onClick={loadFailures} disabled={loading}>
          {loading ? "加载中..." : "刷新"}
        </button>
      </header>
      {errorCode ? (
        <p className="error-text">
          {errorMessage}：{errorCode}
        </p>
      ) : null}
      <table className="admin-table">
        <thead>
          <tr>
            <th>论文 ID</th>
            <th>文件名</th>
            <th>所属用户</th>
            <th>错误码</th>
            <th>错误信息</th>
            <th>结束时间</th>
          </tr>
        </thead>
        <tbody>
          {failures.map((row) => (
            <tr key={row.paperId}>
              <td>{row.paperId}</td>
              <td>{row.originalFilename}</td>
              <td>{row.ownerUsername}</td>
              <td>{row.errorCode ?? "-"}</td>
              <td>{row.errorMessage ?? "-"}</td>
              <td>{row.finishedAt ? new Date(row.finishedAt).toLocaleString() : "-"}</td>
            </tr>
          ))}
          {failures.length === 0 ? (
            <tr>
              <td colSpan={6} className="empty-cell">暂无解析失败</td>
            </tr>
          ) : null}
        </tbody>
      </table>
    </section>
  );
}
