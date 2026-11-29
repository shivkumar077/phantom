import { expect, test } from '@playwright/test';

test.describe('PHANTOM Command Center Browser E2E', () => {
  test('enforces unconfigured OIDC fail-closed state and verifies Demo Mode screens with zero localStorage tokens', async ({
    page,
  }) => {
    await page.goto('/');

    // Live mode without OIDC config fails closed and never stores tokens in localStorage
    await expect(page.getByText('Control Plane Authentication Required')).toBeVisible();
    await expect(page.getByRole('button', { name: 'OIDC Unconfigured' })).toBeDisabled();
    const localStorageKeys = await page.evaluate(() => Object.keys(window.localStorage));
    expect(localStorageKeys).toEqual([]);

    // Enter isolated Demo Mode and capture screenshots of major screens
    await page.getByRole('button', { name: 'Launch Demo Mode' }).click();
    await expect(page.getByText('Displaying isolated synthetic reliability fixtures')).toBeVisible();
    await page.screenshot({ path: 'test-results/dashboard.png', fullPage: true });

    await page.getByRole('button', { name: 'Digital Twin', exact: true }).click();
    await expect(page.getByRole('img', { name: 'Digital Twin Topology Graph' })).toBeVisible();
    await page.screenshot({ path: 'test-results/digital-twin.png', fullPage: true });

    await page.getByRole('button', { name: 'Dependencies', exact: true }).click();
    await expect(page.getByText('Structural Single Points of Failure')).toBeVisible();

    await page.getByRole('button', { name: 'Blast Radius', exact: true }).click();
    await expect(page.getByText('Impacted Resources & Dependency Paths')).toBeVisible();

    await page.getByRole('button', { name: 'Simulations', exact: true }).click();
    await expect(page.getByText('SIMULATION_ONLY').first()).toBeVisible();
    await page.screenshot({ path: 'test-results/simulations.png', fullPage: true });

    await page.getByRole('button', { name: 'Experiments', exact: true }).click();
    await expect(page.getByText('GOVERNANCE_ONLY').first()).toBeVisible();
    await page.screenshot({ path: 'test-results/governance.png', fullPage: true });

    await page.getByRole('button', { name: 'Connectors', exact: true }).click();
    await expect(page.getByText('k8s-staging-us-east-connector')).toBeVisible();

    await page.getByRole('button', { name: 'Audit & Security', exact: true }).click();
    await expect(page.getByText('HUMAN_OIDC').first()).toBeVisible();
  });
});
