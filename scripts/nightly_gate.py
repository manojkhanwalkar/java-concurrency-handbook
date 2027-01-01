#!/usr/bin/env python3
"""Should the nightly run tonight? Only if code changed since it last passed.

Usage: nightly_gate.py --workflow FILE.yml --marker "JOB NAME"

Only a scheduled run is ever skipped; any other event (a manual run) runs. A scheduled run compares
HEAD with the commit of the newest successful run on main whose marker job passed (a night that only
skipped does not count). Documentation is not code (select_tests.is_docs). No such run, or any lookup
error, means run. Writes run=true|false to $GITHUB_OUTPUT and the reason to $GITHUB_STEP_SUMMARY.
"""
import argparse
import json
import os
import subprocess
import sys

from select_tests import is_docs


def command(args):
    return subprocess.run(args, capture_output=True, text=True, check=True, timeout=60).stdout


def last_passed(repo, workflow, marker, current, sh):
    """Head SHA of the newest earlier run whose marker job passed, or None."""
    runs = json.loads(sh(["gh", "api", f"repos/{repo}/actions/workflows/{workflow}/runs"
                          "?branch=main&status=success&per_page=100"]))["workflow_runs"]
    for run in runs:
        if str(run["id"]) == current or run["conclusion"] != "success":
            continue
        jobs = json.loads(sh(["gh", "api", f"repos/{repo}/actions/runs/{run['id']}/jobs"
                              "?per_page=100"]))["jobs"]
        if any(j["name"] == marker and j["conclusion"] == "success" for j in jobs):
            return run["head_sha"]
    return None


def decide(event, repo, workflow, marker, current, sh=command):
    """Return (run, reason)."""
    if event != "schedule":
        return True, f"started by {event}, not by the schedule"
    try:
        sha = last_passed(repo, workflow, marker, current, sh)
        if sha is None:
            return True, "no earlier successful run"
        changed = sh(["git", "diff", "--no-renames", "-z", "--name-only", sha, "HEAD"]).split("\0")
    except (OSError, subprocess.SubprocessError, ValueError, KeyError) as e:
        return True, f"could not compare with the last run ({type(e).__name__}), so running"
    hits = [f for f in changed if f and not is_docs(f)]
    if hits:
        more = f" and {len(hits) - 5} more" if len(hits) > 5 else ""
        return True, f"changed since {sha[:7]}: {', '.join(hits[:5])}{more}"
    return False, f"no code change since {sha[:7]}, the last commit that passed"


def main(argv=None):
    """Decide from the GitHub Actions environment and write the result; always exits 0."""
    ap = argparse.ArgumentParser()
    ap.add_argument("--workflow", required=True)
    ap.add_argument("--marker", required=True)
    a = ap.parse_args(argv)
    env = os.environ
    run, reason = decide(env.get("GITHUB_EVENT_NAME", ""), env.get("GITHUB_REPOSITORY", ""),
                         a.workflow, a.marker, env.get("GITHUB_RUN_ID", ""))
    line = f"**{'Running' if run else 'Skipped'}:** {reason}"
    print(line)
    for name, value in (("GITHUB_OUTPUT", f"run={str(run).lower()}"), ("GITHUB_STEP_SUMMARY", line)):
        if env.get(name):
            with open(env[name], "a", encoding="utf-8") as f:
                f.write(value + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
