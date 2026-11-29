import { useEffect, useState } from 'react';
import { phantomApi } from '../api/phantomApi';
import type {
  BlastRadiusResponse,
  ComponentExposureResponse,
  SinglePointOfFailureResponse,
} from '../api/types';
import {
  EmptyState,
  LoadingSkeleton,
  Panel,
  StatusBadge,
  toneForCriticality,
} from '../components/ui/Primitives';
import { useCommandCenter } from '../context/CommandCenterContext';
import { buildDemoBlastRadius, buildDemoExposure, demoSpofResponse } from '../data/demoFixtures';

export function DependenciesView() {
  const { mode, selectedTenantId, selectedTopology, nodes } = useCommandCenter();

  const [targetNodeId, setTargetNodeId] = useState<string>('');
  const [depsResult, setDepsResult] = useState<BlastRadiusResponse | null>(null);
  const [exposure, setExposure] = useState<ComponentExposureResponse | null>(null);
  const [spof, setSpof] = useState<SinglePointOfFailureResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!targetNodeId && nodes.length > 0) {
      setTargetNodeId(nodes[0].id);
    }
  }, [nodes, targetNodeId]);

  useEffect(() => {
    if (mode === 'demo' && targetNodeId) {
      setDepsResult(buildDemoBlastRadius(targetNodeId));
      setExposure(buildDemoExposure(targetNodeId));
      setSpof(demoSpofResponse);
      setError(null);
    }
  }, [mode, targetNodeId]);

  async function runAnalysis() {
    if (mode === 'demo') {
      setDepsResult(buildDemoBlastRadius(targetNodeId));
      setExposure(buildDemoExposure(targetNodeId));
      setSpof(demoSpofResponse);
      return;
    }
    if (!selectedTenantId || !selectedTopology || !targetNodeId) return;
    setLoading(true);
    setError(null);
    try {
      const [depRes, expRes, spofRes] = await Promise.all([
        phantomApi.analyzeDependencies(selectedTenantId, selectedTopology.id, targetNodeId, 'BOTH'),
        phantomApi.evaluateComponentExposure(selectedTenantId, selectedTopology.id, targetNodeId),
        phantomApi.detectSinglePointsOfFailure(selectedTenantId, selectedTopology.id),
      ]);
      setDepsResult(depRes);
      setExposure(expRes);
      setSpof(spofRes);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Dependency analysis failed.');
    } finally {
      setLoading(false);
    }
  }

  return (
    <>
      <Panel
        title="Dependency Intelligence"
        subtitle="Upstream dependencies, downstream dependants, structural exposure heuristics, and SPOF candidates."
      >
        <div className="alert-box info">
          <span>
            Exposure scores are <strong>structural graph heuristics</strong> based on fan-in,
            criticality, and redundancy indicators — they are <strong>not</strong> outage
            probabilities.
          </span>
        </div>

        {nodes.length === 0 ? (
          <EmptyState
            title="No topology components available"
            description="Load a topology first to run dependency intelligence and SPOF analysis."
          />
        ) : (
          <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', alignItems: 'center' }}>
            <select
              aria-label="Select component for dependency analysis"
              className="select"
              value={targetNodeId}
              onChange={(e) => setTargetNodeId(e.target.value)}
            >
              {nodes.map((n) => (
                <option key={n.id} value={n.id}>
                  {n.displayName} ({n.componentType})
                </option>
              ))}
            </select>
            <button
              type="button"
              className="btn btn-primary"
              disabled={!targetNodeId || loading}
              onClick={() => void runAnalysis()}
            >
              {loading ? 'Analyzing...' : 'Analyze Dependencies & SPOF'}
            </button>
          </div>
        )}

        {error && (
          <div className="alert-box error" role="alert">
            <span>{error}</span>
          </div>
        )}
      </Panel>

      {loading && (
        <Panel title="Running Graph Analysis">
          <LoadingSkeleton rows={4} />
        </Panel>
      )}

      {exposure && (
        <div className="grid-2">
          <Panel
            title={`Exposure Score: ${exposure.component.displayName}`}
            subtitle="Structural exposure breakdown"
            actions={
              <StatusBadge tone={toneForCriticality(exposure.severityLabel)}>
                {exposure.severityLabel} · {exposure.rawExposureScore}
              </StatusBadge>
            }
          >
            {exposure.uncertainDueToStaleTopology && (
              <div className="alert-box warn">
                <span>
                  Uncertainty warning: stale or missing topology nodes encountered (
                  {exposure.topologyQuality.staleNodesEncountered} stale,{' '}
                  {exposure.topologyQuality.missingNodesEncountered} missing).
                </span>
              </div>
            )}
            <div style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
              Direct dependants: {exposure.directDependantsCount} · Indirect:{' '}
              {exposure.indirectDependantsCount} · Critical apps reachable:{' '}
              {exposure.criticalApplicationsReachable} · Upstream deps:{' '}
              {exposure.upstreamDependenciesCount}
            </div>
            <div className="table-wrap">
              <table className="cc-table">
                <thead>
                  <tr>
                    <th>Factor</th>
                    <th>Points</th>
                    <th>Explanation</th>
                  </tr>
                </thead>
                <tbody>
                  {exposure.scoreFactors.map((f) => (
                    <tr key={f.factor}>
                      <td className="mono">{f.factor}</td>
                      <td className="mono">{f.points}</td>
                      <td>{f.explanation}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Panel>

          {spof && (
            <Panel
              title="Structural Single Points of Failure"
              subtitle={`Evaluated ${spof.componentsEvaluated} components`}
            >
              {spof.candidates.length === 0 ? (
                <EmptyState
                  title="No SPOF candidates flagged"
                  description="No components exceeded the structural SPOF threshold."
                />
              ) : (
                <div className="table-wrap">
                  <table className="cc-table">
                    <thead>
                      <tr>
                        <th>Component</th>
                        <th>Classification</th>
                        <th>Exposure</th>
                        <th>Dependants</th>
                      </tr>
                    </thead>
                    <tbody>
                      {spof.candidates.map((c) => (
                        <tr key={c.component.id}>
                          <td style={{ color: 'var(--text-primary)', fontWeight: 500 }}>
                            {c.component.displayName}
                          </td>
                          <td className="mono">{c.candidateClassification}</td>
                          <td>
                            <StatusBadge tone={toneForCriticality(c.severityLabel)}>
                              {c.rawExposureScore}
                            </StatusBadge>
                          </td>
                          <td>{c.totalDownstreamDependants}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </Panel>
          )}
        </div>
      )}

      {depsResult && (
        <div className="grid-2">
          <Panel title={`Upstream Dependencies (${depsResult.upstreamDependencies.length})`}>
            {depsResult.upstreamDependencies.length === 0 ? (
              <EmptyState title="No upstream dependencies" description="No outbound dependencies found." />
            ) : (
              <ul style={{ margin: 0, paddingLeft: '1.1rem', fontSize: '0.82rem' }}>
                {depsResult.upstreamDependencies.map((item) => (
                  <li key={item.component.id}>
                    <strong>{item.component.displayName}</strong> ({item.component.componentType}) ·
                    depth {item.depth} · {item.shortestPath.map((h) => h.relationshipType).join(' → ')}
                  </li>
                ))}
              </ul>
            )}
          </Panel>

          <Panel
            title={`Downstream Dependants (${
              depsResult.directlyAffected.length + depsResult.indirectlyAffected.length
            })`}
          >
            {depsResult.directlyAffected.length + depsResult.indirectlyAffected.length === 0 ? (
              <EmptyState
                title="No downstream dependants"
                description="No components depend on this resource."
              />
            ) : (
              <ul style={{ margin: 0, paddingLeft: '1.1rem', fontSize: '0.82rem' }}>
                {[...depsResult.directlyAffected, ...depsResult.indirectlyAffected].map((item) => (
                  <li key={item.component.id}>
                    <strong>{item.component.displayName}</strong> ({item.impactClassification}) ·
                    depth {item.depth} · {item.shortestPath.map((h) => h.relationshipType).join(' → ')}
                  </li>
                ))}
              </ul>
            )}
          </Panel>
        </div>
      )}
    </>
  );
}
