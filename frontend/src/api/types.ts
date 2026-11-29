export type ComponentType =
  | 'CLUSTER'
  | 'NODE'
  | 'NAMESPACE'
  | 'WORKLOAD'
  | 'SERVICE'
  | 'CONTAINER'
  | 'DATABASE'
  | 'CACHE'
  | 'QUEUE'
  | 'STORAGE'
  | 'INGRESS'
  | 'NETWORK'
  | 'EXTERNAL_DEPENDENCY';

export type InfrastructureProvider = 'KUBERNETES' | 'AWS' | 'GCP' | 'AZURE' | 'ON_PREM' | 'HYBRID';

export type ComponentLifecycleState = 'ACTIVE' | 'DEGRADED' | 'STALE' | 'MISSING' | 'DECOMMISSIONED';

export type CriticalityLevel = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

export type TopologyLifecycleStatus = 'DRAFT' | 'ACTIVE' | 'ARCHIVED';

export type RelationshipType =
  | 'DEPENDS_ON'
  | 'CALLS'
  | 'READS_FROM'
  | 'WRITES_TO'
  | 'RUNS_ON'
  | 'ROUTES_TO'
  | 'CONTAINS'
  | 'REPLICATES_TO'
  | 'AUTHENTICATES_WITH';

export type RelationshipCategory = 'RUNTIME_DEPENDENCY' | 'INFRASTRUCTURE_HOSTING' | 'OWNERSHIP_STRUCTURE';

export type RelationshipProvenance = 'OBSERVED' | 'DECLARED' | 'INFERRED';

export type SnapshotStatus = 'OPEN' | 'FINALIZED';

export type ReconciliationRunStatus = 'RUNNING' | 'COMPLETED' | 'PARTIAL' | 'FAILED';

export type AnalysisDirection = 'DOWNSTREAM' | 'UPSTREAM' | 'BOTH';

export type SeverityLabel = 'LOW' | 'MODERATE' | 'HIGH' | 'CRITICAL';

export type ImpactClassification = 'DIRECT_IMPACT' | 'INDIRECT_IMPACT' | 'UPSTREAM_DEPENDENCY';

export type TruncationReason = 'NONE' | 'MAX_DEPTH_REACHED' | 'MAX_VISITED_NODES_REACHED';

export type ScenarioFailureType =
  | 'POD_FAILURE'
  | 'NODE_FAILURE'
  | 'DATABASE_UNAVAILABLE'
  | 'SERVICE_UNAVAILABLE'
  | 'NETWORK_PARTITION'
  | 'INCREASED_LATENCY'
  | 'STORAGE_UNAVAILABLE';

export type SimulationRunStatus = 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED';

export type ExperimentLifecycleState =
  | 'DRAFT'
  | 'PROPOSED'
  | 'POLICY_EVALUATED'
  | 'AWAITING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED'
  | 'READY_FOR_EXECUTION'
  | 'EXECUTING'
  | 'CANCELLED'
  | 'EXPIRED';

export type AbortConditionType =
  | 'MAX_DURATION_EXCEEDED'
  | 'ERROR_RATE_SPIKE'
  | 'LATENCY_SLO_BREACH'
  | 'CONNECTOR_HEARTBEAT_LOST'
  | 'MANUAL_OPERATOR_ABORT';

export type MembershipStatus = 'ACTIVE' | 'SUSPENDED' | 'REVOKED';

export interface HealthResponse {
  application: string;
  status: string;
  timestamp: string;
}

export interface UserProfileResponse {
  userId: string;
  displayName: string;
  email: string;
  active: boolean;
  createdAt: string;
}

export interface MembershipResponse {
  membershipId: string;
  tenantId: string;
  userId: string;
  userDisplayName: string;
  userEmail: string;
  status: MembershipStatus;
  roles: string[];
  permissions: string[];
  createdAt: string;
}

export interface RoleResponse {
  id: string;
  name: string;
  description: string;
  systemRole: boolean;
  permissions: string[];
}

