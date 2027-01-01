"""Tests for select_tests.py and nightly_gate.py: python3 -m unittest discover scripts/tests"""
import contextlib
import io
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import nightly_gate  # noqa: E402
import select_tests  # noqa: E402

TREE = {
    "examples/src/main/java/concurrency/RunAll.java": "class RunAll { Shared s; }",
    "examples/src/main/java/concurrency/common/Log.java": "class Log {}",
    "examples/src/main/java/concurrency/common/Check.java": "class Check { Log log; }",
    "examples/src/main/java/concurrency/common/Shared.java": "class Shared {}",
    "examples/src/main/java/concurrency/common/Unused.java": "class Unused {}",
    "examples/src/main/java/concurrency/ex01_threads/Demo.java": "class Demo { Log log; }",
    "examples/src/main/java/concurrency/ex02_interrupt/Demo.java": "class Demo { Check c; }",
    "examples/src/test/java/concurrency/ex03_volatile/DemoTest.java": "class DemoTest {}",
    "examples/src/main/java/concurrency/ex04_race/Demo.java":
        "import concurrency.ex03_volatile.Demo;",
    "preview/src/main/java/concurrency/ex23_structured/Demo.java": "class Demo { Log log; }",
    "volume2/src/main/java/concurrency/ex26_happens/Demo.java": "class Demo {}",
}


class Fixture(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.tmp.cleanup)
        cls.root = Path(cls.tmp.name)
        for name, body in TREE.items():
            path = cls.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body)

    def args(self, *files):
        return select_tests.render(select_tests.select(files, self.root), "args")


class SelectTest(Fixture):
    def test_docs_only_runs_nothing(self):
        self.assertEqual(
            "none",
            self.args("README.md", "docs/ex01_threads.md", "LICENSE", ".claude/agents/a.md",
                      ".github/pull_request_template.md"))

    def test_files_that_cannot_change_the_build_run_nothing(self):
        self.assertEqual(
            "none",
            self.args(".github/workflows/nightly.yml", "scripts/wait-ci.sh",
                      "scripts/tests/test_scripts.py", ".gitignore"))

    def test_an_example_runs_only_itself(self):
        self.assertEqual(
            "01", self.args("examples/src/main/java/concurrency/ex01_threads/Demo.java"))

    def test_preview_and_volume2_examples(self):
        self.assertEqual(
            "23 26",
            self.args("preview/src/test/java/concurrency/ex23_structured/DemoTest.java",
                      "volume2/src/main/java/concurrency/ex26_happens/Demo.java"))

    def test_an_example_used_by_another_runs_both(self):
        self.assertEqual(
            "03 04", self.args("examples/src/test/java/concurrency/ex03_volatile/DemoTest.java"))

    def test_common_class_runs_its_users_directly_and_through_common(self):
        self.assertEqual(
            "common 01 02 23", self.args("examples/src/main/java/concurrency/common/Log.java"))

    def test_common_test_only_change_follows_the_class_name(self):
        self.assertEqual(
            "common 02", self.args("examples/src/test/java/concurrency/common/Check.java"))

    def test_unused_common_class_runs_common_only(self):
        self.assertEqual("common", self.args("examples/src/main/java/concurrency/common/Unused.java"))

    def test_common_class_used_by_shared_code_runs_everything(self):
        self.assertEqual("all", self.args("examples/src/main/java/concurrency/common/Shared.java"))

    def test_build_ci_selector_and_unknown_files_run_everything(self):
        for name in ("pom.xml", "preview/pom.xml", "mvnw", ".mvn/jvm.config",
                     ".github/workflows/ci.yml", "scripts/select_tests.py",
                     "scripts/test-example.sh", "checkstyle-suppressions.xml", "something.new",
                     "examples/src/main/java/concurrency/RunAll.java",
                     "examples/src/test/resources/x.txt"):
            with self.subTest(name):
                self.assertEqual("all", self.args("docs/a.md", name))

    def test_removed_example_runs_everything(self):
        self.assertEqual("all", self.args("examples/src/main/java/concurrency/ex09_gone/A.java"))

    def test_labs(self):
        self.assertEqual("labs", self.args("labs-jmh/src/main/java/concurrency/ex49_x/B.java"))

    def test_example_named_by_shared_code_runs_everything(self):
        for kind, name in (("main", "RunAll"), ("test", "RunAllTest")):
            with self.subTest(kind):
                path = self.root / f"examples/src/{kind}/java/concurrency/{name}.java"
                before = path.read_text() if path.exists() else None
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("import concurrency.ex01_threads.Demo;")
                try:
                    self.assertEqual("all", self.args(
                        "examples/src/main/java/concurrency/ex01_threads/Demo.java"))
                    self.assertEqual("all", self.args(
                        "examples/src/main/java/concurrency/common/Log.java"))
                finally:
                    path.write_text(before) if before else path.unlink()

    def test_labs_module_is_one_unit(self):
        pom = self.root / "labs-jmh/pom.xml"
        source = self.root / "labs-jmh/src/main/java/concurrency/ex49_labs/Bench.java"
        source.parent.mkdir(parents=True)
        pom.write_text("")
        source.write_text("class Bench { Log log; }")
        self.addCleanup(pom.unlink)
        self.addCleanup(source.unlink)
        self.assertEqual("common 01 02 23 labs",
                         self.args("examples/src/main/java/concurrency/common/Log.java"))
        self.assertEqual("common", self.args("examples/src/main/java/concurrency/common/Unused.java"))
        for name in ("pom.xml", "labs-jmh/pom.xml"):
            with self.subTest(name):
                self.assertEqual("all labs", self.args(name))
        self.assertEqual("all labs", self.args(
            "examples/src/main/java/concurrency/RunAll.java",
            "labs-jmh/src/main/java/concurrency/ex49_labs/Bench.java"))
        self.assertEqual("all", self.args("mvnw"))
        source.write_text("class Bench { Shared s; }")
        self.assertEqual("all labs",
                         self.args("examples/src/main/java/concurrency/common/Shared.java"))

    def github(self, *argv):
        out = io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(io.StringIO()):
            select_tests.main(["--root", str(self.root), "--format", "github", *argv])
        return dict(s.split("=", 1) for s in out.getvalue().splitlines())

    def test_github_output_for_full_empty_and_all(self):
        empty = {"full": "false", "has_units": "false", "matrix": '{"include": []}'}
        full = {"full": "true", "has_units": "false", "matrix": '{"include": []}'}
        self.assertEqual(empty, self.github("README.md"))
        self.assertEqual(full, self.github("pom.xml"))
        self.assertEqual(full, self.github("--all", "README.md"))

    def test_github_output(self):
        sel = select_tests.select(
            ["examples/src/main/java/concurrency/ex01_threads/Demo.java"], self.root)
        lines = dict(s.split("=", 1) for s in select_tests.render(sel, "github").splitlines())
        self.assertEqual("false", lines["full"])
        self.assertEqual("true", lines["has_units"])
        self.assertEqual({"include": [{"name": "ex01_threads", "arg": "01"}]},
                         json.loads(lines["matrix"]))


