import { env } from '../config/env';

export interface OidcSession {
  accessToken: string;
  idToken?: string;
  expiresAtEpochSeconds: number;
}

interface OidcDiscoveryDocument {
  authorization_endpoint: string;
  token_endpoint: string;
  end_session_endpoint?: string;
}

const PKCE_STATE_KEY = 'phantom_oidc_pkce_state';
const PKCE_VERIFIER_KEY = 'phantom_oidc_pkce_verifier';

// Access tokens are kept strictly in memory (never in localStorage).
let activeSession: OidcSession | null = null;
let sessionExpiredListeners: Array<() => void> = [];

export function isOidcConfigured(): boolean {
  return Boolean(env.oidcIssuer && env.oidcClientId && env.oidcRedirectUri);
}

export function onSessionExpired(listener: () => void): () => void {
  sessionExpiredListeners.push(listener);
  return () => {
    sessionExpiredListeners = sessionExpiredListeners.filter((item) => item !== listener);
  };
}

export function clearSession(notifyExpired = false): void {
  activeSession = null;
  if (notifyExpired) {
    sessionExpiredListeners.forEach((listener) => listener());
  }
}

export function getAccessToken(): string | null {
  if (!activeSession) {
    return null;
  }
  const nowSeconds = Math.floor(Date.now() / 1000);
  if (activeSession.expiresAtEpochSeconds <= nowSeconds + 15) {
    clearSession(true);
    return null;
  }
  return activeSession.accessToken;
}

export async function startLogin(): Promise<void> {
  if (!isOidcConfigured()) {
    throw new Error(
      'OIDC is not configured. Set VITE_OIDC_ISSUER, VITE_OIDC_CLIENT_ID, and VITE_OIDC_REDIRECT_URI.',
    );
  }
  const discovery = await fetchDiscoveryDocument();
  const state = generateRandomUrlSafeString(32);
  const codeVerifier = generateRandomUrlSafeString(64);
  const codeChallenge = await computePkceS256Challenge(codeVerifier);

  sessionStorage.setItem(PKCE_STATE_KEY, state);
  sessionStorage.setItem(PKCE_VERIFIER_KEY, codeVerifier);

  const params = new URLSearchParams({
    response_type: 'code',
    client_id: env.oidcClientId,
    redirect_uri: env.oidcRedirectUri,
    scope: env.oidcScopes,
    state,
    code_challenge: codeChallenge,
    code_challenge_method: 'S256',
  });
  if (env.oidcAudience) {
    params.set('audience', env.oidcAudience);
  }

  window.location.assign(`${discovery.authorization_endpoint}?${params.toString()}`);
}

export async function handleRedirectCallback(searchParams: URLSearchParams): Promise<OidcSession> {
  if (!isOidcConfigured()) {
    throw new Error('OIDC is not configured.');
  }
  const error = searchParams.get('error');
  if (error) {
    throw new Error(`OIDC authentication failed: ${error}`);
  }
  const code = searchParams.get('code');
  const state = searchParams.get('state');
  const expectedState = sessionStorage.getItem(PKCE_STATE_KEY);
  const codeVerifier = sessionStorage.getItem(PKCE_VERIFIER_KEY);

  sessionStorage.removeItem(PKCE_STATE_KEY);
  sessionStorage.removeItem(PKCE_VERIFIER_KEY);

  if (!code || !state || !expectedState || state !== expectedState || !codeVerifier) {
    throw new Error('Invalid OIDC callback state or missing PKCE verifier.');
  }

  const discovery = await fetchDiscoveryDocument();
  const body = new URLSearchParams({
    grant_type: 'authorization_code',
    client_id: env.oidcClientId,
    code,
    redirect_uri: env.oidcRedirectUri,
    code_verifier: codeVerifier,
  });

  const response = await fetch(discovery.token_endpoint, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  });

  if (!response.ok) {
    throw new Error(`OIDC token exchange failed with status ${response.status}.`);
  }

  const payload = (await response.json()) as {
    access_token?: string;
    id_token?: string;
    expires_in?: number;
  };
  if (!payload.access_token) {
    throw new Error('OIDC token response did not include an access_token.');
  }

  const expiresIn = typeof payload.expires_in === 'number' ? payload.expires_in : 300;
  activeSession = {
    accessToken: payload.access_token,
    idToken: payload.id_token,
    expiresAtEpochSeconds: Math.floor(Date.now() / 1000) + expiresIn,
  };
  return activeSession;
}

export async function logout(): Promise<void> {
  const idToken = activeSession?.idToken;
  clearSession(false);
  if (!isOidcConfigured()) {
    return;
  }
  try {
    const discovery = await fetchDiscoveryDocument();
    if (discovery.end_session_endpoint) {
      const params = new URLSearchParams({
        post_logout_redirect_uri: env.oidcRedirectUri,
      });
      if (idToken) {
        params.set('id_token_hint', idToken);
      }
      window.location.assign(`${discovery.end_session_endpoint}?${params.toString()}`);
    }
  } catch {
    // Local in-memory session is already cleared even if discovery fails.
  }
}

async function fetchDiscoveryDocument(): Promise<OidcDiscoveryDocument> {
  const issuer = env.oidcIssuer.replace(/\/+$/, '');
  const response = await fetch(`${issuer}/.well-known/openid-configuration`);
  if (!response.ok) {
    throw new Error(`Failed to fetch OIDC discovery metadata (${response.status}).`);
  }
  return (await response.json()) as OidcDiscoveryDocument;
}

function generateRandomUrlSafeString(byteLength: number): string {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return base64UrlEncode(bytes);
}

async function computePkceS256Challenge(verifier: string): Promise<string> {
  const encoded = new TextEncoder().encode(verifier);
  const digest = await crypto.subtle.digest('SHA-256', encoded);
  return base64UrlEncode(new Uint8Array(digest));
}

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