export interface TopologyResponse {
  id: string;
  tenantId: string;
  projectId: string;
  environmentId: string;
  name: string;
  description: string | null;
  lifecycleStatus: TopologyLifecycleStatus;
  currentVersion: number;
  createdAt: string;
  updatedAt: string;
}

export interface TopologyNodeResponse {
  id: string;
  tenantId: string;
  projectId: string;
  environmentId: string;
  topologyId: string;
  externalResourceId: string;
  displayName: string;
  componentType: ComponentType;
  provider: InfrastructureProvider;
  region: string | null;
  availabilityZone: string | null;
  lifecycleState: ComponentLifecycleState;
  criticality: CriticalityLevel;
  metadata: Record<string, string>;
  labels: Record<string, string>;
  createdAt: string;
  updatedAt: string;
}

export interface TopologyEdgeResponse {
  id: string;
  tenantId: string;
  topologyId: string;
  sourceNodeId: string;
  targetNodeId: string;
  relationshipType: RelationshipType;
  criticality: CriticalityLevel;
  provenance: RelationshipProvenance;
  confidenceScore: number;
  metadata: Record<string, string>;
  createdAt: string;
  updatedAt: string;
}

export interface ObservationResponse {
  id: string;
  tenantId: string;
  environmentId: string;
  topologyId: string;
  resourceIdentifier: string;
  observedComponentType: ComponentType;
  observationSource: string;
  observedState: string;
  observedAt: string;
}

export interface SnapshotResponse {
  id: string;
  tenantId: string;
  topologyId: string;
  versionNumber: number;
  snapshotStatus: SnapshotStatus;
  provenance: RelationshipProvenance;
  summaryMetadata: Record<string, string>;
  componentCount: number;
  relationshipCount: number;
  createdAt: string;
  finalizedAt: string | null;
}

export interface ReconciliationRunResponse {
  id: string;
  tenantId: string;
  environmentId: string;
  topologyId: string;
  batchId: string;
  discoveryId: string | null;
  sourceType: string;
  idempotencyKey: string;
  status: ReconciliationRunStatus;
  completeFullScan: boolean;
  idempotentReplay: boolean;
  observationsExamined: number;
  nodesCreated: number;
  nodesUpdated: number;
  nodesUnchanged: number;
  nodesMarkedStale: number;
  edgesCreated: number;
  edgesUpdated: number;
  edgesUnchanged: number;
  edgesMarkedStale: number;
  unresolvedRelationships: number;
  conflictsCount: number;
  startedAt: string;
  completedAt: string | null;
}

export interface ComponentSummary {
  id: string;
  externalResourceId: string;
  displayName: string;
  componentType: ComponentType;
  criticality: CriticalityLevel;
  lifecycleState: ComponentLifecycleState;
}

export interface PathHop {
  fromComponentId: string;
  toComponentId: string;
  relationshipType: RelationshipType;
  category: RelationshipCategory;
  edgeLifecycleState: string;
  confidenceScore: number;
}

export interface AffectedComponent {
  component: ComponentSummary;
  depth: number;
  impactClassification: ImpactClassification;
  containsStaleOrMissing: boolean;
  shortestPath: PathHop[];
}

export interface TopologyQualitySummary {
  topologyVersion: number;
  latestSnapshotId: string | null;
  latestSnapshotVersion: number | null;
  latestReconciliationPartial: boolean;
  staleNodesEncountered: number;
  missingNodesEncountered: number;
  staleEdgesEncountered: number;
}

export interface BlastRadiusResponse {
  topologyId: string;
  target: ComponentSummary;
  direction: AnalysisDirection;
  maxDepthApplied: number;
  maxVisitedNodesApplied: number;
  truncated: boolean;
  truncationReason: TruncationReason;
  topologyQuality: TopologyQualitySummary;
  directlyAffected: AffectedComponent[];
  indirectlyAffected: AffectedComponent[];
  upstreamDependencies: AffectedComponent[];
  analyzedAt: string;
}

