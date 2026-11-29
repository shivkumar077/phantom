import { useEffect, useState } from 'react';
import { phantomApi } from '../api/phantomApi';
import type { ScenarioFailureType } from '../api/types';
import {
  EmptyState,
  Panel,
  StatusBadge,
  toneForCriticality,
  toneForLifecycle,
} from '../components/ui/Primitives';
import { useCommandCenter } from '../context/CommandCenterContext';
import { buildDemoBlastRadius, demoSimulationRun } from '../data/demoFixtures';

const FAILURE_TYPES: ScenarioFailureType[] = [
  'POD_FAILURE',
  'NODE_FAILURE',
  'DATABASE_UNAVAILABLE',
  'SERVICE_UNAVAILABLE',
  'NETWORK_PARTITION',
  'INCREASED_LATENCY',
  'STORAGE_UNAVAILABLE',
];

export function SimulationsView() {
  const {
    mode,
    selectedTenantId,
    selectedTopology,
    nodes,
    snapshots,
    scenarios,
    simulationRuns,
    latestSimulationResult,
    hasPermission,
    setScenariosState,
    setSimulationRunsState,
    setLatestSimulationResultState,
  } = useCommandCenter();

  const [name, setName] = useState('');
  const [failureType, setFailureType] = useState<ScenarioFailureType>('POD_FAILURE');
  const [targetNodeId, setTargetNodeId] = useState('');
  const [durationSec, setDurationSec] = useState('60');
  const [selectedScenarioId, setSelectedScenarioId] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!targetNodeId && nodes[0]) setTargetNodeId(nodes[0].id);
  }, [nodes, targetNodeId]);

  useEffect(() => {
    if (!selectedScenarioId && scenarios[0]) setSelectedScenarioId(scenarios[0].id);
  }, [scenarios, selectedScenarioId]);

  async function handleCreateScenario(e: React.FormEvent) {
    e.preventDefault();
    if (!name.trim() || !targetNodeId) return;
    setError(null);

    if (mode === 'demo') {
      const target = nodes.find((n) => n.id === targetNodeId);
      const created = {
        id: `demo-scen-${Date.now()}`,
        tenantId: selectedTenantId,
        environmentId: selectedTopology?.environmentId ?? '',
        topologyId: selectedTopology?.id ?? '',
        name: name.trim(),
        description: 'Non-destructive demo scenario',
        failureType,
        targetNodeId,
        parameters: { durationSeconds: durationSec },
        severity: target?.criticality ?? 'MEDIUM',
        scenarioVersion: 1,
        enabled: true,
        createdBy: 'user:demo-user-0001',
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      setScenariosState((prev) => [created, ...prev]);
      setSelectedScenarioId(created.id);
      setName('');
      return;
    }

    if (!selectedTenantId || !selectedTopology) return;
    setSubmitting(true);
    try {
      const created = await phantomApi.createScenario(selectedTenantId, selectedTopology.id, {
        name: name.trim(),
        failureType,
        targetNodeId,
        parameters: { durationSeconds: durationSec },
        enabled: true,
      });
      setScenariosState((prev) => [created, ...prev]);
      setSelectedScenarioId(created.id);
      setName('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create scenario.');
    } finally {
      setSubmitting(false);
    }
  }

  async function handleRunSimulation(scenarioId: string) {
    const snap = snapshots[0];
    if (!snap) {
      setError('A topology snapshot is required before running a simulation.');
      return;
    }
    setError(null);

    if (mode === 'demo') {
      const scen = scenarios.find((s) => s.id === scenarioId) ?? scenarios[0];
      const blast = buildDemoBlastRadius(scen.targetNodeId);
      const run = {
        ...demoSimulationRun,
        runId: `demo-sim-${Date.now()}`,
        scenarioId: scen.id,
        startedAt: new Date().toISOString(),
        completedAt: new Date().toISOString(),
      };
      setSimulationRunsState((prev) => [run, ...prev]);
      setLatestSimulationResultState({
        runId: run.runId,
        topologyId: scen.topologyId,
        scenario: scen,
        snapshotId: snap.id,
        snapshotVersion: snap.versionNumber,
        status: 'COMPLETED',
        engineVersion: 'm9.1-deterministic',
        simulationMode: 'SIMULATION_ONLY',
        targetResource: blast.target,
        exposureScore: 68.0,
        severityLabel: 'HIGH',
        truncated: blast.truncated,
        directlyAffected: blast.directlyAffected.map((d) => ({
          nodeId: d.component.id,
          externalResourceId: d.component.externalResourceId,
          displayName: d.component.displayName,
          componentType: d.component.componentType,
          criticality: d.component.criticality,
          impactTier: 'TIER_1_DIRECT',
          impactClassification: d.impactClassification,
          depth: d.depth,
          uncertain: d.containsStaleOrMissing,
          dependencyPath: d.shortestPath.map((h) => h.relationshipType),
        })),
        indirectlyAffected: blast.indirectlyAffected.map((d) => ({
          nodeId: d.component.id,
          externalResourceId: d.component.externalResourceId,
          displayName: d.component.displayName,
          componentType: d.component.componentType,
          criticality: d.component.criticality,
          impactTier: 'TIER_2_TRANSITIVE',
          impactClassification: d.impactClassification,
          depth: d.depth,
          uncertain: d.containsStaleOrMissing,
          dependencyPath: d.shortestPath.map((h) => h.relationshipType),
        })),
        potentiallyAffectedApplications: [],
        topologyQualityWarnings: [],
        assumptions: [
          'Deterministic SIMULATION_ONLY propagation; zero live infrastructure changes.',
        ],
        uncertaintyIndicators: [],
        recommendedInvestigationAreas: [],
        startedAt: run.startedAt,
        completedAt: run.completedAt,
      });
      return;
    }

    if (!selectedTenantId || !selectedTopology) return;
    setSubmitting(true);
    try {
      const run = await phantomApi.simulateScenario(
        selectedTenantId,
        selectedTopology.id,
        scenarioId,
        {
          snapshotId: snap.id,
          idempotencyKey: `ui-sim-${Date.now()}`,
        },
      );
      setSimulationRunsState((prev) => [run, ...prev]);
      const result = await phantomApi.getSimulationResults(
        selectedTenantId,
        selectedTopology.id,
        run.runId,
      );
      setLatestSimulationResultState(result);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Simulation failed.');
    } finally {
      setSubmitting(false);
    }
  }

  const canCreate = mode === 'demo' || hasPermission('simulation.create');

  return (
    <>
      <Panel
        title="Reliability Scenario Simulation"
        subtitle="Non-destructive deterministic failure modeling against Digital Twin snapshots."
      >
        <div className="alert-box info">
          <span>
            <strong>SIMULATION_ONLY</strong> — Simulations model hypothetical failure propagation
            and never mutate live customer infrastructure.
          </span>
        </div>

        {nodes.length === 0 ? (
          <EmptyState
            title="No topology loaded"
            description="Load a topology and snapshot before creating reliability scenarios."
          />
        ) : (
          <form
            onSubmit={(e) => void handleCreateScenario(e)}
            style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', alignItems: 'center' }}
          >
            <input
              aria-label="Scenario name"
              className="input"
              placeholder="Scenario name (e.g. redis-failover)"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
            <select
              aria-label="Failure type"
              className="select"
              value={failureType}
              onChange={(e) => setFailureType(e.target.value as ScenarioFailureType)}
            >
              {FAILURE_TYPES.map((ft) => (
                <option key={ft} value={ft}>
                  {ft}
                </option>
              ))}
            </select>
            <select
              aria-label="Target resource"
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
            <input
              aria-label="Duration seconds"
              className="input"
              style={{ width: 90 }}
              type="number"
              min={1}
              value={durationSec}
              onChange={(e) => setDurationSec(e.target.value)}
            />
            <button
              type="submit"
              className="btn btn-primary"
              disabled={!canCreate || !name.trim() || submitting}
              title={canCreate ? 'Create scenario' : 'Requires simulation.create permission'}
            >
              Create Scenario
            </button>
          </form>
        )}

        {error && (
          <div className="alert-box error" role="alert">
            <span>{error}</span>
          </div>
        )}
      </Panel>

      <div className="grid-2">
        <Panel title={`Scenarios (${scenarios.length})`}>
          {scenarios.length === 0 ? (
            <EmptyState
              title="No scenarios defined"
              description="Create a scenario above using any of the 7 supported failure types."
            />
          ) : (
            <div className="table-wrap">
              <table className="cc-table">
                <thead>
                  <tr>
                    <th>Name</th>
                    <th>Failure Type</th>
                    <th>Severity</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {scenarios.map((s) => (
                    <tr key={s.id}>
                      <td style={{ color: 'var(--text-primary)', fontWeight: 500 }}>{s.name}</td>
                      <td className="mono">{s.failureType}</td>
                      <td>
                        <StatusBadge tone={toneForCriticality(s.severity)}>
                          {s.severity}
                        </StatusBadge>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="btn btn-sm"
                          disabled={!canCreate || submitting}
                          onClick={() => void handleRunSimulation(s.id)}
                        >
                          Simulate
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Panel>

        <Panel title={`Simulation Runs (${simulationRuns.length})`}>
          {simulationRuns.length === 0 ? (
            <EmptyState
              title="No simulation runs yet"
              description="Run a scenario against the latest snapshot to inspect results."
            />
          ) : (
            <div className="table-wrap">
              <table className="cc-table">
                <thead>
                  <tr>
                    <th>Mode</th>
                    <th>Status</th>
                    <th>Snapshot</th>
                    <th>Engine</th>
                  </tr>
                </thead>
                <tbody>
                  {simulationRuns.map((run) => (
                    <tr key={run.runId}>
                      <td className="mono">{run.simulationMode}</td>
                      <td>
                        <StatusBadge tone={toneForLifecycle(run.status)}>{run.status}</StatusBadge>
                      </td>
                      <td>v{run.snapshotVersion}</td>
                      <td className="mono">{run.engineVersion}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Panel>
      </div>

      {latestSimulationResult && (
        <Panel
          title={`Simulation Result: ${latestSimulationResult.scenario.name}`}
          subtitle={`Target: ${latestSimulationResult.targetResource.displayName} · Mode: ${latestSimulationResult.simulationMode}`}
          actions={
            <StatusBadge tone={toneForCriticality(latestSimulationResult.severityLabel)}>
              Exposure {latestSimulationResult.exposureScore} ({latestSimulationResult.severityLabel})
            </StatusBadge>
          }
        >
          {latestSimulationResult.topologyQualityWarnings.map((w, i) => (
            <div key={i} className="alert-box warn">
              <span>{w}</span>
            </div>
          ))}
          <div className="grid-2">
            <div>
              <div className="metric-label">
                Directly Affected ({latestSimulationResult.directlyAffected.length})
              </div>
              <ul style={{ margin: '0.4rem 0 0', paddingLeft: '1.1rem', fontSize: '0.82rem' }}>
                {latestSimulationResult.directlyAffected.map((item) => (
                  <li key={item.nodeId}>
                    <strong>{item.displayName}</strong> ({item.componentType}) —{' '}
                    <span className="mono">{item.dependencyPath.join(' → ')}</span>
                  </li>
                ))}
              </ul>
            </div>
            <div>
              <div className="metric-label">Assumptions & Uncertainty</div>
              <ul style={{ margin: '0.4rem 0 0', paddingLeft: '1.1rem', fontSize: '0.82rem' }}>
                {latestSimulationResult.assumptions.map((a, idx) => (
                  <li key={idx}>{a}</li>
                ))}
                {latestSimulationResult.uncertaintyIndicators.map((u, idx) => (
                  <li key={`u-${idx}`} style={{ color: '#fbbf24' }}>
                    {u}
                  </li>
                ))}
              </ul>
            </div>
          </div>
        </Panel>
      )}
    </>
  );
}
