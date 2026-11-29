import { useMemo } from 'react';
import {
  EmptyState,
  LoadingSkeleton,
  MetricCard,
  Panel,
  StatusBadge,
  toneForCriticality,
  toneForLifecycle,
} from '../components/ui/Primitives';
import { useCommandCenter } from '../context/CommandCenterContext';

export function DashboardView() {
  const {
    mode,
    oidcConfigured,
    isAuthenticated,
    login,
    enterDemoMode,
    health,
    selectedTenantId,
    projectIdInput,
    setProjectIdInput,
    topologyIdInput,
    setTopologyIdInput,
    loadProjectTopologies,
    loadTopologyById,
    selectedTopology,
    nodes,
    edges,
    snapshots,
    reconciliations,
    scenarios,
    simulationRuns,
    experiments,
    connectors,
    auditEvents,
    dataLoading,
    setRoute,
  } = useCommandCenter();

  const resourceDistribution = useMemo(() => {
    const counts = new Map<string, number>();
    for (const node of nodes) {
      counts.set(node.componentType, (counts.get(node.componentType) ?? 0) + 1);
    }
    return Array.from(counts.entries()).sort((a, b) => b[1] - a[1]);
  }, [nodes]);

  const maxCount = Math.max(1, ...resourceDistribution.map(([, count]) => count));
  const latestSnapshot = snapshots[0] ?? null;
  const latestRec = reconciliations[0] ?? null;
  const pendingApprovals = experiments.filter((e) => e.lifecycleState === 'AWAITING_APPROVAL');
  const staleOrMissingCount = nodes.filter(
    (n) => n.lifecycleState === 'STALE' || n.lifecycleState === 'MISSING',
  ).length;

  return (
    <>
      {mode === 'live' && !isAuthenticated && (
        <Panel
          title="Control Plane Authentication Required"
          subtitle="PHANTOM uses OIDC Authorization Code + PKCE for human access and never stores tokens in localStorage."
          actions={
            <>
              <button
                type="button"
                className="btn btn-primary"
                disabled={!oidcConfigured}
                onClick={() => void login()}
              >
                {oidcConfigured ? 'Sign in with OIDC' : 'OIDC Not Configured'}
              </button>
              <button type="button" className="btn" onClick={enterDemoMode}>
                Launch Demo Mode
              </button>
            </>
          }
        >
          <div className="alert-box info">
            <span>
              {oidcConfigured
                ? 'OIDC provider is configured. Sign in to load your authorized tenant memberships and engineering workspaces.'
                : 'No OIDC client is configured (VITE_OIDC_ISSUER / VITE_OIDC_CLIENT_ID / VITE_OIDC_REDIRECT_URI). Use Demo Mode to evaluate the Command Center with isolated synthetic data.'}
            </span>
          </div>
        </Panel>
      )}

      {mode === 'live' && isAuthenticated && (
        <Panel
          title="Workspace Scope"
          subtitle="Load a Digital Twin topology by Project ID or Topology ID within your selected tenant."
        >
          <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', alignItems: 'center' }}>
            <input
              aria-label="Project ID"
              className="input mono"
              style={{ minWidth: 260 }}
              placeholder="Project UUID"
              value={projectIdInput}
              onChange={(e) => setProjectIdInput(e.target.value)}
            />
            <button
              type="button"
              className="btn"
              disabled={!selectedTenantId || !projectIdInput.trim() || dataLoading}
              onClick={() => void loadProjectTopologies(projectIdInput)}
            >
              Load Project Topologies
            </button>
            <input
              aria-label="Topology ID"
              className="input mono"
              style={{ minWidth: 260 }}
              placeholder="Topology UUID"
              value={topologyIdInput}
              onChange={(e) => setTopologyIdInput(e.target.value)}
            />
            <button
              type="button"
              className="btn btn-primary"
              disabled={!selectedTenantId || !topologyIdInput.trim() || dataLoading}
              onClick={() => void loadTopologyById(topologyIdInput)}
            >
              Load Topology
            </button>
          </div>
        </Panel>
      )}

      <div className="grid-metrics">
        <MetricCard
          label="Control Plane API"
          value={health ? health.status : mode === 'demo' ? 'DEMO' : 'OFFLINE'}
          hint={health ? `App: ${health.application}` : 'Health endpoint unreachable or standalone'}
        />
        <MetricCard
          label="Topology Resources"
          value={nodes.length}
          hint={
            staleOrMissingCount > 0
              ? `${staleOrMissingCount} stale/missing resources detected`
              : selectedTopology
                ? `Topology v${selectedTopology.currentVersion}`
                : 'No topology loaded'
          }
        />
        <MetricCard
          label="Relationships"
          value={edges.length}
          hint={
            latestSnapshot
              ? `Snapshot v${latestSnapshot.versionNumber} (${latestSnapshot.snapshotStatus})`
              : 'No snapshot finalized'
          }
        />
        <MetricCard
          label="Simulations"
          value={simulationRuns.length}
          hint={`${scenarios.length} defined scenarios (SIMULATION_ONLY)`}
        />
        <MetricCard
          label="Pending Approvals"
          value={pendingApprovals.length}
          hint={`${experiments.length} tracked experiment proposals`}
        />
        <MetricCard
          label="Connectors"
          value={mode === 'demo' ? connectors.length : 'N/A'}
          hint={
            mode === 'demo'
              ? `${connectors.filter((c) => c.status === 'ACTIVE').length} active mTLS connectors`
              : 'No human connector-list API yet'
          }
        />
      </div>

      {dataLoading ? (
        <Panel title="Loading Workspace Telemetry">
          <LoadingSkeleton rows={4} />
        </Panel>
      ) : (
        <div className="grid-2">
          <Panel
            title="Infrastructure Resource Distribution"
            subtitle="Counts derived strictly from loaded Digital Twin nodes."
            actions={
              <button type="button" className="btn btn-sm" onClick={() => setRoute('twin')}>
                Open Digital Twin
              </button>
            }
          >
            {resourceDistribution.length === 0 ? (
              <EmptyState
                title="No topology resources loaded"
                description="Load a topology by Project ID / Topology ID or switch to Demo Mode to inspect the distribution."
              />
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
                {resourceDistribution.map(([type, count]) => (
                  <div
                    key={type}
                    style={{
                      display: 'grid',
                      gridTemplateColumns: '120px 1fr 36px',
                      alignItems: 'center',
                      gap: '0.6rem',
                    }}
                  >
                    <span className="mono" style={{ fontSize: '0.72rem', color: 'var(--text-secondary)' }}>
                      {type}
                    </span>
                    <div
                      style={{
                        height: 8,
                        borderRadius: 4,
                        backgroundColor: 'var(--bg-elevated)',
                        overflow: 'hidden',
                      }}
                    >
                      <div
                        style={{
                          width: `${Math.round((count / maxCount) * 100)}%`,
                          height: '100%',
                          backgroundColor: 'var(--accent-primary)',
                        }}
                      />
                    </div>
                    <span className="mono" style={{ fontSize: '0.75rem', textAlign: 'right' }}>
                      {count}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </Panel>

          <Panel
            title="Discovery & Reconciliation"
            subtitle="Latest reconciliation runs from customer-side discovery ingestion."
          >
            {reconciliations.length === 0 ? (
              <EmptyState
                title="No reconciliation runs"
                description="Reconciliation runs appear once a topology receives discovery batches."
              />
            ) : (
              <div className="table-wrap">
                <table className="cc-table">
                  <thead>
                    <tr>
                      <th>Source</th>
                      <th>Status</th>
                      <th>Examined</th>
                      <th>Stale</th>
                      <th>Unresolved</th>
                    </tr>
                  </thead>
                  <tbody>
                    {reconciliations.map((rec) => (
                      <tr key={rec.id}>
                        <td className="mono">{rec.sourceType}</td>
                        <td>
                          <StatusBadge tone={toneForLifecycle(rec.status)}>{rec.status}</StatusBadge>
                        </td>
                        <td>{rec.observationsExamined}</td>
                        <td>{rec.nodesMarkedStale}</td>
                        <td>{rec.unresolvedRelationships}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {latestRec && latestRec.status === 'PARTIAL' && (
              <div className="alert-box warn">
                <span>
                  Latest reconciliation was PARTIAL ({latestRec.nodesMarkedStale} stale nodes,{' '}
                  {latestRec.unresolvedRelationships} unresolved edges).
                </span>
              </div>
            )}
          </Panel>

          <Panel
            title="Recent Experiment Governance"
            subtitle="Non-executing governance proposals and approval states."
            actions={
              <button type="button" className="btn btn-sm" onClick={() => setRoute('experiments')}>
                Manage Experiments
              </button>
            }
          >
            {experiments.length === 0 ? (
              <EmptyState
                title="No experiments loaded"
                description="Create or load an experiment proposal in the Experiments workspace."
              />
            ) : (
              <div className="table-wrap">
                <table className="cc-table">
                  <thead>
                    <tr>
                      <th>Experiment</th>
                      <th>Failure</th>
                      <th>Risk</th>
                      <th>State</th>
                    </tr>
                  </thead>
                  <tbody>
                    {experiments.map((exp) => (
                      <tr key={exp.id}>
                        <td style={{ color: 'var(--text-primary)', fontWeight: 500 }}>{exp.name}</td>
                        <td className="mono">{exp.failureType}</td>
                        <td>
                          <StatusBadge tone={toneForCriticality(exp.riskClassification)}>
                            {exp.riskClassification} ({exp.riskScore})
                          </StatusBadge>
                        </td>
                        <td>
                          <StatusBadge tone={toneForLifecycle(exp.lifecycleState)}>
                            {exp.lifecycleState}
                          </StatusBadge>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Panel>

          <Panel
            title="Recent Audit & Security Events"
            subtitle="Verified human and connector identity trail."
            actions={
              <button type="button" className="btn btn-sm" onClick={() => setRoute('audit')}>
                View Audit Log
              </button>
            }
          >
            {auditEvents.length === 0 ? (
              <EmptyState
                title="No audit events loaded"
                description="Select an experiment to inspect its immutable governance audit trail."
              />
            ) : (
              <div className="table-wrap">
                <table className="cc-table">
                  <thead>
                    <tr>
                      <th>Event</th>
                      <th>Actor</th>
                      <th>Summary</th>
                    </tr>
                  </thead>
                  <tbody>
                    {auditEvents.slice(0, 5).map((ev) => (
                      <tr key={ev.id}>
                        <td className="mono">{ev.eventType}</td>
                        <td className="mono">{ev.actorIdentity}</td>
                        <td>{ev.summary}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Panel>
        </div>
      )}
    </>
  );
}
