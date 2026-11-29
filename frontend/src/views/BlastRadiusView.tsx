import { useEffect, useState } from 'react';
import { phantomApi } from '../api/phantomApi';
import type { AnalysisDirection, BlastRadiusResponse } from '../api/types';
import {
  EmptyState,
  LoadingSkeleton,
  MetricCard,
  Panel,
  StatusBadge,
  toneForCriticality,
} from '../components/ui/Primitives';
import { useCommandCenter } from '../context/CommandCenterContext';
import { buildDemoBlastRadius } from '../data/demoFixtures';

export function BlastRadiusView() {
  const { mode, selectedTenantId, selectedTopology, nodes } = useCommandCenter();

  const [targetId, setTargetId] = useState('');
  const [direction, setDirection] = useState<AnalysisDirection>('DOWNSTREAM');
  const [maxDepth, setMaxDepth] = useState(4);
  const [result, setResult] = useState<BlastRadiusResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!targetId && nodes.length > 0) {
      setTargetId(nodes[0].id);
    }
  }, [nodes, targetId]);

  useEffect(() => {
    if (mode === 'demo' && targetId) {
      setResult(buildDemoBlastRadius(targetId));
    }
  }, [mode, targetId]);

  async function runBlastRadius() {
    if (mode === 'demo') {
      setResult(buildDemoBlastRadius(targetId));
      return;
    }
    if (!selectedTenantId || !selectedTopology || !targetId) return;
    setLoading(true);
    setError(null);
    try {
      const res = await phantomApi.analyzeBlastRadius(
        selectedTenantId,
        selectedTopology.id,
        targetId,
        direction,
        maxDepth,
      );
      setResult(res);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Blast-radius analysis failed.');
    } finally {
      setLoading(false);
    }
  }

  const criticalAffected = result
    ? [...result.directlyAffected, ...result.indirectlyAffected].filter(
        (c) => c.component.criticality === 'CRITICAL',
      )
    : [];

  return (
    <>
      <Panel
        title="Blast Radius Explorer"
        subtitle="Analytical impact propagation across Digital Twin dependency paths."
      >
        <div className="alert-box info">
          <span>
            Blast-radius results model <strong>hypothetical</strong> structural impact paths. They
            do <strong>not</strong> indicate that any listed resource has actually failed.
          </span>
        </div>

        {nodes.length === 0 ? (
          <EmptyState
            title="No topology loaded"
            description="Load a Digital Twin topology to calculate blast radius."
          />
        ) : (
          <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', alignItems: 'center' }}>
            <select
              aria-label="Target resource"
              className="select"
              value={targetId}
              onChange={(e) => setTargetId(e.target.value)}
            >
              {nodes.map((n) => (
                <option key={n.id} value={n.id}>
                  {n.displayName} ({n.componentType})
                </option>
              ))}
            </select>
            <select
              aria-label="Traversal direction"
              className="select"
              value={direction}
              onChange={(e) => setDirection(e.target.value as AnalysisDirection)}
            >
              <option value="DOWNSTREAM">DOWNSTREAM</option>
              <option value="UPSTREAM">UPSTREAM</option>
              <option value="BOTH">BOTH</option>
            </select>
            <label className="mono" style={{ fontSize: '0.75rem' }}>
              Depth{' '}
              <input
                aria-label="Max depth"
                type="number"
                min={1}
                max={10}
                className="input"
                style={{ width: 70 }}
                value={maxDepth}
                onChange={(e) => setMaxDepth(Number(e.target.value) || 1)}
              />
            </label>
            <button
              type="button"
              className="btn btn-primary"
              disabled={!targetId || loading}
              onClick={() => void runBlastRadius()}
            >
              {loading ? 'Calculating...' : 'Run Blast Radius'}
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
        <Panel title="Computing Impact Paths">
          <LoadingSkeleton rows={4} />
        </Panel>
      )}

      {result && (
        <>
          <div className="grid-metrics">
            <MetricCard label="Directly Affected" value={result.directlyAffected.length} />
            <MetricCard label="Indirectly Affected" value={result.indirectlyAffected.length} />
            <MetricCard label="Critical Applications" value={criticalAffected.length} />
            <MetricCard label="Traversal Depth" value={result.maxDepthApplied} />
          </div>

          {(result.truncated || result.topologyQuality.staleNodesEncountered > 0) && (
            <div className="alert-box warn">
              <span>
                {result.truncated
                  ? `Analysis truncated (${result.truncationReason}). `
                  : ''}
                Topology quality: {result.topologyQuality.staleNodesEncountered} stale nodes,{' '}
                {result.topologyQuality.missingNodesEncountered} missing nodes.
              </span>
            </div>
          )}

          <Panel title="Impacted Resources & Dependency Paths">
            <div className="table-wrap">
              <table className="cc-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Tier</th>
                    <th>Depth</th>
                    <th>Criticality</th>
                    <th>Path Hops</th>
                  </tr>
                </thead>
                <tbody>
                  {[...result.directlyAffected, ...result.indirectlyAffected].map((item) => (
                    <tr key={item.component.id}>
                      <td style={{ color: 'var(--text-primary)', fontWeight: 500 }}>
                        {item.component.displayName}
                      </td>
                      <td className="mono">{item.impactClassification}</td>
                      <td>{item.depth}</td>
                      <td>
                        <StatusBadge tone={toneForCriticality(item.component.criticality)}>
                          {item.component.criticality}
                        </StatusBadge>
                      </td>
                      <td className="mono" style={{ fontSize: '0.72rem' }}>
                        {item.shortestPath
                          .map((h) => `${h.relationshipType} (${h.confidenceScore})`)
                          .join(' → ')}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Panel>
        </>
      )}
    </>
  );
}
