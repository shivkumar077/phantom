import { useEffect, useState } from 'react';
import { env } from '../config/env';

interface HealthPayload {
  application: string;
  status: string;
  timestamp: string;
}

type ConnectionState =
  | { kind: 'checking' }
  | { kind: 'connected'; data: HealthPayload }
  | { kind: 'unreachable'; reason: string };

export function PlatformStatusCard() {
  const [state, setState] = useState<ConnectionState>({ kind: 'checking' });

  useEffect(() => {
    const controller = new AbortController();

    async function checkHealth() {
      try {
        const response = await fetch(`${env.apiBaseUrl}/api/v1/health`, {
          signal: controller.signal,
        });
        if (!response.ok) {
          setState({ kind: 'unreachable', reason: `HTTP ${response.status}` });
          return;
        }
        const data = (await response.json()) as HealthPayload;
        setState({ kind: 'connected', data });
      } catch (error) {
        if (error instanceof DOMException && error.name === 'AbortError') {
          return;
        }
        setState({ kind: 'unreachable', reason: 'Control-plane API not reachable' });
      }
    }

    void checkHealth();
    return () => controller.abort();
  }, []);

  return (
    <section className="panel" aria-labelledby="platform-status-heading">
      <div className="panel-header">
        <h2 id="platform-status-heading" className="panel-title">
          Platform Status
        </h2>
        <span className="status-pill status-pill--init">FOUNDATION INITIALIZING</span>
      </div>

      <p className="panel-description">
        The PHANTOM platform foundation is being initialized. Core control-plane services,
        customer-side execution boundaries, and telemetry pipelines are staged for upcoming
        milestones.
      </p>

      <dl className="status-grid">
        <div className="status-item">
          <dt>Control Plane API</dt>
          <dd>
            {state.kind === 'checking' && (
              <span className="telemetry-muted">Checking /api/v1/health…</span>
            )}
            {state.kind === 'connected' && (
              <span className="telemetry-ok">
                <span className="dot dot--ok" aria-hidden="true" />
                {state.data.application} · {state.data.status}
              </span>
            )}
            {state.kind === 'unreachable' && (
              <span className="telemetry-muted">
                <span className="dot dot--muted" aria-hidden="true" />
                Standby ({state.reason})
              </span>
            )}
          </dd>
        </div>

        <div className="status-item">
          <dt>Last Health Check</dt>
          <dd className="mono-value">
            {state.kind === 'connected' ? state.data.timestamp : 'Awaiting API response'}
          </dd>
        </div>

        <div className="status-item">
          <dt>Execution Environment</dt>
          <dd className="telemetry-muted">Not yet provisioned (planned milestone)</dd>
        </div>

        <div className="status-item">
          <dt>Source Code Isolation</dt>
          <dd className="telemetry-ok">Enforced by architecture · Hybrid boundary</dd>
        </div>
      </dl>
    </section>
  );
}
