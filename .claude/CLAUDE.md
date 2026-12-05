# gda - Development Guide

## What This Is

gda (Gradle dependency analyzer) is a Kotlin CLI that points at a Gradle multi-module project and extracts its
resolved dependency graph (declared and transitive, per configuration) through the Gradle Tooling API, without
changing any file of that project. It renders the graph as a tree, exports it as JSON and Graphviz DOT, and
recommends dependency changes from bytecode analysis.

**Stack**: Kotlin 2.5, Gradle 9.9 (Kotlin DSL), Clikt (`clikt-core`), Gradle Tooling API, JUnit 6. Single module,
package `me.blzr.gda`.

**Platform**: Windows. Use the syntax of the shell you're in: in Git Bash `./gradlew`, in PowerShell `.\gradlew`.

```bash
./gradlew test                                   # all tests (the extractor tests run Gradle on a fixture)
./gradlew run --args="analyze -p <dir> tree"     # the CLI against a project
./gradlew installDist                            # build/install/gda/bin/gda
./gradlew experiment                             # research experiments; results go to the journal
```

## Specs Are the Source of Truth

`.claude/specs/` holds the requirements, the architecture and the decisions ([CONTENTS](specs/CONTENTS.md)). Never
guess on an unclear or incomplete spec: stop, ask with a concrete example, update the spec, then implement. Keep specs
accurate as you go.

**Number every question uniquely across the whole conversation** (Q1, Q2, ... and keep counting; never restart at 1
in a new message). The user reads top to bottom and answers by number, so a reused number gets an answer meant for a
different question. Log each question, its answer and the decision it led to in
[50-decisions/20-QUESTIONS](specs/50-decisions/20-QUESTIONS.md),
newest on top, so its head is enough to read.

**Research journal** ([60-research/10-JOURNAL](specs/60-research/10-JOURNAL.md)): every experiment on the cost
model gets an entry with its setup, the facts it printed and the conclusions drawn, kept apart. Record a guessed
parameter as an unchecked assumption, not as a fact.

**Keep the logs current as you go**, in the same commit as the work: a decision → `10-DECISIONS.md`; a question and
its answer → `20-QUESTIONS.md`; an experiment or run → the journal (anonymized for real projects). Never let them
lag behind the code.

When documenting a decision, lead with the rationale and name the rejected alternative, in one terse *Why* line. The
code shows what; only the spec keeps why.

## Public Repository

This repository will be published. **Never commit details of a project gda analyzes**: its name, paths, module,
package or class names, vendors, or run reports. Run configurations, reports and unanonymized notes go to
`.claude/specs/60-research/runs/`, which `.gitignore` excludes; journal entries about real runs are anonymized summaries (VendorA, "a service", "a shared library").
Agents' findings about a target project are reported to the user, not committed. Verified refactorings for a target project go to `runs/findings/` (git-ignored), one file per self-contained pull
request, named by what it does (`F001-move-billing-service-to-its-app.md`; `RC…` for a sibling project, `B…` for blockers):
a short summary, the team to implement it (by who changed its files most), evidence, the change, what follows, and
checks; `findings/README.md` indexes them.

## Safety

**Analyzing a project runs its build scripts** in a Gradle daemon. Run gda only against projects you trust: this
repository, its fixtures, and a private project the user approved for structure runs (2026-12-06).

## Dependencies

Every dependency, plugin, tool or download needs the user's yes first, with a trust analysis (global CLAUDE.md §New
dependencies). Approved ranges: [ALLOWLIST.md](ALLOWLIST.md); a new yes is recorded there and in
`~/.claude/ALLOWLIST.md`. The Gradle wrapper pins `distributionSha256Sum`: a Gradle upgrade changes it too.

## Version Control

- **Commit on your own** when a logical unit of work is done and the tests pass (the user's standing permission for
  this project, 2026-12-06; it overrides the global rule against committing). Message: imperative subject under ~72
  chars, optionally a blank line and a short body saying *why*. Say in the reply what was committed.
- **No other state-changing git commands**: no `branch`, `rebase`, `push`, `merge`, `commit --amend`. Read-only
  inspection (`git status`, `git diff`, `git log`) is fine.

## Code

- Keep the daemon side and the client side in step: `src/main/resources/.../gda-init.gradle` documents the raw map
  shapes that `DependencyExtractor.kt` parses. Change both together.
- Test against fixtures in `src/test/resources/fixtures/`, never against a mock of Gradle: a fixture is a small real
  build whose expected graph is known ([30-testing](specs/30-testing/10-FIXTURES.md)).
