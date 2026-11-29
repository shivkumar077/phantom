import { useMemo, useState } from 'react';
import { phantomApi } from '../api/phantomApi';
import { EmptyState, Panel, StatusBadge } from '../components/ui/Primitives';
import { useCommandCenter } from '../context/CommandCenterContext';

export function AuditSecurityView() {
  const {
    mode,
    selectedTenantId,
    selectedTopology,
    experiments,
    selectedExperimentId,
    auditEvents,
    setAuditEventsState,
  } = useCommandCenter();

  const [eventFilter, setEventFilter] = useState('');
  const [actorFilter, setActorFilter] = useState('');
  const [targetFilter, setTargetFilter] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const activeExperimentId = selectedExperimentId || experiments[0]?.id || '';

  async function refreshAudit() {
    if (mode !== 'live' || !selectedTenantId || !selectedTopology || !activeExperimentId) return;
    setLoading(true);
    setError(null);
    try {
      const events = await phantomApi.listExperimentAuditEvents(
        selectedTenantId,
        selectedTopology.id,
        activeExperimentId,
      );
      setAuditEventsState(events);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load audit events.');
    } finally {
      setLoading(false);
    }
  }

  const filtered = useMemo(() => {
    return auditEvents.filter((ev) => {
      if (eventFilter && !ev.eventType.toLowerCase().includes(eventFilter.toLowerCase())) {
        return false;
      }
      if (actorFilter && !ev.actorIdentity.toLowerCase().includes(actorFilter.toLowerCase())) {
        return false;
      }
      if (targetFilter && !ev.summary.toLowerCase().includes(targetFilter.toLowerCase())) {
        return false;
      }
      return true;
    });
  }, [auditEvents, eventFilter, actorFilter, targetFilter]);

  return (
    <Panel
      title="Audit & Security Events"
      subtitle="Immutable append-only audit trail distinguishing verified human principals (user:) from connector principals (connector:)."
      actions={
        mode === 'live' && activeExperimentId ? (
          <button
            type="button"
            className="btn btn-sm"
            disabled={loading}
            onClick={() => void refreshAudit()}
          >
            {loading ? 'Loading...' : 'Refresh Experiment Audit'}
          </button>
        ) : undefined
      }
    >
      {mode === 'live' && (
        <div className="alert-box info">
          <span>
            Live mode queries{' '}
            <span className="mono">/api/v1/topologies/&#123;id&#125;/experiments/&#123;expId&#125;/audit-events</span>.
            A tenant-wide RBAC audit log endpoint (<span className="mono">GET /api/v1/rbac/audit-events</span>)
            is not yet exposed on the backend.
          </span>
        </div>
      )}

      <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
        <input
          aria-label="Filter by event type"
          className="input"
          placeholder="Event type..."
          value={eventFilter}
          onChange={(e) => setEventFilter(e.target.value)}
        />
        <input
          aria-label="Filter by actor"
          className="input"
          placeholder="Actor (user: / connector:)..."
          value={actorFilter}
          onChange={(e) => setActorFilter(e.target.value)}
        />
        <input
          aria-label="Filter by summary or target"
          className="input"
          placeholder="Summary / resource..."
          value={targetFilter}
          onChange={(e) => setTargetFilter(e.target.value)}
        />
      </div>

      {error && (
        <div className="alert-box error" role="alert">
          <span>{error}</span>
        </div>
      )}

      {filtered.length === 0 ? (
        <EmptyState
          title="No matching audit events"
          description="Adjust your filters or select an experiment to inspect its audit trail."
        />
      ) : (
        <div className="table-wrap">
          <table className="cc-table">
            <thead>
              <tr>
                <th>Timestamp</th>
                <th>Event</th>
                <th>Actor Type</th>
                <th>Actor Identity</th>
                <th>Transition</th>
                <th>Summary</th>
              </tr>
            </thead>
            <tbody>
              {filtered.map((ev) => {
                const isHuman = ev.actorIdentity.startsWith('user:');
                return (
                  <tr key={ev.id}>
                    <td className="mono" style={{ fontSize: '0.72rem' }}>
                      {ev.createdAt}
                    </td>
                    <td className="mono">{ev.eventType}</td>
                    <td>
                      <StatusBadge tone={isHuman ? 'info' : 'ok'}>
                        {isHuman ? 'HUMAN_OIDC' : 'CONNECTOR_MTLS'}
                      </StatusBadge>
                    </td>
                    <td className="mono">{ev.actorIdentity}</td>
                    <td className="mono" style={{ fontSize: '0.72rem' }}>
                      {ev.fromState ?? '—'} → {ev.toState ?? '—'}
                    </td>
                    <td>{ev.summary}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </Panel>
  );
}
