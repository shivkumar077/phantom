export const env = {
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL || '',
  oidcIssuer: import.meta.env.VITE_OIDC_ISSUER || '',
  oidcClientId: import.meta.env.VITE_OIDC_CLIENT_ID || '',
  oidcAudience: import.meta.env.VITE_OIDC_AUDIENCE || '',
  oidcRedirectUri: import.meta.env.VITE_OIDC_REDIRECT_URI || '',
  oidcScopes: import.meta.env.VITE_OIDC_SCOPES || 'openid profile email',
} as const;
