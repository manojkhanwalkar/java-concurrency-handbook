#!/usr/bin/env bash
# Run what the CI workflow (.github/workflows/ci.yml) runs, so a clean run here means clean CI jobs.
# Keep the two in step. CI uses Temurin 25; CodeQL and dependency review run only on GitHub.
#
#   scripts/ci-local.sh                  what a pull request would run: selected by the diff against
#                                        origin/main (or $CI_BASE), uncommitted files included
#   scripts/ci-local.sh all              everything, as on main and nightly
#   scripts/ci-local.sh 12 common ...    the style gates and just these units
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ $# -gt 0 ]]; then
  units=$*
else
  units=$(python3 scripts/select_tests.py --worktree --base "${CI_BASE:-origin/main}" --format args)
fi
echo "selected: $units" >&2

if command -v shellcheck > /dev/null; then
  shellcheck scripts/*.sh
else
  echo "NOT RUN: shellcheck is not installed (CI's Scripts job runs it)" >&2
fi
python3 -B -m unittest discover -q -s scripts/tests
[[ $units != none ]] || exit 0

# shellcheck source=/dev/null
source scripts/jdk25.sh
# clean: CI starts without target/, and old coverage data or classes must not count here.
if [[ $units == all || $units == "all labs" ]]; then
  ./mvnw -q clean verify
  scripts/check-coverage-reports.sh
  [[ $units == all ]] || scripts/test-example.sh labs
else
  # Style gates: Spotless, Checkstyle and Error Prone on all code, no tests.
  ./mvnw -q clean verify -DskipTests -Djacoco.skip=true
  # shellcheck disable=SC2086 # one word per unit
  for unit in $units; do
    scripts/test-example.sh "$unit"
  done
fi
