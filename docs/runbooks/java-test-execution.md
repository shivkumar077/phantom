# PHANTOM Java Test Execution Runbook

## Running Tests Locally

```bash
# Trusted checkout helper tests
.\mvnw.cmd -f execution/checkout-helper/pom.xml test

# Runner manager + Surefire parser tests
.\mvnw.cmd -f execution/runner-manager/pom.xml test

# Control-plane + Check Run loop tests
.\mvnw.cmd test
```

## Known Limitations & Verification Scope

- **Runner Image (`execution/java-runner-images/Dockerfile`):** Pins Apache Maven `3.9.9` with SHA-512 checksum verification; actual `docker build` and container execution were not run locally because Docker Desktop daemon is not running.
- **Live Kubernetes & GitHub:** Real Kubernetes Job execution (`kubectl`) and live GitHub Check Run API calls (`PHANTOM_GITHUB_APP_ID`, `PHANTOM_GITHUB_PRIVATE_KEY_PEM`) require external cluster/App setup and were verified via mocks and static manifest tests.
- **Workspace Handoff:** In Kubernetes, staging the checked-out workspace from `checkout-helper` into the `readOnlyRootFilesystem` runner Pod requires a customer-controlled ephemeral volume/transfer mechanism (e.g., initContainer or CSI ephemeral volume) rather than cloud storage or Secrets.
- Gradle and non-Java languages are deferred to future milestones.
