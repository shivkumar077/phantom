# PHANTOM Isolated Java + Maven Test Runner Image
# Runs untrusted customer Maven unit tests as fixed non-root UID/GID 10001
# with readOnlyRootFilesystem: true and bounded /workspace and /tmp mounts.

FROM eclipse-temurin:21-jdk-alpine

ARG RUNNER_UID=10001
ARG RUNNER_GID=10001
ARG MAVEN_VERSION=3.9.9

RUN apk add --no-cache maven \
    && addgroup -g ${RUNNER_GID} -S phantom \
    && adduser -u ${RUNNER_UID} -S -G phantom -H -s /sbin/nologin phantom \
    && mkdir -p /workspace /tmp \
    && chown -R ${RUNNER_UID}:${RUNNER_GID} /workspace /tmp

COPY phantom-maven-runner.sh /usr/local/bin/phantom-maven-runner.sh
RUN chmod 0555 /usr/local/bin/phantom-maven-runner.sh

WORKDIR /workspace

USER ${RUNNER_UID}:${RUNNER_GID}

ENTRYPOINT ["/usr/local/bin/phantom-maven-runner.sh"]
