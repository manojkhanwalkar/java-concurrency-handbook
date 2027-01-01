#!/usr/bin/env bash
# JaCoCo skips its coverage gate for a module whose tests never ran, so a module with sources and no
# tests would pass. Run this after `./mvnw verify`: every module with Java sources needs a report.
set -euo pipefail
cd "$(dirname "$0")/.."
status=0
for module in */; do
  module=${module%/}
  [[ -f $module/pom.xml && -d $module/src/main/java ]] || continue
  # package-info.java holds no code to cover.
  [[ -n $(find "$module/src/main/java" -name '*.java' ! -name package-info.java -print -quit) ]] || continue
  if [[ ! -f $module/target/site/jacoco/jacoco.csv ]]; then
    echo "$module has sources but no coverage report: did its tests run?" >&2
    status=1
  fi
done
exit "$status"
