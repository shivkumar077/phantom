# PHANTOM Isolated Java + Maven Test Runner Image
# Runs untrusted customer Maven unit tests as fixed non-root UID/GID 10001
# with readOnlyRootFilesystem: true and bounded /workspace and /tmp mounts.

FROM eclipse-temurin:21-jdk-alpine

ARG RUNNER_UID=10001
ARG RUNNER_GID=10001
ARG MAVEN_VERSION=3.9.9
ARG MAVEN_SHA512=a555254d6b53d267965a3404ecb14857528144201c5870bf0c415e4532b90c82e52b2b105a1f3f1d0b5a4b4f903e2d3f832b7137b1d3560b47c677f206f2b4b5

RUN apk add --no-cache curl tar \
    && mkdir -p /opt/maven \
    && curl -fsSL "https://archive.apache.org/dist/maven/maven-3/${MAVEN_VERSION}/binaries/apache-maven-${MAVEN_VERSION}-bin.tar.gz" -o /tmp/maven.tar.gz \
    && echo "${MAVEN_SHA512}  /tmp/maven.tar.gz" | sha512sum -c - \
    && tar -xzf /tmp/maven.tar.gz -C /opt/maven --strip-components=1 \
    && rm -f /tmp/maven.tar.gz \
    && ln -s /opt/maven/bin/mvn /usr/local/bin/mvn \
    && addgroup -g ${RUNNER_GID} -S phantom \
    && adduser -u ${RUNNER_UID} -S -G phantom -H -s /sbin/nologin phantom \
    && mkdir -p /workspace /tmp \
    && chown -R ${RUNNER_UID}:${RUNNER_GID} /workspace /tmp

COPY phantom-maven-runner.sh /usr/local/bin/phantom-maven-runner.sh
RUN chmod 0555 /usr/local/bin/phantom-maven-runner.sh

WORKDIR /workspace

USER ${RUNNER_UID}:${RUNNER_GID}

ENTRYPOINT ["/usr/local/bin/phantom-maven-runner.sh"]