export interface ScoreFactor {
  factor: string;
  points: number;
  explanation: string;
}

export interface ComponentExposureResponse {
  topologyId: string;
  component: ComponentSummary;
  rawExposureScore: number;
  severityLabel: SeverityLabel;
  directDependantsCount: number;
  indirectDependantsCount: number;
  criticalApplicationsReachable: number;
  upstreamDependenciesCount: number;
  uncertainDueToStaleTopology: boolean;
  topologyQuality: TopologyQualitySummary;
  scoreFactors: ScoreFactor[];
  analyzedAt: string;
}

export interface SinglePointOfFailureCandidate {
  component: ComponentSummary;
  candidateClassification: string;
  rawExposureScore: number;
  severityLabel: SeverityLabel;
  totalDownstreamDependants: number;
  criticalApplicationsReachable: number;
  uncertainDueToStaleTopology: boolean;
  scoreFactors: ScoreFactor[];
}

export interface SinglePointOfFailureResponse {
  topologyId: string;
  topologyQuality: TopologyQualitySummary;
  componentsEvaluated: number;
  truncated: boolean;
  candidates: SinglePointOfFailureCandidate[];
  analyzedAt: string;
}

export interface CreateScenarioRequest {
  name: string;
  description?: string;
  failureType: ScenarioFailureType;
  targetNodeId: string;
  parameters: Record<string, string>;
  severity?: CriticalityLevel;
  enabled?: boolean;
}

