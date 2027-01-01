#!/usr/bin/env bash
# Test one example, or the shared code, and check 95% line coverage for just that package.
#
#   scripts/test-example.sh 12        example 12 (matches the exNN_ prefix)
#   scripts/test-example.sh common    the shared code
#   scripts/test-example.sh labs      the labs modules (the Maven profile "labs")
#   scripts/test-example.sh 12 20     20 times in a row, stopping at the first failure
#
# Except for labs, Spotless and Checkstyle are skipped here (scripts/ci-local.sh runs them);
# Error Prone still runs.
set -euo pipefail
cd "$(dirname "$0")/.."
usage='usage: test-example.sh <NN|common|labs> [times]'
arg="${1:?$usage}"
times=${2:-1}
[[ $times =~ ^[1-9][0-9]{0,2}$ ]] || { echo "$usage" >&2; exit 2; }
# shellcheck source=/dev/null
source scripts/jdk25.sh

if [[ $arg == labs ]]; then
  grep -q '<id>labs</id>' pom.xml || { echo "pom.xml has no labs profile" >&2; exit 1; }
  for ((i = 1; i <= times; i++)); do ./mvnw -B -q -Plabs verify; done
  exit 0
fi

if [[ $arg == common ]]; then
  module=examples package=concurrency.common
else
  num=${arg#ex}
  [[ $num =~ ^[0-9]{1,2}$ ]] || { echo "$usage" >&2; exit 2; }
  printf -v num '%02d' "$((10#$num))"
  module='' package=''
  for dir in */src/main/java/concurrency/ex"${num}"_*/; do
    [[ -d $dir ]] || continue
    module=${dir%%/*}
    package=concurrency.$(basename "$dir")
    break
  done
  [[ -n $module ]] || { echo "no example matching '$arg'" >&2; exit 2; }
fi

for ((i = 1; i <= times; i++)); do
  [[ $times == 1 ]] || echo "run $i of $times"
  # A report left by an earlier run must never pass for this one.
  rm -rf "$module"/target/jacoco.exec "$module"/target/site/jacoco
  # -am builds the modules this one depends on; their tests are filtered out by -Dtest.
  ./mvnw -B -q verify -pl "$module" -am -Dspotless.check.skip=true -Dcheckstyle.skip=true \
    -Dcoverage.minimum=0 -Dtest="${package//.//}/**/*"

  report=$module/target/site/jacoco/jacoco.csv
  [[ -f $report ]] || { echo "no coverage report: did the tests of $package run?" >&2; exit 1; }
  # Columns: GROUP,PACKAGE,CLASS,...,LINE_MISSED ($8),LINE_COVERED ($9)
  awk -F, -v package="$package" '
    $2 == package || index($2, package ".") == 1 { missed += $8; covered += $9 }
    END {
      total = missed + covered
      if (total == 0) { printf "FAIL %s: no instrumented code found\n", package; exit 1 }
      ok = covered * 100 >= total * 95
      printf "%s %s: %d/%d lines = %.1f%% (target 95%%)\n", (ok ? "ok  " : "FAIL"), package,
        covered, total, 100 * covered / total
      exit !ok
    }' "$report"
done
