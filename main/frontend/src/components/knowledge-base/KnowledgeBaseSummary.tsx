import type { KnowledgeBaseStats } from "@/types";

type KnowledgeBaseSummaryProps = {
  stats: KnowledgeBaseStats | null;
  loading: boolean;
  errorCode: string | null;
};

const SUCCESS_RING_RADIUS = 32;
const SUCCESS_RING_CIRCUMFERENCE = 2 * Math.PI * SUCCESS_RING_RADIUS;

function formatPercent(value: number): string {
  if (!Number.isFinite(value)) {
    return "0%";
  }
  return Math.round(value * 100) + "%";
}

export function KnowledgeBaseSummary({ stats, loading, errorCode }: KnowledgeBaseSummaryProps) {
  if (loading) {
    return (
      <div className="kb-summary" aria-busy="true" data-testid="kb-summary-loading">
        <p className="meta">正在加载统计信息…</p>
      </div>
    );
  }
  if (errorCode) {
    return (
      <div className="kb-summary" role="alert" data-testid="kb-summary-error">
        <p className="error-text">统计加载失败：{errorCode}</p>
      </div>
    );
  }
  if (!stats) {
    return null;
  }

  const ringOffset = SUCCESS_RING_CIRCUMFERENCE * (1 - Math.min(Math.max(stats.parseSuccessRate, 0), 1));

  return (
    <div className="kb-summary" data-testid="kb-summary">
      <div className="kb-summary-ring" aria-label={"解析成功率 " + formatPercent(stats.parseSuccessRate)}>
        <svg width="84" height="84" viewBox="0 0 84 84" role="img" aria-hidden="true">
          <circle
            cx="42"
            cy="42"
            r={SUCCESS_RING_RADIUS}
            fill="none"
            stroke="var(--line)"
            strokeWidth="6"
          />
          <circle
            cx="42"
            cy="42"
            r={SUCCESS_RING_RADIUS}
            fill="none"
            stroke="var(--success)"
            strokeWidth="6"
            strokeLinecap="round"
            strokeDasharray={SUCCESS_RING_CIRCUMFERENCE}
            strokeDashoffset={ringOffset}
            transform="rotate(-90 42 42)"
          />
        </svg>
        <span className="kb-summary-ring-value">{formatPercent(stats.parseSuccessRate)}</span>
      </div>
      <dl className="kb-summary-grid">
        <div className="kb-summary-cell">
          <dt>论文</dt>
          <dd>
            <strong>{stats.papersTotal}</strong>
            <span className="meta">已解析 {stats.papersParsed} · 解析中 {stats.papersParsing} · 失败 {stats.papersFailed}</span>
          </dd>
        </div>
        <div className="kb-summary-cell">
          <dt>问答</dt>
          <dd>
            <strong>{stats.qaSessionsTotal}</strong>
            <span className="meta">会话总数</span>
          </dd>
        </div>
        <div className="kb-summary-cell">
          <dt>近 7 天检索</dt>
          <dd>
            <strong>{stats.retrievalHits7d}</strong>
            <span className="meta">引用命中率 {formatPercent(stats.citationHitRate7d)}</span>
          </dd>
        </div>
      </dl>
    </div>
  );
}
