#!/usr/bin/env python3
"""Decide which tests a change needs. The examples are independent of each other.

A change inside one example affects that example (and any that names its package). A change to a
common class affects the common tests plus the examples that mention it, directly or through another
common class. Documentation affects nothing. Anything not recognised runs everything, and so does a
change to an example that shared (root package) code names. Only names written in the source are
seen, so a root-package test such as RunAll's must use stand-in demos, not find the real ones.

The labs modules are one unit of their own, "labs": a labs source changed, a labs source names an
affected class or example, or a full selection where the root pom or a labs file changed.

Usage:
  select_tests.py [--base REF] [--worktree] [--all] [--root DIR] [--format args|github|json] [FILE ...]

With no FILE, the changed files are `git diff REF...HEAD` (default REF: origin/main). --worktree
also counts uncommitted and untracked files. Format args prints "all", "none" or the units for
scripts/test-example.sh ("all labs" when both are needed); format github prints the lines for $GITHUB_OUTPUT.
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

# <module>/src/<main|test>/java/concurrency/<rest>
SOURCE = re.compile(r"[^/]+/src/(?:main|test)/java/concurrency/(.+\.java)$")
EXAMPLE = re.compile(r"(ex(\d\d)_[a-z0-9_]+)/")
LABS = re.compile(r"labs-[^/]+/src/")
LABS_UNIT = {"name": "labs", "arg": "labs"}
IDENT = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
PACKAGE_USE = re.compile(r"concurrency\.(ex\d\d_[a-z0-9_]+)")
# Files that cannot change what the Maven build does. Other workflows never run in PR CI.
NO_BUILD = (".gitignore", ".github/", "scripts/tests/", "scripts/nightly_gate.py",
            "scripts/pr-facts.sh", "scripts/wait-ci.sh")
CI_WORKFLOW = ".github/workflows/ci.yml"


def is_docs(path):
    if path in ("LICENSE", ".github/CODEOWNERS") or path.startswith("docs/"):
        return True
    return path.endswith(".md") and "/src/" not in path


def sources(root, sub):
    """Java files (main and test) under concurrency/<sub> in every module."""
    return [p for kind in ("main", "test")
            for p in root.glob(f"*/src/{kind}/java/concurrency/{sub}")]


def examples(root):
    """Map each example package to its number."""
    found = {}
    for p in sources(root, "ex*"):
        m = EXAMPLE.match(p.name + "/")
        if p.relative_to(root).parts[0].startswith("labs-"):
            continue
        if p.is_dir() and m and any(p.rglob("*.java")):
            found[m.group(1)] = m.group(2)
    return found


def text(paths):
    return "".join(p.read_text(encoding="utf-8", errors="replace") for p in paths)


def words(paths):
    return set(IDENT.findall(text(paths)))


def affected_common(changed, root):
    """Changed common classes plus every common class that (transitively) uses one."""
    classes = {}
    for p in sources(root, "common/**/*.java"):
        if p.name != "package-info.java":
            classes.setdefault(p.stem, []).append(p)
    uses = {name: words(paths) - {name} for name, paths in classes.items()}
    affected = set(changed)
    while True:
        more = {name for name, used in uses.items() if name not in affected and used & affected}
        if not more:
            return affected
        affected |= more


def everything(reason, labs=False):
    return {"full": True, "units": [LABS_UNIT] if labs else [], "reason": reason}


def select(files, root):
    files = [f for f in files if f]
    sel = select_units(files, root)
    # The full build has no labs profile, so a change that can break the labs adds their own unit.
    if sel["full"] and any(root.glob("labs-*/pom.xml")) and any(
            f == "pom.xml" or (f.startswith("labs-") and not is_docs(f)) for f in files):
        sel["units"] = [LABS_UNIT]
    return sel


def select_units(files, root):
    """Apply the module's selection rules to the changed files; select() finishes the labs case."""
    found = examples(root)
    changed, common, run_common, labs = set(), set(), False, False
    for f in files:
        if is_docs(f):
            continue
        if f != CI_WORKFLOW and f.startswith(NO_BUILD):
            continue
        if LABS.match(f):
            labs = True
            continue
        m = SOURCE.match(f)
        if not m:
            return everything(f"build, CI or unknown file changed: {f}")
        rest = m.group(1)
        example = EXAMPLE.match(rest)
        if example:
            if example.group(1) not in found:
                return everything(f"an example was removed: {f}")
            changed.add(example.group(1))
        elif rest.startswith("common/"):
            run_common = True
            common.add(Path(rest).stem)
        else:
            return everything(f"shared source changed: {f}")
    hit, shared = set(), words(sources(root, "*.java"))
    in_labs = words(root.glob("labs-*/src/**/*.java"))
    if common:
        hit = affected_common(common - {"package-info"}, root)
        if shared & hit:
            return everything("a changed common class is used by shared code",
                              labs or bool(in_labs & hit))
        changed |= {ex for ex in found if words(sources(root, f"{ex}/**/*.java")) & hit}
    # Examples should not import each other; if one does, test it with the one it uses.
    uses = {ex: set(PACKAGE_USE.findall(text(sources(root, f"{ex}/**/*.java")))) - {ex}
            for ex in found}
    while True:
        more = {ex for ex, used in uses.items() if ex not in changed and used & changed}
        if not more:
            break
        changed |= more
    labs = labs or bool(in_labs & (hit | changed))
    if shared & changed:
        return everything("a changed example is named by shared code", labs)
    units = [{"name": "common", "arg": "common"}] if run_common else []
    units += [{"name": ex, "arg": found[ex]} for ex in sorted(changed)]
    if labs:
        units.append(LABS_UNIT)
    return {"full": False, "units": units, "reason": "selected by changed files"}


def changed_files(root, base, worktree):
    def git(*args):
        return subprocess.run(["git", "-C", str(root), *args], capture_output=True, text=True,
                              check=True).stdout

    # -z: unusual names are not quoted. --no-renames: a moved file lists both paths.
    diff = ["diff", "--no-renames", "-z", "--name-only"]
    if not worktree:
        return git(*diff, f"{base}...HEAD").split("\0")
    start = git("merge-base", base, "HEAD").strip()
    return (git(*diff, start) + git("ls-files", "--others", "--exclude-standard", "-z")).split("\0")


def render(sel, fmt):
    if fmt == "args":
        if sel["full"]:
            return " ".join(["all"] + [u["arg"] for u in sel["units"]])
        return " ".join(u["arg"] for u in sel["units"]) or "none"
    if fmt == "github":
        return "\n".join([
            f"full={str(sel['full']).lower()}",
            f"has_units={str(bool(sel['units'])).lower()}",
            "matrix=" + json.dumps({"include": sel["units"]}),
        ])
    return json.dumps(sel, indent=2)


def main(argv=None):
    """Print the selection for the command line, and its reason on stderr."""
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="origin/main")
    ap.add_argument("--worktree", action="store_true")
    ap.add_argument("--all", action="store_true")
    ap.add_argument("--root", default=".")
    ap.add_argument("--format", choices=["args", "github", "json"], default="json")
    ap.add_argument("files", nargs="*")
    a = ap.parse_args(argv)
    root = Path(a.root)
    if a.all:
        sel = everything("asked for everything")
    else:
        sel = select(a.files or changed_files(root, a.base, a.worktree), root)
    print(sel["reason"], file=sys.stderr)
    print(render(sel, a.format))
    return 0


if __name__ == "__main__":
    sys.exit(main())