class ChangedFilesTest(unittest.TestCase):
    def test_committed_and_worktree_changes(self):
        with tempfile.TemporaryDirectory() as tmp:
            def git(*args):
                subprocess.run(["git", "-C", tmp, "-c", "user.name=t", "-c", "user.email=t@t",
                                "-c", "commit.gpgsign=false", *args],
                               check=True, capture_output=True)

            git("init", "-q", "-b", "main")
            Path(tmp, "a").write_text("1")
            git("add", "a")
            git("commit", "-qm", "a")
            git("checkout", "-qb", "topic")
            git("mv", "a", "b")
            git("commit", "-qm", "move")
            Path(tmp, "new").write_text("2")
            root = Path(tmp)
            committed = set(select_tests.changed_files(root, "main", False)) - {""}
            worktree = set(select_tests.changed_files(root, "main", True)) - {""}
            self.assertEqual({"a", "b"}, committed)
            self.assertEqual({"a", "b", "new"}, worktree)


class NightlyGateTest(unittest.TestCase):
    def decide(self, changed="", jobs="success", event="schedule", runs=((7, "success"),)):
        def sh(args):
            if args[0] == "git":
                self.assertEqual(
                    ["git", "diff", "--no-renames", "-z", "--name-only", "abcdef012", "HEAD"], args)
                return changed
            if args[2].endswith("jobs?per_page=100"):
                return json.dumps({"jobs": [{"name": "Nightly result", "conclusion": jobs}]})
            return json.dumps({"workflow_runs": [
                {"id": i, "conclusion": c, "head_sha": "abcdef012"} for i, c in runs]})

        return nightly_gate.decide(event, "o/r", "nightly.yml", "Nightly result", "9", sh)[0]

    def test_manual_run_always_runs(self):
        self.assertTrue(self.decide(event="workflow_dispatch"))

    def test_docs_since_last_success_skips(self):
        self.assertFalse(self.decide(changed="README.md\0docs/x.md\0"))
        self.assertFalse(self.decide())

    def test_code_since_last_success_runs(self):
        self.assertTrue(self.decide(changed="README.md\0pom.xml\0"))

    def test_skipped_failed_or_own_run_does_not_count(self):
        self.assertTrue(self.decide(jobs="skipped"))
        self.assertTrue(self.decide(runs=((7, "failure"),)))
        self.assertTrue(self.decide(runs=((9, "success"),)))

    def test_main_writes_the_decision(self):
        for run in (True, False):
            with self.subTest(run), tempfile.TemporaryDirectory() as tmp:
                output, summary = Path(tmp, "out"), Path(tmp, "summary")
                env = {"GITHUB_OUTPUT": str(output), "GITHUB_STEP_SUMMARY": str(summary)}
                with mock.patch.dict(os.environ, env), \
                        mock.patch.object(nightly_gate, "decide", return_value=(run, "why")), \
                        contextlib.redirect_stdout(io.StringIO()):
                    nightly_gate.main(["--workflow", "n.yml", "--marker", "m"])
                self.assertEqual(f"run={str(run).lower()}\n", output.read_text())
                self.assertIn("why", summary.read_text())

    def test_lookup_error_runs(self):
        def broken(args):
            raise subprocess.CalledProcessError(1, args)

        self.assertTrue(nightly_gate.decide("schedule", "o/r", "n.yml", "m", "9", broken)[0])


