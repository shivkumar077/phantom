import '@testing-library/jest-dom/vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { App } from '../App';
import { apiRequest, ApiClientError } from '../auth/apiClient';
import * as oidcClient from '../auth/oidcClient';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('PHANTOM Enterprise Reliability Command Center', () => {
  it('shows explicit unconfigured OIDC state in live mode without faking login', () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('offline')));
    render(<App />);
    expect(screen.getByText(/Control Plane Authentication Required/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /OIDC Unconfigured/i })).toBeDisabled();
    expect(
      screen.queryByText(/Displaying isolated synthetic reliability fixtures/i),
    ).not.toBeInTheDocument();
  });

  it('supports isolated Demo Mode, navigation across all screens, Digital Twin, Simulations, and Governance', () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('offline')));
    render(<App />);

    // Enter Demo Mode
    fireEvent.click(screen.getByRole('button', { name: /Launch Demo Mode/i }));
    expect(
      screen.getByText(/Displaying isolated synthetic reliability fixtures/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/Infrastructure Resource Distribution/i)).toBeInTheDocument();

    // Digital Twin Explorer: graph, search, node selection
    fireEvent.click(screen.getByRole('button', { name: /^Digital Twin$/ }));
    expect(screen.getByRole('img', { name: /Digital Twin Topology Graph/i })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Select node payments-ledger-pg/i }));
    expect(screen.getByText(/aws:\/\/rds\/payments-ledger-pg/i)).toBeInTheDocument();

    // Dependencies & SPOF
    fireEvent.click(screen.getByRole('button', { name: /Dependencies/i }));
    expect(screen.getByText(/structural graph heuristics/i)).toBeInTheDocument();
    expect(screen.getByText(/Structural Single Points of Failure/i)).toBeInTheDocument();

    // Blast Radius
    fireEvent.click(screen.getByRole('button', { name: /Blast Radius/i }));
    expect(screen.getByText(/Impacted Resources & Dependency Paths/i)).toBeInTheDocument();

    // Connectors (never exposes secrets)
    fireEvent.click(screen.getByRole('button', { name: /Connectors/i }));
    expect(screen.getByText(/k8s-staging-us-east-connector/i)).toBeInTheDocument();

    // Simulations: create & simulate non-destructively
    fireEvent.click(screen.getByRole('button', { name: /^Simulations$/ }));
    expect(screen.getAllByText(/SIMULATION_ONLY/i).length).toBeGreaterThan(0);
    fireEvent.change(screen.getByLabelText(/Scenario name/i), { target: { value: 'cache-loss' } });
    fireEvent.click(screen.getByRole('button', { name: /Create Scenario/i }));
    expect(screen.getByText('cache-loss')).toBeInTheDocument();

    // Experiments & Approvals (GOVERNANCE_ONLY, no execute-chaos action)
    fireEvent.click(screen.getByRole('button', { name: /^Experiments$/ }));
    expect(screen.getAllByText(/GOVERNANCE_ONLY/i).length).toBeGreaterThan(0);
    expect(screen.queryByRole('button', { name: /Execute Chaos/i })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /^Approvals$/ }));
    fireEvent.click(screen.getByRole('button', { name: /^Approve$/i }));
    expect(screen.getAllByText('APPROVED').length).toBeGreaterThan(0);

    // Safety Policies
    fireEvent.click(screen.getByRole('button', { name: /^Safety Policies$/ }));
    expect(screen.getByText(/Prohibit Production/i)).toBeInTheDocument();

    // Audit & Security
    fireEvent.click(screen.getByRole('button', { name: /^Audit & Security$/ }));
    expect(screen.getAllByText(/HUMAN_OIDC/i).length).toBeGreaterThan(0);

    // Exit Demo Mode restores live isolation
    fireEvent.click(screen.getByRole('button', { name: /Exit Demo Mode/i }));
    expect(screen.queryByText(/k8s-staging-us-east-connector/i)).not.toBeInTheDocument();
  });

  it('handles 401 session expiry and 403 forbidden errors in apiRequest', async () => {
    vi.spyOn(oidcClient, 'getAccessToken').mockReturnValue('mock-token');
    const clearSpy = vi.spyOn(oidcClient, 'clearSession');

    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValueOnce(new Response(null, { status: 401 })),
    );
    await expect(apiRequest('/api/v1/me')).rejects.toThrow(ApiClientError);
    expect(clearSpy).toHaveBeenCalledWith(true);

    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValueOnce(new Response(null, { status: 403 })),
    );
    await expect(apiRequest('/api/v1/safety-policy', { tenantId: 't-1' })).rejects.toMatchObject({
      status: 403,
    });
  });
});
