#!/usr/bin/env bash
# Run exactly what the CI workflow (.github/workflows/ci.yml) runs, so a clean run here means clean
# CI jobs. Keep the two in step. CI uses Temurin 25; CodeQL and dependency review run only on GitHub.
set -euo pipefail
cd "$(dirname "$0")/.."
# shellcheck source=/dev/null
source scripts/jdk25.sh
if command -v shellcheck > /dev/null; then
  shellcheck scripts/*.sh
else
  echo "NOT RUN: shellcheck is not installed (CI's Scripts job runs it)" >&2
fi
# clean: CI starts without target/, and old coverage data or classes must not count here.
./mvnw -q clean verify
scripts/check-coverage-reports.sh
