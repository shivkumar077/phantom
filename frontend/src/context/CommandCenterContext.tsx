import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { ApiClientError } from '../auth/apiClient';
import {
  clearSession,
  getAccessToken,
  handleRedirectCallback,
  isOidcConfigured,
  logout as oidcLogout,
  onSessionExpired,
  startLogin,
} from '../auth/oidcClient';
import { fetchHealth, phantomApi } from '../api/phantomApi';
import type {
  ApprovalResponse,
  AuditEventResponse,
  ConnectorSummary,
  ExecutionContractResponse,
  ExperimentResponse,
  HealthResponse,
  MembershipResponse,
  PolicyEvaluationResponse,
  ReconciliationRunResponse,
  SafetyPolicyResponse,
  ScenarioResponse,
  SimulationResultResponse,
  SimulationRunResponse,
  SnapshotResponse,
  TopologyEdgeResponse,
  TopologyNodeResponse,
  TopologyResponse,
  UserProfileResponse,
} from '../api/types';
import {
  DEMO_PROJECT_ID,
  DEMO_TENANT_ID,
  DEMO_TOPOLOGY_ID,
  demoApprovals,
  demoAuditEvents,
  demoConnectors,
  demoContract,
  demoEdges,
  demoEnvironments,
  demoEvaluation,
  demoExperiments,
  demoMemberships,
  demoNodes,
  demoReconciliations,
  demoSafetyPolicy,
  demoScenarios,
  demoSimulationResult,
  demoSimulationRun,
  demoSnapshots,
  demoTopologies,
  demoUser,
} from '../data/demoFixtures';

export type NavRoute =
  | 'dashboard'
  | 'twin'
  | 'dependencies'
  | 'blast-radius'
  | 'connectors'
  | 'simulations'
  | 'experiments'
  | 'approvals'
  | 'policies'
  | 'audit';

export type AppMode = 'live' | 'demo';

export interface NotificationItem {
  id: string;
  level: 'info' | 'warning' | 'error';
  message: string;
  timestamp: string;
}

interface CommandCenterContextValue {
  mode: AppMode;
  enterDemoMode: () => void;
  exitDemoMode: () => void;
  route: NavRoute;
  setRoute: (route: NavRoute) => void;
  oidcConfigured: boolean;
  isAuthenticated: boolean;
  authLoading: boolean;
  authError: string | null;
  login: () => Promise<void>;
  logout: () => Promise<void>;
  health: HealthResponse | null;
  user: UserProfileResponse | null;
  memberships: MembershipResponse[];
  selectedTenantId: string;
  setSelectedTenantId: (tenantId: string) => void;
  selectedEnvironmentId: string;
  setSelectedEnvironmentId: (envId: string) => void;
  projectIdInput: string;
  setProjectIdInput: (projectId: string) => void;
  topologyIdInput: string;
  setTopologyIdInput: (topologyId: string) => void;
  availableEnvironments: Array<{ id: string; name: string; type: string }>;
  activePermissions: Set<string>;
  hasPermission: (perm: string) => boolean;
  topologies: TopologyResponse[];
  selectedTopology: TopologyResponse | null;
  nodes: TopologyNodeResponse[];
  edges: TopologyEdgeResponse[];
  snapshots: SnapshotResponse[];
  reconciliations: ReconciliationRunResponse[];
  scenarios: ScenarioResponse[];
  simulationRuns: SimulationRunResponse[];
  latestSimulationResult: SimulationResultResponse | null;
  experiments: ExperimentResponse[];
  selectedExperimentId: string;
  setSelectedExperimentId: (id: string) => void;
  latestEvaluation: PolicyEvaluationResponse | null;
  approvals: ApprovalResponse[];
  executionContract: ExecutionContractResponse | null;
  auditEvents: AuditEventResponse[];
  safetyPolicy: SafetyPolicyResponse | null;
  connectors: ConnectorSummary[];
  dataLoading: boolean;
  dataError: string | null;
  notifications: NotificationItem[];
  dismissNotification: (id: string) => void;
  refreshLiveWorkspace: () => Promise<void>;
  loadTopologyById: (topologyId: string) => Promise<void>;
  loadProjectTopologies: (projectId: string) => Promise<void>;
  setExperimentsState: React.Dispatch<React.SetStateAction<ExperimentResponse[]>>;
  setScenariosState: React.Dispatch<React.SetStateAction<ScenarioResponse[]>>;
  setSimulationRunsState: React.Dispatch<React.SetStateAction<SimulationRunResponse[]>>;
  setLatestSimulationResultState: React.Dispatch<
    React.SetStateAction<SimulationResultResponse | null>
  >;
  setLatestEvaluationState: React.Dispatch<React.SetStateAction<PolicyEvaluationResponse | null>>;
  setApprovalsState: React.Dispatch<React.SetStateAction<ApprovalResponse[]>>;
  setExecutionContractState: React.Dispatch<React.SetStateAction<ExecutionContractResponse | null>>;
  setAuditEventsState: React.Dispatch<React.SetStateAction<AuditEventResponse[]>>;
}

