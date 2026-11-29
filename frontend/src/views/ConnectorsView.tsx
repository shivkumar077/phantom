import { EmptyState, Panel, StatusBadge, toneForLifecycle } from '../components/ui/Primitives';
import { useCommandCenter } from '../context/CommandCenterContext';

export function ConnectorsView() {
  const { mode, connectors } = useCommandCenter();

  return (
    <Panel
      title="Customer-Side Connectors (PCP v1)"
      subtitle="Outbound-only mTLS Java connectors executing inside private customer boundaries."
    >
      {mode === 'live' && (
        <div className="alert-box warn">
          <span>
            <strong>Backend Endpoint Gap:</strong> Connector endpoints currently operate on{' '}
            <span className="mono">/pcp/v1/**</span> using mTLS client certificates. A human
            OIDC-authenticated <span className="mono">GET /api/v1/connectors</span> control-plane
            listing endpoint is not yet implemented on the backend.
          </span>
        </div>
      )}

      <div className="alert-box info">
        <span>
          Private keys, client certificate PEMs, and one-time enrollment tokens are{' '}
          <strong>never</strong> displayed in the Command Center.
        </span>
      </div>

      {connectors.length === 0 ? (
        <EmptyState
          title="No connector inventory available in Live Mode"
          description="Use Demo Mode to inspect the connector telemetry layout, or add a human connector-listing endpoint to the control plane."
        />
      ) : (
        <div className="table-wrap">
          <table className="cc-table">
            <thead>
              <tr>
                <th>Connector</th>
                <th>Cluster / Env</th>
                <th>Status</th>
                <th>Capabilities</th>
                <th>Discovery</th>
                <th>Last Heartbeat</th>
              </tr>
            </thead>
            <tbody>
              {connectors.map((c) => (
                <tr key={c.id}>
                  <td style={{ color: 'var(--text-primary)', fontWeight: 500 }}>
                    {c.name}
                    <div className="mono" style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>
                      {c.protocolVersion} · {c.connectorVersion}
                    </div>
                  </td>
                  <td>
                    {c.clusterName}
                    <div className="mono" style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>
                      {c.environmentName}
                    </div>
                  </td>
                  <td>
                    <StatusBadge tone={toneForLifecycle(c.status)}>{c.status}</StatusBadge>
                  </td>
                  <td className="mono" style={{ fontSize: '0.72rem' }}>
                    {c.capabilities.join(', ')}
                  </td>
                  <td>{c.discoveryStatus}</td>
                  <td className="mono" style={{ fontSize: '0.72rem' }}>
                    {c.lastHeartbeatAt}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Panel>
  );
}
