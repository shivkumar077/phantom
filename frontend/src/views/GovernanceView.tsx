import { useState } from 'react';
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

export function GovernanceView({ section }: { section: 'experiments' | 'approvals' | 'policies' }) {
  const {
    mode,
    selectedTenantId,
    selectedTopology,
    nodes,
    snapshots,
    experiments,
    selectedExperimentId,
    setSelectedExperimentId,
    latestEvaluation,
    approvals,
    executionContract,
    safetyPolicy,
    hasPermission,
    setExperimentsState,
    setLatestEvaluationState,
    setApprovalsState,
    setExecutionContractState,
    setAuditEventsState,
  } = useCommandCenter();

  const [expName, setExpName] = useState('');
  const [targetNodeId, setTargetNodeId] = useState(nodes[0]?.id ?? '');
  const [failureType, setFailureType] = useState<ScenarioFailureType>('POD_FAILURE');
  const [durationSec, setDurationSec] = useState(60);
  const [blastLimit, setBlastLimit] = useState(5);
  const [approvalComment, setApprovalComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const selectedExp =
    experiments.find((e) => e.id === selectedExperimentId) ?? experiments[0] ?? null;

  const canCreateExp = mode === 'demo' || hasPermission('experiment.create');
  const canApprove = mode === 'demo' || hasPermission('experiment.approve');
  const canRevoke = mode === 'demo' || hasPermission('experiment.revoke_approval');
  const canAuthorize = mode === 'demo' || hasPermission('experiment.authorize_execution');

  async function handleCreateExperiment(e: React.FormEvent) {
    e.preventDefault();
    const snap = snapshots[0];
    const effectiveTarget = targetNodeId || nodes[0]?.id;
    if (!expName.trim() || !snap || !effectiveTarget) {
      setError('Experiment name, snapshot, and target node are required.');
      return;
    }
    setError(null);

    if (mode === 'demo') {
      const created = {
        id: `demo-exp-${Date.now()}`,
        tenantId: selectedTenantId,
        environmentId: selectedTopology?.environmentId ?? '',
        topologyId: selectedTopology?.id ?? '',
        snapshotId: snap.id,
        targetNodeId: effectiveTarget,
        simulationRunId: null,
        name: expName.trim(),
        failureType,
        requestedDurationSeconds: durationSec,
        requestedBlastRadiusLimit: blastLimit,
        riskClassification: 'MEDIUM' as const,
        riskScore: 30,
        creatorIdentity: 'user:demo-user-0001',
        experimentVersion: 1,
        lifecycleState: 'PROPOSED' as const,
        abortConditions: ['MAX_DURATION_EXCEEDED', 'MANUAL_OPERATOR_ABORT'],
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      setExperimentsState((prev) => [created, ...prev]);
      setSelectedExperimentId(created.id);
      setExpName('');
      return;
    }

    if (!selectedTenantId || !selectedTopology) return;
    setBusy(true);
    try {
      const created = await phantomApi.createExperiment(selectedTenantId, selectedTopology.id, {
        name: expName.trim(),
        snapshotId: snap.id,
        targetNodeId: effectiveTarget,
        failureType,
        parameters: {},
        requestedDurationSeconds: durationSec,
        requestedBlastRadiusLimit: blastLimit,
        recoveryPlan: { strategy: 'rollback-and-restart' },
        abortConditions: ['MAX_DURATION_EXCEEDED', 'MANUAL_OPERATOR_ABORT'],
      });
      setExperimentsState((prev) => [created, ...prev]);
      setSelectedExperimentId(created.id);
      setExpName('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create experiment.');
    } finally {
      setBusy(false);
    }
  }

  async function handleEvaluate() {
    if (!selectedExp) return;
    setError(null);
    if (mode === 'demo') {
      setLatestEvaluationState({
        id: `demo-eval-${Date.now()}`,
        experimentId: selectedExp.id,
        experimentVersion: selectedExp.experimentVersion,
        policyId: safetyPolicy?.id ?? 'demo-policy',
        policyVersion: safetyPolicy?.policyVersion ?? 1,
        decision: 'ALLOW',
        riskScore: 32,
        riskClassification: 'MEDIUM',
        blockingReasons: [],
        warnings: [],
        riskFactors: ['Duration within safety policy cap'],
        evaluatedAt: new Date().toISOString(),
      });
      return;
    }
    if (!selectedTenantId || !selectedTopology) return;
    setBusy(true);
    try {
      const evalRes = await phantomApi.evaluateExperiment(
        selectedTenantId,
        selectedTopology.id,
        selectedExp.id,
      );
      setLatestEvaluationState(evalRes);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Policy evaluation failed.');
    } finally {
      setBusy(false);
    }
  }

  async function handleDecide(decision: 'APPROVED' | 'REJECTED') {
    if (!selectedExp) return;
    setError(null);
    if (mode === 'demo') {
      const approval = {
        id: `demo-app-${Date.now()}`,
        experimentId: selectedExp.id,
        experimentVersion: selectedExp.experimentVersion,
        approverIdentity: 'user:demo-reviewer',
        decision,
        comments: approvalComment || `${decision} in Demo Mode`,
        approvalScope: 'SINGLE',
        expiresAt: new Date(Date.now() + 3600_000).toISOString(),
        revoked: false,
        decidedAt: new Date().toISOString(),
      };
      setApprovalsState((prev) => [approval, ...prev]);
      setExperimentsState((prev) =>
        prev.map((e) =>
          e.id === selectedExp.id ? { ...e, lifecycleState: decision } : e,
        ),
      );
      setAuditEventsState((prev) => [
        {
          id: `demo-aud-${Date.now()}`,
          experimentVersion: selectedExp.experimentVersion,
          eventType: decision,
          actorIdentity: 'user:demo-reviewer',
          fromState: selectedExp.lifecycleState,
          toState: decision,
          summary: `Reviewer ${decision} proposal.`,
          createdAt: new Date().toISOString(),
        },
        ...prev,
      ]);
      setApprovalComment('');
      return;
    }
    if (!selectedTenantId || !selectedTopology) return;
    setBusy(true);
    try {
      const res = await phantomApi.decideExperimentApproval(
        selectedTenantId,
        selectedTopology.id,
        selectedExp.id,
        decision,
        approvalComment,
      );
      setApprovalsState((prev) => [res, ...prev]);
      const refreshed = await phantomApi.getExperiment(
        selectedTenantId,
        selectedTopology.id,
        selectedExp.id,
      );
      setExperimentsState((prev) => prev.map((e) => (e.id === refreshed.id ? refreshed : e)));
      setApprovalComment('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Approval decision failed.');
    } finally {
      setBusy(false);
    }
  }

  async function handleAuthorizeContract() {
    if (!selectedExp) return;
    setError(null);
    if (mode === 'demo') {
      setExecutionContractState({
        id: `demo-contract-${Date.now()}`,
        tenantId: selectedExp.tenantId,
        environmentId: selectedExp.environmentId,
        experimentId: selectedExp.id,
        experimentVersion: selectedExp.experimentVersion,
        targetNodeId: selectedExp.targetNodeId,
        failureType: selectedExp.failureType,
        maxDurationSeconds: selectedExp.requestedDurationSeconds,
        maxBlastRadius: selectedExp.requestedBlastRadiusLimit,
        approvalIds: approvals.map((a) => a.id),
        policyId: safetyPolicy?.id ?? 'demo-policy',
        policyVersion: safetyPolicy?.policyVersion ?? 1,
        snapshotId: selectedExp.snapshotId,
        snapshotVersion: 14,
        issuedAt: new Date().toISOString(),
        expiresAt: new Date(Date.now() + 3600_000).toISOString(),
        nonce: 'demo-nonce',
        contractDigest: 'sha256:governance-only-demo',
        governanceMode: 'GOVERNANCE_ONLY',
      });
      return;
    }
    if (!selectedTenantId || !selectedTopology) return;
    setBusy(true);
    try {
      const contract = await phantomApi.authorizeExecutionContract(
        selectedTenantId,
        selectedTopology.id,
        selectedExp.id,
      );
      setExecutionContractState(contract);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Contract authorization failed.');
    } finally {
      setBusy(false);
    }
  }

  if (section === 'policies') {
    return (
      <Panel
        title="Experiment Safety Policies"
        subtitle="Default-deny guardrails enforced before any experiment approval or execution contract."
      >
        {!safetyPolicy ? (
          <EmptyState
            title="No safety policy loaded"
            description="No active policy found for the selected tenant/environment. Experiments default to DENY until a policy is configured."
          />
        ) : (
          <div className="table-wrap">
            <table className="cc-table">
              <thead>
                <tr>
                  <th>Guardrail</th>
                  <th>Configured Value</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td>Policy Version / Enabled</td>
                  <td className="mono">
                    v{safetyPolicy.policyVersion} · {String(safetyPolicy.enabled)}
                  </td>
                </tr>
                <tr>
                  <td>Prohibit Production</td>
                  <td>
                    <StatusBadge tone={safetyPolicy.prohibitProduction ? 'ok' : 'warn'}>
                      {String(safetyPolicy.prohibitProduction)}
                    </StatusBadge>
                  </td>
                </tr>
                <tr>
                  <td>Max Duration / Max Affected</td>
                  <td className="mono">
                    {safetyPolicy.maxDurationSeconds}s / {safetyPolicy.maxAffectedResources} resources
                  </td>
                </tr>
                <tr>
                  <td>Max Blast Radius Score</td>
                  <td className="mono">{safetyPolicy.maxBlastRadiusScore}</td>
                </tr>
                <tr>
                  <td>Min Approvers / Allow Self-Approval</td>
                  <td className="mono">
                    {safetyPolicy.minApprovers} / {String(safetyPolicy.allowSelfApproval)}
                  </td>
                </tr>
                <tr>
                  <td>Require Recovery Plan / Block Stale Topology</td>
                  <td className="mono">
                    {String(safetyPolicy.requireRecoveryPlan)} /{' '}
                    {String(safetyPolicy.blockStaleTopology)}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        )}
      </Panel>
    );
  }

  return (
    <>
      <Panel
        title={section === 'approvals' ? 'Experiment Approval Queue' : 'Chaos Experiment Governance'}
        subtitle="Proposals, policy evaluations, independent approvals, and GOVERNANCE_ONLY execution contracts."
      >
        <div className="alert-box warn">
          <span>
            <strong>GOVERNANCE_ONLY</strong> — Real infrastructure chaos execution is intentionally
            disabled in this milestone. Approved experiments produce signed governance contracts only.
          </span>
        </div>

        {section === 'experiments' && nodes.length > 0 && (
          <form
            onSubmit={(e) => void handleCreateExperiment(e)}
            style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', alignItems: 'center' }}
          >
            <input
              aria-label="Experiment name"
              className="input"
              placeholder="Experiment proposal name"
              value={expName}
              onChange={(e) => setExpName(e.target.value)}
            />
            <select
              aria-label="Experiment target node"
              className="select"
              value={targetNodeId || nodes[0]?.id}
              onChange={(e) => setTargetNodeId(e.target.value)}
            >
              {nodes.map((n) => (
                <option key={n.id} value={n.id}>
                  {n.displayName}
                </option>
              ))}
            </select>
            <select
              aria-label="Experiment failure type"
              className="select"
              value={failureType}
              onChange={(e) => setFailureType(e.target.value as ScenarioFailureType)}
            >
              <option value="POD_FAILURE">POD_FAILURE</option>
              <option value="SERVICE_UNAVAILABLE">SERVICE_UNAVAILABLE</option>
              <option value="INCREASED_LATENCY">INCREASED_LATENCY</option>
            </select>
            <input
              aria-label="Duration seconds"
              type="number"
              className="input"
              style={{ width: 80 }}
              value={durationSec}
              onChange={(e) => setDurationSec(Number(e.target.value) || 30)}
            />
            <input
              aria-label="Blast radius limit"
              type="number"
              className="input"
              style={{ width: 70 }}
              value={blastLimit}
              onChange={(e) => setBlastLimit(Number(e.target.value) || 1)}
            />
            <button
              type="submit"
              className="btn btn-primary"
              disabled={!canCreateExp || !expName.trim() || busy}
            >
              Propose Experiment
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
        <Panel title={`Experiments (${experiments.length})`}>
          {experiments.length === 0 ? (
            <EmptyState
              title="No experiment proposals"
              description="Propose an experiment above or switch to Demo Mode to inspect the governance workflow."
            />
          ) : (
            <div className="table-wrap">
              <table className="cc-table">
                <thead>
                  <tr>
                    <th>Name</th>
                    <th>Version</th>
                    <th>Risk</th>
                    <th>State</th>
                  </tr>
                </thead>
                <tbody>
                  {experiments.map((exp) => (
                    <tr
                      key={exp.id}
                      onClick={() => setSelectedExperimentId(exp.id)}
                      style={{ cursor: 'pointer' }}
                    >
                      <td style={{ color: 'var(--text-primary)', fontWeight: 500 }}>{exp.name}</td>
                      <td className="mono">v{exp.experimentVersion}</td>
                      <td>
                        <StatusBadge tone={toneForCriticality(exp.riskClassification)}>
                          {exp.riskClassification}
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
          title={selectedExp ? `Governance Controls: ${selectedExp.name}` : 'Select an Experiment'}
        >
          {!selectedExp ? (
            <EmptyState
              title="No experiment selected"
              description="Click an experiment row to evaluate policy, approve/reject, or inspect its contract."
            />
          ) : (
            <>
              <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                Creator: <span className="mono">{selectedExp.creatorIdentity}</span> · Abort
                conditions: <span className="mono">{selectedExp.abortConditions.join(', ')}</span>
              </div>

              <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
                <button
                  type="button"
                  className="btn btn-sm"
                  disabled={busy}
                  onClick={() => void handleEvaluate()}
                >
                  Evaluate Policy
                </button>
                <button
                  type="button"
                  className="btn btn-sm"
                  disabled={!canAuthorize || busy}
                  onClick={() => void handleAuthorizeContract()}
                >
                  Authorize Contract (GOVERNANCE_ONLY)
                </button>
              </div>

              {latestEvaluation && (
                <div className="alert-box info">
                  <span>
                    Evaluation: <strong>{latestEvaluation.decision}</strong> (risk{' '}
                    {latestEvaluation.riskScore})
                    {latestEvaluation.blockingReasons.length > 0 &&
                      ` · Blocked: ${latestEvaluation.blockingReasons.join('; ')}`}
                  </span>
                </div>
              )}

              <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', alignItems: 'center' }}>
                <input
                  aria-label="Approval comment"
                  className="input"
                  placeholder="Approval / rejection comment"
                  value={approvalComment}
                  onChange={(e) => setApprovalComment(e.target.value)}
                />
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  disabled={!canApprove || busy}
                  onClick={() => void handleDecide('APPROVED')}
                >
                  Approve
                </button>
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  disabled={!canApprove || busy}
                  onClick={() => void handleDecide('REJECTED')}
                >
                  Reject
                </button>
              </div>

              {approvals.length > 0 && (
                <div style={{ fontSize: '0.78rem' }}>
                  <div className="metric-label">Approvals ({approvals.length})</div>
                  {approvals.map((a) => (
                    <div key={a.id} style={{ display: 'flex', gap: '0.5rem', marginTop: '0.3rem' }}>
                      <span className="mono">{a.approverIdentity}</span>
                      <StatusBadge tone={toneForLifecycle(a.decision)}>{a.decision}</StatusBadge>
                      {!a.revoked && canRevoke && mode === 'demo' && (
                        <button
                          type="button"
                          className="btn btn-sm"
                          onClick={() =>
                            setApprovalsState((prev) =>
                              prev.map((item) =>
                                item.id === a.id ? { ...item, revoked: true } : item,
                              ),
                            )
                          }
                        >
                          Revoke
                        </button>
                      )}
                    </div>
                  ))}
                </div>
              )}

              {executionContract && (
                <div className="alert-box info">
                  <span className="mono">
                    Contract {executionContract.id.slice(0, 12)} · Mode:{' '}
                    {executionContract.governanceMode} · Max {executionContract.maxDurationSeconds}s
                  </span>
                </div>
              )}
            </>
          )}
        </Panel>
      </div>
    </>
  );
}
