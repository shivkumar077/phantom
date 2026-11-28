# PHANTOM Java Runner Images

Minimal, non-root base image for isolated PHANTOM execution Pods.

- **Base:** `eclipse-temurin:21-jre-alpine`
- **User:** Fixed non-root UID/GID `10001:10001` (`phantom`)
- **Filesystem:** Designed for `readOnlyRootFilesystem: true` with bounded `emptyDir` mounts at `/workspace` and `/tmp`
- **Security:** No embedded credentials, no SSH, no Docker CLI/socket, no privilege escalation

Images must be referenced by immutable `@sha256:...` digest in `ExecutionRequest`.
