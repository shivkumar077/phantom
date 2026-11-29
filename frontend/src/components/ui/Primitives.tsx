import type { ReactNode } from 'react';

export type BadgeTone = 'neutral' | 'ok' | 'warn' | 'critical' | 'info';

export function StatusBadge({ tone = 'neutral', children }: { tone?: BadgeTone; children: ReactNode }) {
  const toneClass = tone === 'neutral' ? '' : `badge-${tone}`;
  return <span className={`badge ${toneClass}`}>{children}</span>;
}

export function Panel({
  title,
  subtitle,
  actions,
  children,
}: {
  title: string;
  subtitle?: string;
  actions?: ReactNode;
  children: ReactNode;
}) {
  return (
    <section className="panel">
      <div className="panel-header">
        <div>
          <h2 className="panel-title">{title}</h2>
          {subtitle && <p className="panel-subtitle">{subtitle}</p>}
        </div>
        {actions && <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>{actions}</div>}
      </div>
      {children}
    </section>
  );
}

export function MetricCard({
  label,
  value,
  hint,
}: {
  label: string;
  value: string | number;
  hint?: string;
}) {
  return (
    <div className="metric-card">
      <span className="metric-label">{label}</span>
      <span className="metric-value">{value}</span>
      {hint && <span className="metric-hint">{hint}</span>}
    </div>
  );
}

export function EmptyState({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: ReactNode;
}) {
  return (
    <div className="empty-state" role="status">
      <strong style={{ color: 'var(--text-primary)' }}>{title}</strong>
      <span style={{ maxWidth: 520, fontSize: '0.82rem' }}>{description}</span>
      {action}
    </div>
  );
}

export function LoadingSkeleton({ rows = 3 }: { rows?: number }) {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.6rem' }} aria-busy="true">
      {Array.from({ length: rows }).map((_, idx) => (
        <div key={idx} className="skeleton-line" style={{ width: `${92 - idx * 8}%` }} />
      ))}
    </div>
  );
}

export function toneForCriticality(level?: string | null): BadgeTone {
  switch (level) {
    case 'CRITICAL':
      return 'critical';
    case 'HIGH':
      return 'warn';
    case 'MEDIUM':
      return 'info';
    default:
      return 'neutral';
  }
}

export function toneForLifecycle(state?: string | null): BadgeTone {
  switch (state) {
    case 'ACTIVE':
    case 'COMPLETED':
    case 'APPROVED':
    case 'FINALIZED':
    case 'ALLOW':
      return 'ok';
    case 'STALE':
    case 'PARTIAL':
    case 'AWAITING_APPROVAL':
    case 'DEGRADED':
      return 'warn';
    case 'MISSING':
    case 'FAILED':
    case 'REJECTED':
    case 'DENY':
    case 'REVOKED':
      return 'critical';
    default:
      return 'info';
  }
}
