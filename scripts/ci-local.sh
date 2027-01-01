#!/usr/bin/env bash
# Run exactly what the CI workflow (.github/workflows/ci.yml) runs, so a clean run here means clean
# CI jobs. Keep the two in step. CI uses Temurin 25; CodeQL and dependency review run only on GitHub.
set -euo pipefail
cd "$(dirname "$0")/.."
if command -v shellcheck > /dev/null; then
  shellcheck scripts/*.sh
else
  echo "NOT RUN: shellcheck is not installed (CI's Scripts job runs it)" >&2
fi
./mvnw -q verify
scripts/check-coverage-reports.sh
