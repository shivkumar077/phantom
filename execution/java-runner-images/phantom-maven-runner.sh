#!/bin/sh
set -eu

# Fixed entrypoint for PHANTOM JAVA_UNIT_TEST execution.
# /workspace is mounted read-only; Maven writes build outputs and caches to /tmp.
if [ ! -f /workspace/pom.xml ]; then
  echo "PHANTOM_ERROR: pom.xml not found in /workspace" >&2
  exit 2
fi

export HOME=/tmp
exec mvn -B -ntp -Duser.home=/tmp -Dmaven.repo.local=/tmp/.m2 -Dproject.build.directory=/tmp/target test
