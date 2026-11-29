import { useState, type ReactNode } from 'react';
import { useCommandCenter, type NavRoute } from '../../context/CommandCenterContext';
import { StatusBadge } from '../ui/Primitives';

interface NavGroup {
  label: string;
  items: Array<{ id: NavRoute; label: string; icon: string }>;
}

const NAV_GROUPS: NavGroup[] = [
  {
    label: 'OVERVIEW',
    items: [{ id: 'dashboard', label: 'Dashboard', icon: 'OV' }],
  },
  {
    label: 'INFRASTRUCTURE',
    items: [
      { id: 'twin', label: 'Digital Twin', icon: 'DT' },
      { id: 'dependencies', label: 'Dependencies', icon: 'DP' },
      { id: 'blast-radius', label: 'Blast Radius', icon: 'BR' },
      { id: 'connectors', label: 'Connectors', icon: 'CN' },
    ],
  },
  {
    label: 'RELIABILITY',
    items: [
      { id: 'simulations', label: 'Simulations', icon: 'SM' },
      { id: 'experiments', label: 'Experiments', icon: 'EX' },
    ],
  },
  {
    label: 'GOVERNANCE',
    items: [
      { id: 'approvals', label: 'Approvals', icon: 'AP' },
      { id: 'policies', label: 'Safety Policies', icon: 'SP' },
      { id: 'audit', label: 'Audit & Security', icon: 'AU' },
    ],
  },
];

const ROUTE_TITLES: Record<NavRoute, { group: string; title: string }> = {
  dashboard: { group: 'OVERVIEW', title: 'Dashboard' },
  twin: { group: 'INFRASTRUCTURE', title: 'Digital Twin Explorer' },
  dependencies: { group: 'INFRASTRUCTURE', title: 'Dependency Intelligence' },
  'blast-radius': { group: 'INFRASTRUCTURE', title: 'Blast Radius Explorer' },
  connectors: { group: 'INFRASTRUCTURE', title: 'Connectors' },
  simulations: { group: 'RELIABILITY', title: 'Reliability Simulations' },
  experiments: { group: 'RELIABILITY', title: 'Chaos Experiments' },
  approvals: { group: 'GOVERNANCE', title: 'Approvals' },
  policies: { group: 'GOVERNANCE', title: 'Safety Policies' },
  audit: { group: 'GOVERNANCE', title: 'Audit & Security' },
};

