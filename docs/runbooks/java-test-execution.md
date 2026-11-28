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

## Known Limitations

- Live GitHub Check Run updates require `PHANTOM_GITHUB_APP_ID` and `PHANTOM_GITHUB_PRIVATE_KEY_PEM`.
- In Kubernetes, staging the checked-out workspace from `checkout-helper` into the `readOnlyRootFilesystem` runner Pod requires a customer-controlled ephemeral volume/transfer mechanism (e.g., initContainer or CSI ephemeral volume) rather than cloud storage or Secrets.
- Gradle and non-Java languages are deferred to future milestones.
