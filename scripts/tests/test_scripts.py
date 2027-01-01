"""Tests for select_tests.py and nightly_gate.py: python3 -m unittest discover scripts/tests"""
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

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

    def test_lookup_error_runs(self):
        def broken(args):
            raise subprocess.CalledProcessError(1, args)

        self.assertTrue(nightly_gate.decide("schedule", "o/r", "n.yml", "m", "9", broken)[0])


if __name__ == "__main__":
    unittest.main()
