# PHANTOM Isolated Java Runner Image (Foundation)
# Runs untrusted future workloads as a fixed non-root user with a read-only root filesystem.
# No credentials, Docker sockets, or privileged binaries are included.

FROM eclipse-temurin:21-jre-alpine

ARG RUNNER_UID=10001
ARG RUNNER_GID=10001

RUN addgroup -g ${RUNNER_GID} -S phantom \
    && adduser -u ${RUNNER_UID} -S -G phantom -H -s /sbin/nologin phantom \
    && mkdir -p /workspace /tmp \
    && chown -R ${RUNNER_UID}:${RUNNER_GID} /workspace /tmp

WORKDIR /workspace

USER ${RUNNER_UID}:${RUNNER_GID}

# Fixed foundation entrypoint; actual build/test harness is deferred to later milestones.
ENTRYPOINT ["/bin/sh", "-c", "echo 'PHANTOM isolated runner foundation ready'; exit 0"]
