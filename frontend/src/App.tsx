import { AppShell } from './components/shell/AppShell';
import { CommandCenterProvider, useCommandCenter } from './context/CommandCenterContext';
import { AuditSecurityView } from './views/AuditSecurityView';
import { BlastRadiusView } from './views/BlastRadiusView';
import { ConnectorsView } from './views/ConnectorsView';
import { DashboardView } from './views/DashboardView';
import { DependenciesView } from './views/DependenciesView';
import { DigitalTwinView } from './views/DigitalTwinView';
import { GovernanceView } from './views/GovernanceView';
import { SimulationsView } from './views/SimulationsView';

function ActiveView() {
  const { route } = useCommandCenter();

  switch (route) {
    case 'dashboard':
      return <DashboardView />;
    case 'twin':
      return <DigitalTwinView />;
    case 'dependencies':
      return <DependenciesView />;
    case 'blast-radius':
      return <BlastRadiusView />;
    case 'connectors':
      return <ConnectorsView />;
    case 'simulations':
      return <SimulationsView />;
    case 'experiments':
      return <GovernanceView section="experiments" />;
    case 'approvals':
      return <GovernanceView section="approvals" />;
    case 'policies':
      return <GovernanceView section="policies" />;
    case 'audit':
      return <AuditSecurityView />;
  }
}

export function App() {
  return (
    <CommandCenterProvider>
      <AppShell>
        <ActiveView />
      </AppShell>
    </CommandCenterProvider>
  );
}
