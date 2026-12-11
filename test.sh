#!/usr/bin/env bash
# JVM test harness: pure-Java classes only (no Android deps, no SDK needed).
# Needs JDK 21 via JAVA_HOME or on PATH. Full run takes a few minutes
# (generation/grading sweeps).
set -euo pipefail
cd "$(dirname "$0")"

if [ -n "${JAVA_HOME:-}" ]; then
    if [ ! -x "$JAVA_HOME/bin/javac" ]; then
        echo "error: JAVA_HOME=$JAVA_HOME has no bin/javac. Point JAVA_HOME at a JDK 21 install." >&2
        exit 1
    fi
    export PATH="$JAVA_HOME/bin:$PATH"
fi
for tool in java javac; do
    command -v "$tool" >/dev/null 2>&1 || {
        echo "error: $tool not found. Install JDK 21 and set JAVA_HOME or put it on PATH." >&2
        exit 1
    }
done

rm -rf build/test-classes && mkdir -p build/test-classes
# Pure-Java classes only: skip every src file importing android.*
# shellcheck disable=SC2046
javac -d build/test-classes \
    $(for f in $(find src -name '*.java' | sort); do grep -L '^import android' "$f"; done) \
    test/TestHarness.java
java -cp build/test-classes TestHarness
