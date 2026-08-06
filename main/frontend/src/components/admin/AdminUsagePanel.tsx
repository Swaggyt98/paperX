"use client";

import { useState } from "react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { AdminUsageResponse } from "@/types";

function todayIso(): string {
  return new Date().toISOString().slice(0, 10);
}

function thirtyDaysAgoIso(): string {
  const d = new Date();
  d.setUTCDate(d.getUTCDate() - 30);
  return d.toISOString().slice(0, 10);
}

export function AdminUsagePanel() {
  const [from, setFrom] = useState(thirtyDaysAgoIso());
  const [to, setTo] = useState(todayIso());
  const [usage, setUsage] = useState<AdminUsageResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function loadUsage() {
    setLoading(true);
    setErrorCode(null);
    setErrorMessage(null);
    try {
      const response = await apiClient.getAdminUsage(from, to);
      setUsage(response);
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "ADMIN_USAGE_FAILED");
      setErrorMessage("加载用量失败");
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="panel">
      <header className="panel-header">
        <h2>用量统计</h2>
        <div className="filter-row">
          <label>
            开始日期
            <input type="date" value={from} onChange={(event) => setFrom(event.target.value)} />
          </label>
          <label>
            结束日期
            <input type="date" value={to} onChange={(event) => setTo(event.target.value)} />
          </label>
          <button type="button" onClick={loadUsage} disabled={loading}>
            {loading ? "加载中..." : "查询"}
          </button>
        </div>
      </header>
      {errorCode ? (
        <p className="error-text">
          {errorMessage}：{errorCode}
        </p>
      ) : null}
      {usage ? (
        <div className="usage-grid">
          <div className="usage-card">
            <span className="usage-label">上传数</span>
            <span className="usage-value">{usage.uploadCount}</span>
          </div>
          <div className="usage-card">
            <span className="usage-label">解析数</span>
            <span className="usage-value">{usage.parseCount}</span>
          </div>
          <div className="usage-card">
            <span className="usage-label">问答数</span>
            <span className="usage-value">{usage.qaCount}</span>
          </div>
        </div>
      ) : null}
    </section>
  );
}
