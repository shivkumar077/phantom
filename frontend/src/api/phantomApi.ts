import { apiRequest } from '../auth/apiClient';
import { env } from '../config/env';
import type {
  AnalysisDirection,
  ApprovalResponse,
  AuditEventResponse,
  BlastRadiusResponse,
  ComponentExposureResponse,
  CreateExperimentRequest,
  CreateScenarioRequest,
  ExecutionContractResponse,
  ExperimentResponse,
  HealthResponse,
  LiveConnectorResponse,
  MembershipResponse,
  ObservationResponse,
  PolicyEvaluationResponse,
  ProjectSummaryResponse,
  RbacAuditEventResponse,
  ReconciliationRunResponse,
  RoleResponse,
  SafetyPolicyResponse,
  ScenarioResponse,
  SimulateScenarioRequest,
  SimulationResultResponse,
  SimulationRunResponse,
  SinglePointOfFailureResponse,
  SnapshotResponse,
  TopologyEdgeResponse,
  TopologyNodeResponse,
  TopologyResponse,
  UserProfileResponse,
  EnvironmentSummaryResponse,
} from './types';

export async function fetchHealth(signal?: AbortSignal): Promise<HealthResponse> {
  const response = await fetch(`${env.apiBaseUrl}/api/v1/health`, {
    headers: { Accept: 'application/json' },
    signal,
  });
  if (!response.ok) {
    throw new Error(`Health check failed (${response.status})`);
  }
  return (await response.json()) as HealthResponse;
}

