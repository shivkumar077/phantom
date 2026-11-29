# PHANTOM Deployment Readiness & Operations Reference

## 1. Production Configuration Reference

### Control Plane (`control-plane/phantom-api`)
- `SPRING_PROFILES_ACTIVE=prod`
- `SPRING_DATASOURCE_URL=jdbc:postgresql://<host>:5432/phantom?sslmode=verify-full`
- `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` (injected via secret manager, never committed)
- `PHANTOM_OIDC_ISSUER_URI=https://<idp-domain>/...`
- `PHANTOM_OIDC_JWK_SET_URI=https://<idp-domain>/.../jwks.json`
- `PHANTOM_GITHUB_APP_ID`, `PHANTOM_GITHUB_WEBHOOK_SECRET`, `PHANTOM_GITHUB_PRIVATE_KEY`

### Frontend (`frontend/`)
- `VITE_API_BASE_URL=https://api.phantom.example.com`
- `VITE_OIDC_ISSUER=https://<idp-domain>/...`
- `VITE_OIDC_CLIENT_ID=<spa-pkce-client-id>`
- `VITE_OIDC_AUDIENCE=phantom-api`
- `VITE_OIDC_REDIRECT_URI=https://app.phantom.example.com/`

## 2. Secret Management, TLS/mTLS & Certificate Rotation
- Store all DB credentials, GitHub App private keys, and Ed25519 manifest signing keys in KMS/Vault/AWS Secrets Manager.
- Terminate TLS 1.3 at the control-plane ingress and enforce mTLS client certificate verification for `/pcp/v1/**`.
- **Certificate Rotation**: Issue new connector keypair locally on customer side, call `POST /pcp/v1/certificates/renew`, verify `certificateFingerprint` update, then retire old certificate.

## 3. Database Backup, Migration & Rollback
- **Backup**: Automated PostgreSQL `pg_dump` / WAL archiving before every Flyway migration.
- **Migration**: Flyway (`V1`–`V11`) runs automatically on startup with `spring.jpa.hibernate.ddl-auto=validate`.
- **Rollback**: Restore pre-migration PostgreSQL snapshot (forward-only Flyway migrations; never edit applied migration SQL).

## 4. Health Checks & Operational Alerts
- **Health**: `GET /api/v1/health` and `GET /actuator/health/readiness`.
- **Correlation**: Every request propagates `X-Correlation-Id` into SLF4J MDC.
- **Critical Alerts**:
  - `CLEANUP_FAILED` / `QUARANTINED` experiment -> Operator must inspect `phantom-execution` namespace and delete orphaned `phantom-exp-*` Job.
  - Spike in `401`/`403` on `/api/v1/**` or `/pcp/v1/**` -> Investigate OIDC/mTLS expiry or unauthorized access attempt.
  - `Discovery` `PARTIAL` reconciliation -> Check customer connector `05-discovery-rbac.yaml` ClusterRole permissions.
