import { useMemo, useState } from 'react';
import type { TopologyNodeResponse } from '../api/types';
import {
  EmptyState,
  Panel,
  StatusBadge,
  toneForCriticality,
  toneForLifecycle,
} from '../components/ui/Primitives';
import { useCommandCenter } from '../context/CommandCenterContext';

const TYPE_LAYERS: Record<string, number> = {
  INGRESS: 0,
  NETWORK: 0,
  SERVICE: 1,
  WORKLOAD: 1,
  CONTAINER: 2,
  QUEUE: 2,
  DATABASE: 3,
  CACHE: 3,
  STORAGE: 4,
  NODE: 4,
  CLUSTER: 5,
  NAMESPACE: 5,
  EXTERNAL_DEPENDENCY: 3,
};

export function DigitalTwinView() {
  const { selectedTopology, nodes, edges, snapshots, reconciliations } = useCommandCenter();

  const [search, setSearch] = useState('');
  const [typeFilter, setTypeFilter] = useState('ALL');
  const [criticalityFilter, setCriticalityFilter] = useState('ALL');
  const [stateFilter, setStateFilter] = useState('ALL');
  const [selectedNodeId, setSelectedNodeId] = useState<string>('');
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [dragging, setDragging] = useState<{ startX: number; startY: number } | null>(null);

  const filteredNodes = useMemo(() => {
    const q = search.trim().toLowerCase();
    return nodes.filter((node) => {
      if (
        q &&
        !node.displayName.toLowerCase().includes(q) &&
        !node.externalResourceId.toLowerCase().includes(q)
      ) {
        return false;
      }
      if (typeFilter !== 'ALL' && node.componentType !== typeFilter) return false;
      if (criticalityFilter !== 'ALL' && node.criticality !== criticalityFilter) return false;
      if (stateFilter !== 'ALL' && node.lifecycleState !== stateFilter) return false;
      return true;
    });
  }, [nodes, search, typeFilter, criticalityFilter, stateFilter]);

  const visibleNodeIds = useMemo(() => new Set(filteredNodes.map((n) => n.id)), [filteredNodes]);

  const filteredEdges = useMemo(
    () =>
      edges.filter(
        (edge) => visibleNodeIds.has(edge.sourceNodeId) && visibleNodeIds.has(edge.targetNodeId),
      ),
    [edges, visibleNodeIds],
  );

  // Deterministic layered coordinates so large topologies remain readable without node pile-ups.
  const layoutPositions = useMemo(() => {
    const byLayer = new Map<number, TopologyNodeResponse[]>();
    for (const node of filteredNodes) {
      const layer = TYPE_LAYERS[node.componentType] ?? 2;
      const list = byLayer.get(layer) ?? [];
      list.push(node);
      byLayer.set(layer, list);
    }
    const positions = new Map<string, { x: number; y: number }>();
    const layers = Array.from(byLayer.keys()).sort((a, b) => a - b);
    layers.forEach((layer, rowIdx) => {
      const rowNodes = byLayer.get(layer) ?? [];
      const spacingX = 210;
      const offsetX = Math.max(40, (920 - rowNodes.length * spacingX) / 2);
      rowNodes.forEach((node, colIdx) => {
        positions.set(node.id, {
          x: offsetX + colIdx * spacingX,
          y: 56 + rowIdx * 105,
        });
      });
    });
    return positions;
  }, [filteredNodes]);

  const selectedNode = useMemo(
    () => nodes.find((n) => n.id === selectedNodeId) ?? filteredNodes[0] ?? null,
    [nodes, selectedNodeId, filteredNodes],
  );

  const incomingEdges = useMemo(
    () => (selectedNode ? edges.filter((e) => e.targetNodeId === selectedNode.id) : []),
    [edges, selectedNode],
  );
  const outgoingEdges = useMemo(
    () => (selectedNode ? edges.filter((e) => e.sourceNodeId === selectedNode.id) : []),
    [edges, selectedNode],
  );

  const nodeById = useMemo(() => new Map(nodes.map((n) => [n.id, n])), [nodes]);
  const latestSnapshot = snapshots[0] ?? null;
  const latestRec = reconciliations[0] ?? null;
  const componentTypes = Array.from(new Set(nodes.map((n) => n.componentType))).sort();

  return (
    <>
      <Panel
        title="Digital Twin Explorer"
        subtitle={
          selectedTopology
            ? `${selectedTopology.name} · v${selectedTopology.currentVersion}${
                latestSnapshot ? ` · Snapshot v${latestSnapshot.versionNumber}` : ''
              }`
            : 'Interactive infrastructure topology graph'
        }
        actions={
          <>
            <button type="button" className="btn btn-sm" onClick={() => setZoom((z) => Math.min(2, z + 0.15))}>
              Zoom +
            </button>
            <button type="button" className="btn btn-sm" onClick={() => setZoom((z) => Math.max(0.5, z - 0.15))}>
              Zoom -
            </button>
            <button
              type="button"
              className="btn btn-sm"
              onClick={() => {
                setZoom(1);
                setPan({ x: 0, y: 0 });
              }}
            >
              Reset View
            </button>
          </>
        }
      >
        <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
          <input
            aria-label="Search components"
            className="input"
            style={{ minWidth: 220 }}
            placeholder="Search name or resource ID..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          <select
            aria-label="Filter by resource type"
            className="select"
            value={typeFilter}
            onChange={(e) => setTypeFilter(e.target.value)}
          >
            <option value="ALL">All Types</option>
            {componentTypes.map((t) => (
              <option key={t} value={t}>
                {t}
              </option>
            ))}
          </select>
          <select
            aria-label="Filter by criticality"
            className="select"
            value={criticalityFilter}
            onChange={(e) => setCriticalityFilter(e.target.value)}
          >
            <option value="ALL">All Criticalities</option>
            <option value="CRITICAL">CRITICAL</option>
            <option value="HIGH">HIGH</option>
            <option value="MEDIUM">MEDIUM</option>
            <option value="LOW">LOW</option>
          </select>
          <select
            aria-label="Filter by lifecycle state"
            className="select"
            value={stateFilter}
            onChange={(e) => setStateFilter(e.target.value)}
          >
            <option value="ALL">All Lifecycle States</option>
            <option value="ACTIVE">ACTIVE</option>
            <option value="DEGRADED">DEGRADED</option>
            <option value="STALE">STALE</option>
            <option value="MISSING">MISSING</option>
          </select>
          {latestRec && latestRec.unresolvedRelationships > 0 && (
            <StatusBadge tone="warn">
              {latestRec.unresolvedRelationships} unresolved relationships
            </StatusBadge>
          )}
        </div>

        {filteredNodes.length === 0 ? (
          <EmptyState
            title="No matching topology components"
            description="Adjust your search/filters or load a Digital Twin topology from the Dashboard."
          />
        ) : (
          <div className="split-workspace">
            <div
              style={{
                border: '1px solid var(--border-subtle)',
                borderRadius: 'var(--radius-md)',
                backgroundColor: '#07090d',
                overflow: 'hidden',
                height: 540,
                cursor: dragging ? 'grabbing' : 'grab',
              }}
              onMouseDown={(e) => setDragging({ startX: e.clientX - pan.x, startY: e.clientY - pan.y })}
              onMouseMove={(e) => {
                if (dragging) {
                  setPan({ x: e.clientX - dragging.startX, y: e.clientY - dragging.startY });
                }
              }}
              onMouseUp={() => setDragging(null)}
              onMouseLeave={() => setDragging(null)}
            >
              <svg
                role="img"
                aria-label="Digital Twin Topology Graph"
                width="100%"
                height="100%"
                viewBox="0 0 960 660"
              >
                <defs>
                  <marker
                    id="arrow-edge"
                    viewBox="0 0 10 10"
                    refX="8"
                    refY="5"
                    markerWidth="6"
                    markerHeight="6"
                    orient="auto-start-reverse"
                  >
                    <path d="M 0 1 L 10 5 L 0 9 z" fill="#475569" />
                  </marker>
                </defs>

                <g transform={`translate(${pan.x}, ${pan.y}) scale(${zoom})`}>
                  {filteredEdges.map((edge) => {
                    const src = layoutPositions.get(edge.sourceNodeId);
                    const dst = layoutPositions.get(edge.targetNodeId);
                    if (!src || !dst) return null;
                    const x1 = src.x + 85;
                    const y1 = src.y + 46;
                    const x2 = dst.x + 85;
                    const y2 = dst.y;
                    const isHighlighted =
                      selectedNode &&
                      (edge.sourceNodeId === selectedNode.id ||
                        edge.targetNodeId === selectedNode.id);
                    return (
                      <g key={edge.id}>
                        <line
                          x1={x1}
                          y1={y1}
                          x2={x2}
                          y2={y2}
                          stroke={isHighlighted ? '#3b82f6' : '#334155'}
                          strokeWidth={isHighlighted ? 2 : 1.25}
                          strokeDasharray={edge.provenance === 'INFERRED' ? '4 3' : undefined}
                          markerEnd="url(#arrow-edge)"
                        />
                        {isHighlighted && (
                          <text
                            x={(x1 + x2) / 2}
                            y={(y1 + y2) / 2 - 4}
                            fill="#93c5fd"
                            fontSize="9"
                            fontFamily="monospace"
                            textAnchor="middle"
                          >
                            {edge.relationshipType}
                          </text>
                        )}
                      </g>
                    );
                  })}

                  {filteredNodes.map((node) => {
                    const pos = layoutPositions.get(node.id);
                    if (!pos) return null;
                    const isSelected = selectedNode?.id === node.id;
                    const borderColor =
                      node.lifecycleState === 'STALE'
                        ? '#f59e0b'
                        : node.lifecycleState === 'MISSING'
                          ? '#ef4444'
                          : isSelected
                            ? '#3b82f6'
                            : '#2d3748';
                    return (
                      <g
                        key={node.id}
                        transform={`translate(${pos.x}, ${pos.y})`}
                        style={{ cursor: 'pointer' }}
                        tabIndex={0}
                        role="button"
                        aria-label={`Select node ${node.displayName}`}
                        onClick={() => setSelectedNodeId(node.id)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' || e.key === ' ') {
                            e.preventDefault();
                            setSelectedNodeId(node.id);
                          }
                        }}
                      >
                        <rect
                          width={170}
                          height={48}
                          rx={5}
                          fill={isSelected ? '#17253b' : '#11161f'}
                          stroke={borderColor}
                          strokeWidth={isSelected ? 2 : 1.2}
                        />
                        <text
                          x={10}
                          y={18}
                          fill="#e8eef5"
                          fontSize="11"
                          fontWeight="600"
                          fontFamily="sans-serif"
                        >
                          {node.displayName.slice(0, 21)}
                        </text>
                        <text
                          x={10}
                          y={35}
                          fill="#8b9ab0"
                          fontSize="9"
                          fontFamily="monospace"
                        >
                          {node.componentType} · {node.lifecycleState}
                        </text>
                      </g>
                    );
                  })}
                </g>
              </svg>
            </div>

            <aside className="panel" aria-label="Selected component details">
              {selectedNode ? (
                <>
                  <div className="panel-header">
                    <div>
                      <h3 className="panel-title">{selectedNode.displayName}</h3>
                      <p className="panel-subtitle mono" style={{ wordBreak: 'break-all' }}>
                        {selectedNode.externalResourceId}
                      </p>
                    </div>
                  </div>
                  <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }}>
                    <StatusBadge tone="info">{selectedNode.componentType}</StatusBadge>
                    <StatusBadge tone={toneForCriticality(selectedNode.criticality)}>
                      {selectedNode.criticality}
                    </StatusBadge>
                    <StatusBadge tone={toneForLifecycle(selectedNode.lifecycleState)}>
                      {selectedNode.lifecycleState}
                    </StatusBadge>
                  </div>
                  <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                    <div>Provider: {selectedNode.provider}</div>
                    <div>Region: {selectedNode.region ?? 'N/A'}</div>
                    <div>AZ: {selectedNode.availabilityZone ?? 'N/A'}</div>
                  </div>

                  <div>
                    <div className="metric-label">Outgoing Relationships ({outgoingEdges.length})</div>
                    {outgoingEdges.length === 0 ? (
                      <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>None</span>
                    ) : (
                      <ul style={{ margin: '0.3rem 0 0', paddingLeft: '1rem', fontSize: '0.76rem' }}>
                        {outgoingEdges.map((e) => (
                          <li key={e.id}>
                            <span className="mono">{e.relationshipType}</span> →{' '}
                            {nodeById.get(e.targetNodeId)?.displayName ?? e.targetNodeId} (
                            {e.provenance})
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>

                  <div>
                    <div className="metric-label">Incoming Relationships ({incomingEdges.length})</div>
                    {incomingEdges.length === 0 ? (
                      <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>None</span>
                    ) : (
                      <ul style={{ margin: '0.3rem 0 0', paddingLeft: '1rem', fontSize: '0.76rem' }}>
                        {incomingEdges.map((e) => (
                          <li key={e.id}>
                            {nodeById.get(e.sourceNodeId)?.displayName ?? e.sourceNodeId} →{' '}
                            <span className="mono">{e.relationshipType}</span> ({e.provenance})
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>

                  <div>
                    <div className="metric-label">Metadata</div>
                    <pre
                      className="mono"
                      style={{
                        margin: '0.3rem 0 0',
                        padding: '0.5rem',
                        backgroundColor: 'var(--bg-input)',
                        borderRadius: 'var(--radius-sm)',
                        fontSize: '0.7rem',
                        overflowX: 'auto',
                      }}
                    >
                      {JSON.stringify(selectedNode.metadata, null, 2)}
                    </pre>
                  </div>
                </>
              ) : (
                <EmptyState
                  title="Select a component"
                  description="Click any node in the graph to inspect relationships and metadata."
                />
              )}
            </aside>
          </div>
        )}
      </Panel>
    </>
  );
}