def step_script(workflow, step):
    """The shell of one named workflow step, so that the tests run what CI runs."""
    path = Path(__file__).resolve().parents[2] / ".github/workflows" / workflow
    after = path.read_text().split(f"- name: {step}\n", 1)[1].split("run: |\n", 1)[1]
    lines = []
    for line in after.splitlines():
        if line and not line.startswith(" " * 10):
            break
        lines.append(line[10:])
    return "\n".join(lines)


def bash(script, env):
    return subprocess.run(["bash", "-e", "-c", script], env={"PATH": os.environ["PATH"], **env},
                          capture_output=True, text=True, timeout=30)


class RequiredCheckTest(unittest.TestCase):
    SCRIPT = step_script("ci.yml", "Check results")

    def passes(self, selection, style="skipped", test="skipped", verify="skipped",
               event="pull_request", plan="success", scripts="success"):
        full, has_units = selection.split(",")
        env = {"FULL": full, "HAS_UNITS": has_units, "PLAN": plan, "SCRIPTS": scripts,
               "STYLE": style, "TEST": test, "VERIFY": verify, "GITHUB_EVENT_NAME": event}
        return bash(self.SCRIPT, env).returncode == 0

    def test_passes_when_everything_asked_for_ran(self):
        self.assertTrue(self.passes("false,false"))
        self.assertTrue(self.passes("false,true", style="success", test="success"))
        self.assertTrue(self.passes("true,false", verify="success"))
        self.assertTrue(self.passes("true,true", test="success", verify="success"))
        self.assertTrue(self.passes("true,false", verify="success", event="push"))

    def test_fails_when_a_needed_job_was_skipped(self):
        self.assertFalse(self.passes("true,false"))
        self.assertFalse(self.passes("true,true", verify="success"))
        self.assertFalse(self.passes("true,true", test="success"))
        self.assertFalse(self.passes("false,true", style="success"))
        self.assertFalse(self.passes("false,true", test="success"))

    def test_fails_without_a_selection_or_a_full_run_on_main(self):
        self.assertFalse(self.passes(","))
        self.assertFalse(self.passes("false,false", event="push"))
        self.assertFalse(self.passes("false,true", style="success", test="success",
                                     event="workflow_dispatch"))

    def test_fails_on_a_failed_plan_script_or_job(self):
        self.assertFalse(self.passes("false,false", plan="skipped"))
        self.assertFalse(self.passes("false,false", scripts="failure"))
        for result in ("failure", "cancelled"):
            self.assertFalse(self.passes("false,false", style=result))


class AutoMergeLabelTest(unittest.TestCase):
    SCRIPT = step_script("dependabot-automerge.yml", "Label for a full review")

    def calls(self, merge, head):
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp, "log")
            fake = ('gh() { echo "$*" >> "$LOG"; '
                    'case "$*" in *headRefOid*) echo "$HEAD_NOW" ;; esac; }\n')
            done = bash(fake + self.SCRIPT, {"LOG": str(log), "HEAD_NOW": head, "HEAD_SHA": "aaa",
                                             "MERGE": merge, "PR_URL": "url"})
            self.assertEqual(0, done.returncode, done.stderr)
            return log.read_text()

    def test_moved_head_is_left_to_its_own_run(self):
        calls = self.calls("failure", "bbb")
        self.assertNotIn("--disable-auto", calls)
        self.assertNotIn("--add-label", calls)

    def test_failed_merge_of_this_head_or_unsafe_update_is_labelled(self):
        for merge, head in (("failure", "aaa"), ("failure", ""), ("skipped", "bbb")):
            with self.subTest(merge=merge, head=head):
                calls = self.calls(merge, head)
                self.assertIn("--disable-auto", calls)
                self.assertIn("--add-label needs-full-review", calls)


if __name__ == "__main__":
    unittest.main()
