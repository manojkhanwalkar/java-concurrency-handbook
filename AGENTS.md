# java-concurrency-handbook: notes for coding agents

50 independent Java 25 examples that teach when and how to use the JDK's concurrency tools. `SPEC.md` specifies examples 1-25, `SPEC-VOLUME-2.md` examples 26-50. Volume 2 is built after Volume 1 is complete and passing.

## Read only your part
Never load a whole spec. Run `grep -n '^#' SPEC.md SPEC-VOLUME-2.md`, then read by line range your example's section and these shared sections of `SPEC.md`: "Scope and rules for the coding agent", "Project setup", "Comments and guides", "Common code", and "Each example is done when" (under "Build order and acceptance"). For examples 26 and up, also read "Scope, and how this builds on Volume 1", "Project changes" and "Each example is done when" in `SPEC-VOLUME-2.md`. Always read the introduction under your example's "Part" heading, if it has one: in Volume 2 some hold binding guide rules. Don't load other examples' specs or code, or `target/`.

## Planned layout (`SPEC.md` "Project setup")
The modules and shared code exist; the examples are being built. A two-module Maven project with no runtime dependencies; JUnit 5 is the only test dependency.

```text
java-concurrency-handbook/
  pom.xml                       parent: Java 25, shared plugin versions
  mvnw, mvnw.cmd                Maven wrapper, so nobody has to install Maven
  README.md                     which tool for which job, index of examples, how to run
  SPEC.md                       the Volume 1 spec
  docs/                         one guide per example, ex01_threads.md ... ex25_quotes.md
  .github/workflows/ci.yml      build, and the tests a change affects (everything on main)
  .github/workflows/nightly.yml full build on x86-64 and ARM
  scripts/                      test selection, local gates and their tests
  examples/                     module with 24 examples and the shared code
    src/main/java/concurrency/common/
    src/main/java/concurrency/ex01_threads/  ...  ex25_quotes/
    src/test/java/concurrency/  same packages
  preview/                      module with example 23 only, built with --enable-preview
    src/main/java/concurrency/ex23_structured/
```

Volume 2 adds the modules `volume2`, `labs-jcstress` and `labs-jmh` and two more examples in `preview`; see its "Project changes".

## Build and test
A JDK 25 is required (CI uses Temurin 25); the `preview` module builds with no other version. `scripts/test-example.sh` and `scripts/ci-local.sh` keep `JAVA_HOME` if it is a JDK 25, else take one from `$HOME/.jdks`, else stop (`scripts/jdk25.sh`). When you call `./mvnw` yourself, set `JAVA_HOME` and check `"$JAVA_HOME/bin/java" -version` first: a path named `java-25` may point to another version.

- Never weaken a test, or add a sleep, to make a test pass. An intermittent failure is a real bug: find the cause.
- For the JDK 25 preview APIs, if your knowledge differs from the compiler, trust the compiler (a JDK 25 one).

`scripts/test-example.sh`, `scripts/ci-local.sh`, `scripts/pr-facts.sh` and `scripts/wait-ci.sh` are called by the agent files and rules here. The project has several modules, so `pr-facts.sh` counts tests under every `*/src/test/java`.

## Testing: run only what changed
Examples are independent, so builders, fixers and reviewers never run the whole suite.
- Iterate with `scripts/test-example.sh <NN>`, and `scripts/test-example.sh common` when the shared code changes. Each checks 95% line coverage for that package only.
- Gate before a push: `scripts/ci-local.sh`, which runs what the pull request's CI will run (style gates on all code, tests for the units `scripts/select_tests.py` picks from the diff). `scripts/ci-local.sh 12 common` names the units; `scripts/ci-local.sh all` is the full build, for a change to the build itself.
- "Its tests pass 20 times in a row" covers only the changed examples (and `common` if it changed): `scripts/test-example.sh <NN> 20`.
- CI selects the same way on a pull request: docs only runs no tests; an example runs that example; a common class runs `common` plus the examples that use it; the pom, the wrapper, `.mvn`, `ci.yml`, the selector or anything it does not recognise runs everything, as does a change to an example that root-package code names (so `RunAll`'s tests use stand-in demos, not the real ones). Labs changes, and a root pom change once the labs exist, also run the `labs` unit. `main` and manual runs always run everything, and `nightly.yml` does too on x86-64 and ARM when code has changed. This workflow's one required check is `Build & test`.
- Independent examples may be built in parallel: at most 3 agents and 2 Maven builds at once, one worktree each.

## Pull requests
One PR per batch of examples, squash-merged. Record every departure from a spec in `DEVIATIONS.md` with a reason. If a spec looks wrong, stop and report it.

## Orchestration (keep the main session's context small)
Subagents are files in `.claude/agents/`: `task-lead` (Sonnet), `task-builder` (Sonnet), `task-reviewer` (Opus) and `task-fixer` (Sonnet). The main session dispatches one fresh `task-lead` per PR or task with a self-contained brief (goal, spec path, memory files, stop conditions, one-line return), then checks the result itself (`gh pr view`, the runs on the default branch, `git worktree list`) before the next. It builds and reviews nothing. The task lead builds and reviews nothing either: it dispatches builder, reviewer and fixer, checks their facts, merges, syncs, cleans up and writes `resume-here.md` after each step. The reviewer gets only the PR number, edits nothing in the repo and posts its own findings on the PR; no finding is dropped or lowered by anyone else, and a disputed one goes to a second reviewer or the user. Depth is two: main session, task lead, helpers; helpers start no agents. At most 3 agents run at once, the task lead included, one worktree each. A task lead that cannot start helpers stops and reports. Shared lessons are in `docs/agent-lessons.md`, read once per agent.