export interface ScenarioResponse {
  id: string;
  tenantId: string;
  environmentId: string;
  topologyId: string;
  name: string;
  description: string | null;
  failureType: ScenarioFailureType;
  targetNodeId: string;
  parameters: Record<string, string>;
  severity: CriticalityLevel;
  scenarioVersion: number;
  enabled: boolean;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

export interface SimulateScenarioRequest {
  snapshotId: string;
  idempotencyKey: string;
  maxDepth?: number;
  maxVisitedNodes?: number;
}

export interface SimulatedImpactItem {
  nodeId: string;
  externalResourceId: string;
  displayName: string;
  componentType: ComponentType;
  criticality: CriticalityLevel;
  impactTier: string;
  impactClassification: string;
  depth: number;
  uncertain: boolean;
  dependencyPath: string[];
}

export interface SimulationRunResponse {
  runId: string;
  tenantId: string;
  environmentId: string;
  topologyId: string;
  scenarioId: string;
  scenarioVersion: number;
  snapshotId: string;
  snapshotVersion: number;
  idempotencyKey: string;
  status: SimulationRunStatus;
  engineVersion: string;
  simulationMode: string;
  parametersDigest: string;
  truncated: boolean;
  idempotentReplay: boolean;
  failureDiagnostics: string | null;
  startedAt: string;
  completedAt: string | null;
}

export interface SimulationResultResponse {
  runId: string;
  topologyId: string;
  scenario: ScenarioResponse;
  snapshotId: string;
  snapshotVersion: number;
  status: SimulationRunStatus;
  engineVersion: string;
  simulationMode: string;
  targetResource: ComponentSummary;
  exposureScore: number;
  severityLabel: SeverityLabel;
  truncated: boolean;
  directlyAffected: SimulatedImpactItem[];
  indirectlyAffected: SimulatedImpactItem[];
  potentiallyAffectedApplications: ComponentSummary[];
  topologyQualityWarnings: string[];
  assumptions: string[];
  uncertaintyIndicators: string[];
  recommendedInvestigationAreas: string[];
  startedAt: string;
  completedAt: string | null;
}

export interface SafetyPolicyResponse {
  id: string;
  tenantId: string;
  environmentId: string | null;
  policyVersion: number;
  enabled: boolean;
  prohibitProduction: boolean;
  maxDurationSeconds: number;
  maxAffectedResources: number;
  maxBlastRadiusScore: number;
  minApprovers: number;
  allowSelfApproval: boolean;
  requireRecoveryPlan: boolean;
  requireMaintenanceWindow: boolean;
  blockStaleTopology: boolean;
}

export interface CreateExperimentRequest {
  name: string;
  description?: string;
  snapshotId: string;
  targetNodeId: string;
  simulationRunId?: string;
  failureType: ScenarioFailureType;
  parameters: Record<string, string>;
  requestedDurationSeconds: number;
  requestedBlastRadiusLimit: number;
  recoveryPlan: Record<string, string>;
  abortConditions: AbortConditionType[];
}

export interface ExperimentResponse {
  id: string;
  tenantId: string;
  environmentId: string;
  topologyId: string;
  snapshotId: string;
  targetNodeId: string;
  simulationRunId: string | null;
  name: string;
  failureType: ScenarioFailureType;
  requestedDurationSeconds: number;
  requestedBlastRadiusLimit: number;
  riskClassification: CriticalityLevel;
  riskScore: number;
  creatorIdentity: string;
  experimentVersion: number;
  lifecycleState: ExperimentLifecycleState;
  abortConditions: string[];
  createdAt: string;
  updatedAt: string;
}

export interface PolicyEvaluationResponse {
  id: string;
  experimentId: string;
  experimentVersion: number;
  policyId: string;
  policyVersion: number | null;
  decision: string;
  riskScore: number;
  riskClassification: CriticalityLevel;
  blockingReasons: string[];
  warnings: string[];
  riskFactors: string[];
  evaluatedAt: string;
}

export interface ApprovalResponse {
  id: string;
  experimentId: string;
  experimentVersion: number;
  approverIdentity: string;
  decision: string;
  comments: string | null;
  approvalScope: string | null;
  expiresAt: string;
  revoked: boolean;
  decidedAt: string;
}

export interface ExecutionContractResponse {
  id: string;
  tenantId: string;
  environmentId: string;
  experimentId: string;
  experimentVersion: number;
  targetNodeId: string;
  failureType: ScenarioFailureType;
  maxDurationSeconds: number;
  maxBlastRadius: number;
  approvalIds: string[];
  policyId: string;
  policyVersion: number;
  snapshotId: string;
  snapshotVersion: number;
  issuedAt: string;
  expiresAt: string;
  nonce: string;
  contractDigest: string;
  governanceMode: string;
}

export interface AuditEventResponse {
  id: string;
  experimentVersion: number;
  eventType: string;
  actorIdentity: string;
  fromState: string | null;
  toState: string | null;
  summary: string;
  createdAt: string;
}

// View-level connector representation (populated from Demo Mode fixtures;
// human control-plane connector listing endpoint is not yet implemented on backend).
export interface ProjectSummaryResponse {
  id: string;
  tenantId: string;
  name: string;
  slug: string;
  repositoryUrl: string | null;
  createdAt: string;
}

export interface EnvironmentSummaryResponse {
  id: string;
  tenantId: string;
  projectId: string;
  name: string;
  environmentType: string;
  status: string;
}

export interface LiveConnectorResponse {
  id: string;
  tenantId: string;
  projectId: string | null;
  environmentId: string;
  environmentName: string;
  status: ConnectorSummary['status'];
  connectorVersion: string | null;
  protocolVersion: string | null;
  capabilities: string | null;
  lastHeartbeatAt: string | null;
}

export interface RbacAuditEventResponse {
  id: string;
  tenantId: string | null;
  actorUserId: string | null;
  action: string;
  targetResource: string;
  outcome: string;
  createdAt: string;
}

export interface ConnectorSummary {
  id: string;
  name: string;
  clusterName: string;
  tenantId: string;
  environmentId: string;
  environmentName: string;
  status: 'ACTIVE' | 'DEGRADED' | 'PENDING_ENROLLMENT' | 'REVOKED' | 'QUARANTINED';
  connectorVersion: string;
  protocolVersion: string;
  capabilities: string[];
  discoveryStatus: string;
  lastHeartbeatAt: string;
  recentEvents: Array<{ timestamp: string; type: string; summary: string }>;
}