export const phantomApi = {
  getMe: (signal?: AbortSignal) => apiRequest<UserProfileResponse>('/api/v1/me', { signal }),

  getMyMemberships: (signal?: AbortSignal) =>
    apiRequest<MembershipResponse[]>('/api/v1/me/memberships', { signal }),

  listRoles: (signal?: AbortSignal) => apiRequest<RoleResponse[]>('/api/v1/roles', { signal }),

  listProjects: (tenantId: string, signal?: AbortSignal) =>
    apiRequest<ProjectSummaryResponse[]>('/api/v1/projects', { tenantId, signal }),

  listEnvironments: (tenantId: string, projectId?: string, signal?: AbortSignal) =>
    apiRequest<EnvironmentSummaryResponse[]>(
      projectId ? `/api/v1/environments?projectId=${encodeURIComponent(projectId)}` : '/api/v1/environments',
      { tenantId, signal },
    ),

  listConnectors: (tenantId: string, signal?: AbortSignal) =>
    apiRequest<LiveConnectorResponse[]>('/api/v1/connectors', { tenantId, signal }),

  listRbacAuditEvents: (tenantId: string, signal?: AbortSignal) =>
    apiRequest<RbacAuditEventResponse[]>('/api/v1/rbac/audit-events', { tenantId, signal }),

  listExperiments: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<ExperimentResponse[]>(`/api/v1/topologies/${topologyId}/experiments`, {
      tenantId,
      signal,
    }),

  listProjectTopologies: (tenantId: string, projectId: string, signal?: AbortSignal) =>
    apiRequest<TopologyResponse[]>(`/api/v1/projects/${projectId}/topologies`, { tenantId, signal }),

  getTopology: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<TopologyResponse>(`/api/v1/topologies/${topologyId}`, { tenantId, signal }),

  listNodes: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<TopologyNodeResponse[]>(`/api/v1/topologies/${topologyId}/nodes`, {
      tenantId,
      signal,
    }),

  listEdges: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<TopologyEdgeResponse[]>(`/api/v1/topologies/${topologyId}/edges`, {
      tenantId,
      signal,
    }),

  listObservations: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<ObservationResponse[]>(`/api/v1/topologies/${topologyId}/observations`, {
      tenantId,
      signal,
    }),

  listSnapshots: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<SnapshotResponse[]>(`/api/v1/topologies/${topologyId}/snapshots`, {
      tenantId,
      signal,
    }),

  listReconciliations: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<ReconciliationRunResponse[]>(`/api/v1/topologies/${topologyId}/reconciliations`, {
      tenantId,
      signal,
    }),

  analyzeBlastRadius: (
    tenantId: string,
    topologyId: string,
    targetComponentId: string,
    direction: AnalysisDirection,
    maxDepth = 5,
    signal?: AbortSignal,
  ) =>
    apiRequest<BlastRadiusResponse>(`/api/v1/topologies/${topologyId}/analysis/blast-radius`, {
      method: 'POST',
      tenantId,
      body: { targetComponentId, direction, maxDepth, maxVisitedNodes: 200 },
      signal,
    }),

  analyzeDependencies: (
    tenantId: string,
    topologyId: string,
    targetComponentId: string,
    direction: AnalysisDirection,
    maxDepth = 4,
    signal?: AbortSignal,
  ) =>
    apiRequest<BlastRadiusResponse>(`/api/v1/topologies/${topologyId}/analysis/dependencies`, {
      method: 'POST',
      tenantId,
      body: { targetComponentId, direction, maxDepth, maxVisitedNodes: 200 },
      signal,
    }),

  evaluateComponentExposure: (
    tenantId: string,
    topologyId: string,
    componentId: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<ComponentExposureResponse>(
      `/api/v1/topologies/${topologyId}/analysis/components/${componentId}/exposure`,
      { tenantId, signal },
    ),

  detectSinglePointsOfFailure: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<SinglePointOfFailureResponse>(
      `/api/v1/topologies/${topologyId}/analysis/single-points-of-failure`,
      {
        method: 'POST',
        tenantId,
        body: { maxDepth: 5, maxVisitedNodes: 200, minDependantsThreshold: 2 },
        signal,
      },
    ),

  listScenarios: (tenantId: string, topologyId: string, signal?: AbortSignal) =>
    apiRequest<ScenarioResponse[]>(`/api/v1/topologies/${topologyId}/scenarios`, {
      tenantId,
      signal,
    }),

  createScenario: (
    tenantId: string,
    topologyId: string,
    body: CreateScenarioRequest,
    signal?: AbortSignal,
  ) =>
    apiRequest<ScenarioResponse>(`/api/v1/topologies/${topologyId}/scenarios`, {
      method: 'POST',
      tenantId,
      body,
      signal,
    }),

  simulateScenario: (
    tenantId: string,
    topologyId: string,
    scenarioId: string,
    body: SimulateScenarioRequest,
    signal?: AbortSignal,
  ) =>
    apiRequest<SimulationRunResponse>(
      `/api/v1/topologies/${topologyId}/scenarios/${scenarioId}/simulate`,
      {
        method: 'POST',
        tenantId,
        body,
        signal,
      },
    ),

  getSimulationResults: (
    tenantId: string,
    topologyId: string,
    runId: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<SimulationResultResponse>(
      `/api/v1/topologies/${topologyId}/simulations/${runId}/results`,
      { tenantId, signal },
    ),

  getTenantSafetyPolicy: (tenantId: string, signal?: AbortSignal) =>
    apiRequest<SafetyPolicyResponse>('/api/v1/safety-policy', { tenantId, signal }),

  getEnvironmentSafetyPolicy: (tenantId: string, environmentId: string, signal?: AbortSignal) =>
    apiRequest<SafetyPolicyResponse>(`/api/v1/environments/${environmentId}/safety-policy`, {
      tenantId,
      signal,
    }),

  createExperiment: (
    tenantId: string,
    topologyId: string,
    body: CreateExperimentRequest,
    signal?: AbortSignal,
  ) =>
    apiRequest<ExperimentResponse>(`/api/v1/topologies/${topologyId}/experiments`, {
      method: 'POST',
      tenantId,
      body,
      signal,
    }),

  getExperiment: (tenantId: string, topologyId: string, experimentId: string, signal?: AbortSignal) =>
    apiRequest<ExperimentResponse>(`/api/v1/topologies/${topologyId}/experiments/${experimentId}`, {
      tenantId,
      signal,
    }),

  evaluateExperiment: (
    tenantId: string,
    topologyId: string,
    experimentId: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<PolicyEvaluationResponse>(
      `/api/v1/topologies/${topologyId}/experiments/${experimentId}/evaluate`,
      { method: 'POST', tenantId, signal },
    ),

  requestExperimentApproval: (
    tenantId: string,
    topologyId: string,
    experimentId: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<ExperimentResponse>(
      `/api/v1/topologies/${topologyId}/experiments/${experimentId}/request-approval`,
      { method: 'POST', tenantId, signal },
    ),

  decideExperimentApproval: (
    tenantId: string,
    topologyId: string,
    experimentId: string,
    decision: 'APPROVED' | 'REJECTED',
    comments: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<ApprovalResponse>(
      `/api/v1/topologies/${topologyId}/experiments/${experimentId}/approvals`,
      {
        method: 'POST',
        tenantId,
        body: {
          decision,
          comments,
          approvalScope: 'SINGLE',
          expiresAt: new Date(Date.now() + 24 * 3600 * 1000).toISOString(),
        },
        signal,
      },
    ),

  revokeExperimentApproval: (
    tenantId: string,
    topologyId: string,
    experimentId: string,
    approvalId: string,
    reason: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<ApprovalResponse>(
      `/api/v1/topologies/${topologyId}/experiments/${experimentId}/approvals/${approvalId}/revoke`,
      {
        method: 'POST',
        tenantId,
        body: { reason },
        signal,
      },
    ),

  authorizeExecutionContract: (
    tenantId: string,
    topologyId: string,
    experimentId: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<ExecutionContractResponse>(
      `/api/v1/topologies/${topologyId}/experiments/${experimentId}/authorize-execution`,
      { method: 'POST', tenantId, signal },
    ),

  listExperimentAuditEvents: (
    tenantId: string,
    topologyId: string,
    experimentId: string,
    signal?: AbortSignal,
  ) =>
    apiRequest<AuditEventResponse[]>(
      `/api/v1/topologies/${topologyId}/experiments/${experimentId}/audit-events`,
      { tenantId, signal },
    ),
};
