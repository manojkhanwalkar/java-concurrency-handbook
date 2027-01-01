# java-concurrency-handbook: notes for coding agents

50 independent Java 25 examples that teach when and how to use the JDK's concurrency tools. `SPEC.md` specifies examples 1-25, `SPEC-VOLUME-2.md` examples 26-50. Volume 2 is built after Volume 1 is complete and passing.

## Read only your part
Never load a whole spec. Run `grep -n '^#' SPEC.md SPEC-VOLUME-2.md`, then read by line range your example's section and these shared sections of `SPEC.md`: "Scope and rules for the coding agent", "Project setup", "Comments and guides", "Common code", and "Each example is done when" (under "Build order and acceptance"). For examples 26 and up, also read "Scope, and how this builds on Volume 1", "Project changes" and "Each example is done when" in `SPEC-VOLUME-2.md`. Always read the introduction under your example's "Part" heading, if it has one: in Volume 2 some hold binding guide rules. Don't load other examples' specs or code, or `target/`.

## Planned layout (`SPEC.md` "Project setup")
Not all of it exists yet. A two-module Maven project with no runtime dependencies; JUnit 5 is the only test dependency.

```text
java-concurrency-handbook/
  pom.xml                       parent: Java 25, shared plugin versions
  mvnw, mvnw.cmd                Maven wrapper, so nobody has to install Maven
  README.md                     which tool for which job, index of examples, how to run
  SPEC.md                       the Volume 1 spec
  docs/                         one guide per example, ex01_threads.md ... ex25_quotes.md
  .github/workflows/ci.yml      build and test on every push and pull request
  examples/                     module with 24 examples and the shared code
    src/main/java/concurrency/common/
    src/main/java/concurrency/ex01_threads/  ...  ex25_quotes/
    src/test/java/concurrency/  same packages
  preview/                      module with example 23 only, built with --enable-preview
    src/main/java/concurrency/ex23_structured/
```

Volume 2 adds the modules `volume2`, `labs-jcstress` and `labs-jmh` and two more examples in `preview`; see its "Project changes".

## Build and test
A JDK 25 is required. Check `"$JAVA_HOME/bin/java" -version` before you build: a path named `java-25` may point to another version. With only a newer JDK, `--release 25` builds the modules that use no preview features (`examples`, `volume2`), but their tests run on the newer JVM, and the `preview` module cannot be built locally. CI on Temurin 25 is then the authority for `preview`; say in the PR what was not run locally.

- Never weaken a test, or add a sleep, to make a test pass. An intermittent failure is a real bug: find the cause.
- For the JDK 25 preview APIs, if your knowledge differs from the compiler, trust the compiler (a JDK 25 one).

Test one example with `scripts/test-example.sh <NN>`, and the shared code with `scripts/test-example.sh common`. The script arrives with the skeleton PR. So do `scripts/ci-local.sh`, `scripts/pr-facts.sh` and `scripts/wait-ci.sh`, which the agent files and rules here call. The project has several modules, so `pr-facts.sh` must count tests under every `*/src/test/java`, not only a root `src/test/java`.

## Pull requests
One PR per batch of examples, squash-merged. Record every departure from a spec in `DEVIATIONS.md` with a reason. If a spec looks wrong, stop and report it.

## Orchestration (keep the main session's context small)
Subagents are files in `.claude/agents/`: `task-lead` (Sonnet), `task-builder` (Sonnet), `task-reviewer` (Opus) and `task-fixer` (Sonnet). The main session dispatches one fresh `task-lead` per PR or task with a self-contained brief (goal, spec path, memory files, stop conditions, one-line return), then checks the result itself (`gh pr view`, the runs on the default branch, `git worktree list`) before the next. It builds and reviews nothing. The task lead builds and reviews nothing either: it dispatches builder, reviewer and fixer, checks their facts, merges, syncs, cleans up and writes `resume-here.md` after each step. The reviewer gets only the PR number, edits nothing in the repo and posts its own findings on the PR; no finding is dropped or lowered by anyone else, and a disputed one goes to a second reviewer or the user. Depth is two: main session, task lead, helpers; helpers start no agents. At most 3 agents run at once, the task lead included, one worktree each. A task lead that cannot start helpers stops and reports. Shared lessons are in `docs/agent-lessons.md`, read once per agent.