const CommandCenterContext = createContext<CommandCenterContextValue | null>(null);

export function CommandCenterProvider({ children }: { children: ReactNode }) {
  const [mode, setMode] = useState<AppMode>('live');
  const [route, setRoute] = useState<NavRoute>('dashboard');

  const oidcConfigured = isOidcConfigured();
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(() => Boolean(getAccessToken()));
  const [authLoading, setAuthLoading] = useState<boolean>(false);
  const [authError, setAuthError] = useState<string | null>(null);

  const [health, setHealth] = useState<HealthResponse | null>(null);
  const [user, setUser] = useState<UserProfileResponse | null>(null);
  const [memberships, setMemberships] = useState<MembershipResponse[]>([]);
  const [selectedTenantId, setSelectedTenantId] = useState<string>('');
  const [selectedEnvironmentId, setSelectedEnvironmentId] = useState<string>('');
  const [projectIdInput, setProjectIdInput] = useState<string>('');
  const [topologyIdInput, setTopologyIdInput] = useState<string>('');

  const [topologies, setTopologies] = useState<TopologyResponse[]>([]);
  const [nodes, setNodes] = useState<TopologyNodeResponse[]>([]);
  const [edges, setEdges] = useState<TopologyEdgeResponse[]>([]);
  const [snapshots, setSnapshots] = useState<SnapshotResponse[]>([]);
  const [reconciliations, setReconciliations] = useState<ReconciliationRunResponse[]>([]);
  const [scenarios, setScenarios] = useState<ScenarioResponse[]>([]);
  const [simulationRuns, setSimulationRuns] = useState<SimulationRunResponse[]>([]);
  const [latestSimulationResult, setLatestSimulationResult] =
    useState<SimulationResultResponse | null>(null);
  const [experiments, setExperiments] = useState<ExperimentResponse[]>([]);
  const [selectedExperimentId, setSelectedExperimentId] = useState<string>('');
  const [latestEvaluation, setLatestEvaluation] = useState<PolicyEvaluationResponse | null>(null);
  const [approvals, setApprovals] = useState<ApprovalResponse[]>([]);
  const [executionContract, setExecutionContract] = useState<ExecutionContractResponse | null>(
    null,
  );
  const [auditEvents, setAuditEvents] = useState<AuditEventResponse[]>([]);
  const [safetyPolicy, setSafetyPolicy] = useState<SafetyPolicyResponse | null>(null);
  const [connectors, setConnectors] = useState<ConnectorSummary[]>([]);

  const [dataLoading, setDataLoading] = useState<boolean>(false);
  const [dataError, setDataError] = useState<string | null>(null);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);

  const pushNotification = useCallback((level: NotificationItem['level'], message: string) => {
    setNotifications((prev) => [
      { id: `${Date.now()}-${Math.random()}`, level, message, timestamp: new Date().toISOString() },
      ...prev.slice(0, 9),
    ]);
  }, []);

  const dismissNotification = useCallback((id: string) => {
    setNotifications((prev) => prev.filter((item) => item.id !== id));
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    fetchHealth(controller.signal)
      .then(setHealth)
      .catch(() => {
        // Control plane may be offline during standalone frontend evaluation.
      });
    return () => controller.abort();
  }, []);

  useEffect(() => {
    return onSessionExpired(() => {
      setIsAuthenticated(false);
      setUser(null);
      setMemberships([]);
      setAuthError('Your OIDC session expired. Please sign in again.');
      pushNotification('warning', 'Session expired (401). Re-authentication required.');
    });
  }, [pushNotification]);

  const loadIdentity = useCallback(async () => {
    setAuthLoading(true);
    setAuthError(null);
    try {
      const [me, myMemberships] = await Promise.all([
        phantomApi.getMe(),
        phantomApi.getMyMemberships(),
      ]);
      setUser(me);
      setMemberships(myMemberships);
      setIsAuthenticated(true);
      const firstActive = myMemberships.find((m) => m.status === 'ACTIVE') ?? myMemberships[0];
      if (firstActive) {
        setSelectedTenantId((prev) => prev || firstActive.tenantId);
      }
    } catch (err) {
      if (err instanceof ApiClientError && err.status === 401) {
        clearSession(false);
        setIsAuthenticated(false);
      }
      setAuthError(err instanceof Error ? err.message : 'Failed to load authenticated identity.');
    } finally {
      setAuthLoading(false);
    }
  }, []);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    if (params.has('code') && params.has('state')) {
      setAuthLoading(true);
      handleRedirectCallback(params)
        .then(() => {
          window.history.replaceState({}, document.title, window.location.pathname);
          return loadIdentity();
        })
        .catch((err: unknown) => {
          setAuthError(err instanceof Error ? err.message : 'OIDC callback failed.');
          setAuthLoading(false);
        });
    } else if (getAccessToken()) {
      void loadIdentity();
    }
  }, [loadIdentity]);

  const enterDemoMode = useCallback(() => {
    setMode('demo');
    setDataError(null);
    setAuthError(null);
    setUser(demoUser);
    setMemberships(demoMemberships);
    setSelectedTenantId(DEMO_TENANT_ID);
    setSelectedEnvironmentId(demoEnvironments[0].id);
    setProjectIdInput(DEMO_PROJECT_ID);
    setTopologyIdInput(DEMO_TOPOLOGY_ID);
    setTopologies(demoTopologies);
    setNodes(demoNodes);
    setEdges(demoEdges);
    setSnapshots(demoSnapshots);
    setReconciliations(demoReconciliations);
    setScenarios(demoScenarios);
    setSimulationRuns([demoSimulationRun]);
    setLatestSimulationResult(demoSimulationResult);
    setExperiments(demoExperiments);
    setSelectedExperimentId(demoExperiments[0]?.id ?? '');
    setLatestEvaluation(demoEvaluation);
    setApprovals(demoApprovals);
    setExecutionContract(demoContract);
    setAuditEvents(demoAuditEvents);
    setSafetyPolicy(demoSafetyPolicy);
    setConnectors(demoConnectors);
    pushNotification('info', 'Entered DEMO MODE with isolated synthetic reliability fixtures.');
  }, [pushNotification]);

  const exitDemoMode = useCallback(() => {
    setMode('live');
    setTopologies([]);
    setNodes([]);
    setEdges([]);
    setSnapshots([]);
    setReconciliations([]);
    setScenarios([]);
    setSimulationRuns([]);
    setLatestSimulationResult(null);
    setExperiments([]);
    setSelectedExperimentId('');
    setLatestEvaluation(null);
    setApprovals([]);
    setExecutionContract(null);
    setAuditEvents([]);
    setSafetyPolicy(null);
    setConnectors([]);
    setSelectedTenantId('');
    setSelectedEnvironmentId('');
    setProjectIdInput('');
    setTopologyIdInput('');
    if (getAccessToken()) {
      void loadIdentity();
    } else {
      setUser(null);
      setMemberships([]);
    }
  }, [loadIdentity]);

  const loadTopologyById = useCallback(
    async (topologyId: string) => {
      if (mode !== 'live' || !selectedTenantId || !topologyId.trim()) {
        return;
      }
      setDataLoading(true);
      setDataError(null);
      try {
        const [topo, nodeList, edgeList, snapList, recList, scenList, expList] = await Promise.all([
          phantomApi.getTopology(selectedTenantId, topologyId.trim()),
          phantomApi.listNodes(selectedTenantId, topologyId.trim()),
          phantomApi.listEdges(selectedTenantId, topologyId.trim()),
          phantomApi.listSnapshots(selectedTenantId, topologyId.trim()),
          phantomApi.listReconciliations(selectedTenantId, topologyId.trim()),
          phantomApi.listScenarios(selectedTenantId, topologyId.trim()),
          phantomApi.listExperiments(selectedTenantId, topologyId.trim()).catch(() => []),
        ]);
        setTopologies((prev) =>
          prev.some((item) => item.id === topo.id) ? prev : [topo, ...prev],
        );
        setTopologyIdInput(topo.id);
        setSelectedEnvironmentId(topo.environmentId);
        setNodes(nodeList);
        setEdges(edgeList);
        setSnapshots(snapList);
        setReconciliations(recList);
        setScenarios(scenList);
        setExperiments(expList);
        if (expList[0]) {
          setSelectedExperimentId((prev) => prev || expList[0].id);
        }
      } catch (err) {
        setDataError(err instanceof Error ? err.message : 'Failed to load topology workspace.');
      } finally {
        setDataLoading(false);
      }
    },
    [mode, selectedTenantId],
  );

  const loadProjectTopologies = useCallback(
    async (projectId: string) => {
      if (mode !== 'live' || !selectedTenantId || !projectId.trim()) {
        return;
      }
      setDataLoading(true);
      setDataError(null);
      try {
        const list = await phantomApi.listProjectTopologies(selectedTenantId, projectId.trim());
        setTopologies(list);
        if (list[0]) {
          await loadTopologyById(list[0].id);
        }
      } catch (err) {
        setDataError(err instanceof Error ? err.message : 'Failed to list project topologies.');
      } finally {
        setDataLoading(false);
      }
    },
    [loadTopologyById, mode, selectedTenantId],
  );

  const refreshLiveWorkspace = useCallback(async () => {
    if (mode !== 'live' || !selectedTenantId) {
      return;
    }
    setDataLoading(true);
    setDataError(null);
    try {
      const [policy, liveConnectors] = await Promise.all([
        selectedEnvironmentId
          ? phantomApi.getEnvironmentSafetyPolicy(selectedTenantId, selectedEnvironmentId)
          : phantomApi.getTenantSafetyPolicy(selectedTenantId),
        phantomApi.listConnectors(selectedTenantId).catch(() => []),
      ]);
      setSafetyPolicy(policy);
      setConnectors(
        liveConnectors.map((c) => ({
          id: c.id,
          name: `connector-${c.id.slice(0, 8)}`,
          clusterName: c.environmentName,
          tenantId: c.tenantId,
          environmentId: c.environmentId,
          environmentName: c.environmentName,
          status: c.status,
          connectorVersion: c.connectorVersion ?? 'unknown',
          protocolVersion: c.protocolVersion ?? 'PCP/1.0',
          capabilities: c.capabilities ? c.capabilities.split(',').map((s) => s.trim()) : [],
          discoveryStatus: c.lastHeartbeatAt ? `Last heartbeat ${c.lastHeartbeatAt}` : 'No heartbeat recorded',
          lastHeartbeatAt: c.lastHeartbeatAt ?? 'N/A',
          recentEvents: [],
        })),
      );
    } catch (err) {
      if (err instanceof ApiClientError && err.status === 404) {
        setSafetyPolicy(null);
      } else {
        setDataError(err instanceof Error ? err.message : 'Failed to refresh safety policy.');
      }
    } finally {
      setDataLoading(false);
    }
    if (topologyIdInput) {
      await loadTopologyById(topologyIdInput);
    }
  }, [loadTopologyById, mode, selectedEnvironmentId, selectedTenantId, topologyIdInput]);

  const activePermissions = useMemo(() => {
    const activeMembership = memberships.find((m) => m.tenantId === selectedTenantId);
    return new Set(activeMembership?.permissions ?? []);
  }, [memberships, selectedTenantId]);

  const hasPermission = useCallback(
    (perm: string) => activePermissions.has(perm),
    [activePermissions],
  );

  const availableEnvironments = useMemo(() => {
    if (mode === 'demo') {
      return demoEnvironments;
    }
    const uniqueIds = Array.from(new Set(topologies.map((t) => t.environmentId)));
    return uniqueIds.map((id) => ({ id, name: id.slice(0, 8), type: 'ENVIRONMENT' }));
  }, [mode, topologies]);

  const selectedTopology = useMemo(
    () => topologies.find((t) => t.id === topologyIdInput) ?? topologies[0] ?? null,
    [topologies, topologyIdInput],
  );

  const value: CommandCenterContextValue = {
    mode,
    enterDemoMode,
    exitDemoMode,
    route,
    setRoute,
    oidcConfigured,
    isAuthenticated,
    authLoading,
    authError,
    login: startLogin,
    logout: async () => {
      await oidcLogout();
      setIsAuthenticated(false);
      setUser(null);
      setMemberships([]);
    },
    health,
    user,
    memberships,
    selectedTenantId,
    setSelectedTenantId,
    selectedEnvironmentId,
    setSelectedEnvironmentId,
    projectIdInput,
    setProjectIdInput,
    topologyIdInput,
    setTopologyIdInput,
    availableEnvironments,
    activePermissions,
    hasPermission,
    topologies,
    selectedTopology,
    nodes,
    edges,
    snapshots,
    reconciliations,
    scenarios,
    simulationRuns,
    latestSimulationResult,
    experiments,
    selectedExperimentId,
    setSelectedExperimentId,
    latestEvaluation,
    approvals,
    executionContract,
    auditEvents,
    safetyPolicy,
    connectors,
    dataLoading,
    dataError,
    notifications,
    dismissNotification,
    refreshLiveWorkspace,
    loadTopologyById,
    loadProjectTopologies,
    setExperimentsState: setExperiments,
    setScenariosState: setScenarios,
    setSimulationRunsState: setSimulationRuns,
    setLatestSimulationResultState: setLatestSimulationResult,
    setLatestEvaluationState: setLatestEvaluation,
    setApprovalsState: setApprovals,
    setExecutionContractState: setExecutionContract,
    setAuditEventsState: setAuditEvents,
  };

  return <CommandCenterContext.Provider value={value}>{children}</CommandCenterContext.Provider>;
}

export function useCommandCenter(): CommandCenterContextValue {
  const ctx = useContext(CommandCenterContext);
  if (!ctx) {
    throw new Error('useCommandCenter must be used inside CommandCenterProvider.');
  }
  return ctx;
}
