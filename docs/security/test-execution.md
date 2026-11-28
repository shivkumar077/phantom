# PHANTOM Isolated Test Execution Security

- **Untrusted Runner Sandbox:** `execution/java-runner-images/Dockerfile` runs as non-root UID/GID `10001` with a fixed entrypoint (`/usr/local/bin/phantom-maven-runner.sh`). Customer `pom.xml`, Maven wrapper, and tests execute strictly inside this sandbox.
- **XXE-Safe Result Parsing (`MavenSurefireResultParser`):** Disables `DOCTYPE`, external general/parameter entities, and XInclude when parsing `target/surefire-reports/TEST-*.xml`. Missing or malformed reports always result in `FAILED` (never falsely `COMPLETED`).
- **Bounded & Sanitized Summaries (`ResultSanitizer`):** Redacts token/PEM patterns and truncates summaries to 512 characters. Raw Surefire XML and full build logs are not uploaded to PHANTOM cloud.
- **Known Limitation:** `ResultSanitizer` is a defense-in-depth filter and does not guarantee perfect sanitization of arbitrary untrusted output.
