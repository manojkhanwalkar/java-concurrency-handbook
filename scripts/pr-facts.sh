#!/usr/bin/env bash
# Measured facts for a PR's findings table, so nobody copies numbers from a hand-back.
# Usage: scripts/pr-facts.sh <pr-number> [worktree]
# Prints changed lines, the @Test count under every module's src/test/java and the CI check summary.
# Exit: 2 when no test folder exists (a wrong folder is not "0 tests"), otherwise not 0 when a gh
# call fails or takes over 60 s.
set -euo pipefail
pr=${1:?pr number}; wt=${2:-.}
shopt -s nullglob
dirs=("$wt"/*/src/test/java)
[[ ${#dirs[@]} -gt 0 ]] || { echo "no */src/test/java under $wt: pass [worktree]" >&2; exit 2; }
# The count below comes from the local folder, so that folder must hold the PR's head.
head=$(timeout 60 gh pr view "$pr" --json headRefOid -q .headRefOid)
local_head=$(git -C "$wt" rev-parse HEAD)
[[ $local_head == "$head" ]] ||
  { echo "$wt is at ${local_head:0:7}, not the PR head ${head:0:7}" >&2; exit 1; }
changed=$(git -C "$wt" status --porcelain -- ':(glob)*/src/test/java/**')
[[ -z $changed ]] || { echo "$wt has uncommitted test changes" >&2; exit 1; }
timeout 60 gh pr view "$pr" --json additions,deletions,mergeStateStatus,headRefOid \
  -q '"changed lines: \(.additions + .deletions) (+\(.additions) -\(.deletions)); state: \(.mergeStateStatus); head: \(.headRefOid[0:7])"'
# grep exits 1 when nothing matches: that is a count of 0, not an error.
tests=$({ grep -rEh '^\s*@(Test|ParameterizedTest|RepeatedTest|TestFactory)\b' "${dirs[@]}" || [ $? -eq 1 ]; } | wc -l)
echo "@Test methods: $tests"
timeout 60 gh pr checks "$pr" --json name,bucket -q '.[] | "\(.bucket)\t\(.name)"' | sort | uniq -c