export function AppShell({ children }: { children: ReactNode }) {
  const {
    mode,
    enterDemoMode,
    exitDemoMode,
    route,
    setRoute,
    oidcConfigured,
    isAuthenticated,
    authLoading,
    authError,
    login,
    logout,
    user,
    memberships,
    selectedTenantId,
    setSelectedTenantId,
    selectedEnvironmentId,
    setSelectedEnvironmentId,
    availableEnvironments,
    notifications,
    dismissNotification,
    dataError,
  } = useCommandCenter();

  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const [showNotifications, setShowNotifications] = useState(false);

  const crumb = ROUTE_TITLES[route];

  return (
    <div className="cc-shell">
      <aside
        className={`cc-sidebar ${collapsed ? 'collapsed' : ''} ${mobileOpen ? 'mobile-open' : ''}`}
        aria-label="Primary navigation"
      >
        <div className="cc-sidebar-header">
          <div className="cc-brand">
            <span className="cc-brand-mark" aria-hidden="true" />
            {!collapsed && <span className="cc-brand-name">PHANTOM</span>}
          </div>
          <button
            type="button"
            className="btn btn-sm"
            onClick={() => setCollapsed((c) => !c)}
            aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
          >
            {collapsed ? '>>' : '<<'}
          </button>
        </div>

        <nav className="cc-nav">
          {NAV_GROUPS.map((group) => (
            <div key={group.label}>
              {!collapsed && <div className="cc-nav-group-label">{group.label}</div>}
              {group.items.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={`cc-nav-item ${route === item.id ? 'active' : ''}`}
                  aria-current={route === item.id ? 'page' : undefined}
                  onClick={() => {
                    setRoute(item.id);
                    setMobileOpen(false);
                  }}
                >
                  <span className="cc-nav-icon" aria-hidden="true">
                    {item.icon}
                  </span>
                  {!collapsed && <span>{item.label}</span>}
                </button>
              ))}
            </div>
          ))}
        </nav>
      </aside>

      <div className="cc-main-column">
        <header className="cc-topbar">
          <div className="cc-topbar-left">
            <button
              type="button"
              className="btn btn-sm mobile-only"
              onClick={() => setMobileOpen((v) => !v)}
              aria-label="Toggle navigation menu"
            >
              Menu
            </button>
            <nav className="cc-breadcrumb" aria-label="Breadcrumb">
              <span>PHANTOM</span>
              <span>/</span>
              <span>{crumb.group}</span>
              <span>/</span>
              <span className="cc-breadcrumb-current">{crumb.title}</span>
            </nav>
          </div>

          <div className="cc-topbar-right">
            <label className="mono" style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
              Tenant{' '}
              <select
                aria-label="Tenant selector"
                className="select select-compact"
                value={selectedTenantId}
                onChange={(e) => setSelectedTenantId(e.target.value)}
                disabled={memberships.length === 0}
              >
                {memberships.length === 0 ? (
                  <option value="">No tenant</option>
                ) : (
                  memberships.map((m) => (
                    <option key={m.tenantId} value={m.tenantId}>
                      {m.tenantId.slice(0, 18)} ({m.status})
                    </option>
                  ))
                )}
              </select>
            </label>

            <label className="mono" style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
              Env{' '}
              <select
                aria-label="Environment selector"
                className="select select-compact"
                value={selectedEnvironmentId}
                onChange={(e) => setSelectedEnvironmentId(e.target.value)}
                disabled={availableEnvironments.length === 0}
              >
                {availableEnvironments.length === 0 ? (
                  <option value="">All / Unscoped</option>
                ) : (
                  availableEnvironments.map((env) => (
                    <option key={env.id} value={env.id}>
                      {env.name}
                    </option>
                  ))
                )}
              </select>
            </label>

            <div style={{ position: 'relative' }}>
              <button
                type="button"
                className="btn btn-sm"
                onClick={() => setShowNotifications((s) => !s)}
                aria-label="Notifications"
              >
                Alerts ({notifications.length})
              </button>
              {showNotifications && (
                <div
                  className="panel"
                  style={{
                    position: 'absolute',
                    right: 0,
                    top: '115%',
                    width: 320,
                    zIndex: 50,
                  }}
                >
                  <div className="panel-header">
                    <span className="panel-title">Notifications</span>
                    <button
                      type="button"
                      className="btn btn-sm"
                      onClick={() => setShowNotifications(false)}
                    >
                      Close
                    </button>
                  </div>
                  {notifications.length === 0 ? (
                    <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                      No active alerts.
                    </span>
                  ) : (
                    notifications.map((n) => (
                      <div key={n.id} className="alert-box info">
                        <span>{n.message}</span>
                        <button
                          type="button"
                          className="btn btn-sm"
                          onClick={() => dismissNotification(n.id)}
                        >
                          Dismiss
                        </button>
                      </div>
                    ))
                  )}
                </div>
              )}
            </div>

            {mode === 'demo' ? (
              <button type="button" className="btn btn-sm" onClick={exitDemoMode}>
                Exit Demo Mode
              </button>
            ) : (
              <button type="button" className="btn btn-sm" onClick={enterDemoMode}>
                Demo Mode
              </button>
            )}

            {mode === 'live' && (
              <>
                {isAuthenticated && user ? (
                  <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                    <StatusBadge tone="ok">{user.displayName}</StatusBadge>
                    <button type="button" className="btn btn-sm" onClick={() => void logout()}>
                      Sign out
                    </button>
                  </div>
                ) : (
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    disabled={!oidcConfigured || authLoading}
                    onClick={() => void login()}
                    title={
                      oidcConfigured
                        ? 'Sign in with OIDC'
                        : 'Set VITE_OIDC_ISSUER, VITE_OIDC_CLIENT_ID, and VITE_OIDC_REDIRECT_URI'
                    }
                  >
                    {authLoading
                      ? 'Authenticating...'
                      : oidcConfigured
                        ? 'Sign in (OIDC)'
                        : 'OIDC Unconfigured'}
                  </button>
                )}
              </>
            )}
          </div>
        </header>

        {mode === 'demo' && (
          <div className="cc-demo-banner" role="status">
            <span>
              <strong>DEMO MODE</strong> — Displaying isolated synthetic reliability fixtures. Demo
              data is never mixed with authenticated customer environments.
            </span>
            <button type="button" className="btn btn-sm" onClick={exitDemoMode}>
              Return to Live Mode
            </button>
          </div>
        )}

        <main className="cc-content">
          {authError && (
            <div className="alert-box error" role="alert">
              <span>{authError}</span>
            </div>
          )}
          {dataError && (
            <div className="alert-box error" role="alert">
              <span>{dataError}</span>
            </div>
          )}
          {children}
        </main>
      </div>
    </div>
  );
}
