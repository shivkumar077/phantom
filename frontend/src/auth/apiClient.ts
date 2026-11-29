import { env } from '../config/env';
import { clearSession, getAccessToken } from './oidcClient';

export class ApiClientError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

export interface ApiRequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  tenantId?: string;
  body?: unknown;
  signal?: AbortSignal;
}

export async function apiRequest<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
  const token = getAccessToken();
  if (!token) {
    throw new ApiClientError(401, 'Authentication session is missing or expired.');
  }

  const headers: Record<string, string> = {
    Authorization: `Bearer ${token}`,
    Accept: 'application/json',
  };
  if (options.tenantId) {
    headers['X-Phantom-Tenant-Id'] = options.tenantId;
  }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }

  const response = await fetch(`${env.apiBaseUrl}${path}`, {
    method: options.method ?? 'GET',
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    signal: options.signal,
  });

  if (response.status === 401) {
    clearSession(true);
    throw new ApiClientError(401, 'Session expired or unauthorized.');
  }
  if (response.status === 403) {
    throw new ApiClientError(403, 'Insufficient permissions for the requested tenant or action.');
  }
  if (!response.ok) {
    throw new ApiClientError(response.status, `API request failed with status ${response.status}.`);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}
