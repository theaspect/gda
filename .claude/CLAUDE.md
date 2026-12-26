# gda - Development Guide

## What This Is

gda (Gradle dependency analyzer) is a Kotlin CLI that reads a Gradle multi-module build through the Gradle Tooling
API, without changing any file of it. It renders the resolved dependency graph as a tree, and it holds a **structure
optimizer**:

- **The move analyzer** reads every class's bytecode, and each move's report shows its cost terms, ties, partners
  and module dependencies.
- **The move planner** does a greedy, verified search over class, package, cluster and consumer moves.
- **The repository weigher** reads the git history: change frequency (rebuild cost) and team ownership (Conway).
- **Plain metrics** compare a build before and after a pull request.

**Stack**: Kotlin 2.5, Gradle 9.9 (Kotlin DSL), Clikt (`clikt-core`), Gradle Tooling API, ASM, JUnit 6. Single
module, package `me.blzr.gda`.

**Platform**: Windows. Use the syntax of the shell you're in: in Git Bash `./gradlew`, in PowerShell `.\gradlew`.

## Public Repository

This repository will be published. **Never commit details of a project gda analyzes**: its name, paths, module,
package or class names, vendors, people, or run reports. Run configurations (with team members' names and emails),
reports, findings and unanonymized notes go to `.claude/specs/60-research/runs/`, which `.gitignore` excludes.
Journal entries about real runs are anonymized summaries ("VendorA", "a service", "a shared library", "the sibling
service"). Agents' findings about a target project are reported to the user, not committed.

**Named targets** (Q125, 2026-12-26): Apache POI, kept and gda itself may be named in commits, with their modules,
packages and classes, as worked examples. People's names and emails stay private for every target. Their term lists
sit in `runs/privacy/public/`, outside the hook's glob. The private project and its sibling stay anonymized.

**Before every commit**, scan the staged diff for the target's terms: project, module and package names, class
names from the run, people, vendors (`scripts/privacy_scan.py scan --staged`, the
[privacy-scan skill](skills/privacy-scan/SKILL.md)); before a push or publish, `--history` too. **The hooks**
(`scripts/hooks/`, turned on once per clone: `git config core.hooksPath scripts/hooks`; D192): `pre-commit` checks the
file names, the added lines and the author's and committer's address (GitHub's noreply one only) against the shared
list of private words (`~/.config/private-words.toml`, never committed; without it they stop), then runs the scan for
every private term list and greps for the short names it skips (`runs/privacy/hook.patterns`); `commit-msg` checks
the message, `pre-push` every commit the remote lacks. After a new word in the list: `privacy_scan.py words history`.
Never bypass them (`--no-verify`) without the user's yes. Test fixtures and examples use neutral names (`other`,
`alpha`, `com.example`), even in a test about a feature the target inspired.

## Layout

- `src/main/kotlin/me/blzr/gda/`: `cli` (the commands), `extractor` (the Tooling API read), `structure` (the bytecode
  read, the adapter, the detectors), `optimize` (the model, the cost, the search), `report`, `apply`, `history` (git),
  `python`, `mcp`, `render`, `verify`.
- `src/main/resources/`: `gda-init.gradle`, the script gda runs in the target's daemon.
- `src/test/kotlin/`, `src/test/resources/fixtures/`: the tests and the small real builds they run.
- `docs/`: the users' guides (run configuration, MCP, verifying a finding).
- `scripts/`: the privacy scan and the pre-commit hook.
- `.claude/specs/`: requirements, architecture, workflows, decisions, research ([CONTENTS](specs/CONTENTS.md));
  `.claude/specs/60-research/runs/` is private and git-ignored.
- `.depbook/` and `.claude/skills/depbook/`: the dependencies' facts and decisions, and the tool.

## Commands

```bash
./gradlew test                                   # all tests (the extractor tests run Gradle on a fixture)
./gradlew installDist                            # build/install/gda/bin/gda
build/install/gda/bin/gda analyze optimize --config <run>.properties            # a run; writes <run>.report.md
build/install/gda/bin/gda analyze optimize --config <run>.properties --metrics  # plain metrics; --baseline <file>
build/install/gda/bin/gda analyze jar <lib>.jar --uses OpA,OpB --out <file>     # split a library jar (D119)
build/install/gda/bin/gda mcp --allow <runs dir>                                 # MCP server (docs/MCP.md)
./gradlew experiment                             # synthetic experiments; results go to the journal
```

## Rules

### Specs are the source of truth

`.claude/specs/` holds the requirements, the architecture and the decisions ([CONTENTS](specs/CONTENTS.md)). Never
guess on an unclear or incomplete spec: stop, ask with a concrete example, update the spec, then implement. Keep specs
accurate as you go.

**Number every question uniquely across the whole conversation** (Q1, Q2, ... and keep counting; never restart at 1
in a new message). The user reads top to bottom and answers by number, so a reused number gets an answer meant for a
different question. Log each question, its answer and the decision it led to in
[50-decisions/20-QUESTIONS](specs/50-decisions/20-QUESTIONS.md),
newest on top, so its head is enough to read. A request without a question (a direction, "make X configurable")
gets an unnumbered row too.

**Research journal** ([60-research/10-JOURNAL](specs/60-research/10-JOURNAL.md)): every experiment on the cost
model gets an entry with its setup, the facts it printed and the conclusions drawn, kept apart. Record a guessed
parameter as an unchecked assumption, not as a fact.

**Keep the logs current as you go**, in the same commit as the work: a decision → `10-DECISIONS.md`; a question and
its answer → `20-QUESTIONS.md`; an experiment or run → the journal (anonymized for real projects); a new weight →
the weights table in `20-STRUCTURE-COST.md`. Never let them lag behind the code.

When documenting a decision, lead with the rationale and name the rejected alternative, in one terse *Why* line. The
code shows what; only the spec keeps why.

### Workflows

Before a task of these kinds, read its procedure:
- a run on a target (configure, run, assess, tune, register): [40-workflows/10-RESEARCH-CYCLE](specs/40-workflows/10-RESEARCH-CYCLE.md);
- a new cost term or input: [40-workflows/20-NEW-COST-TERM](specs/40-workflows/20-NEW-COST-TERM.md), a checklist where
  every item has bitten before;
- writing or verifying a finding: [40-workflows/30-FINDINGS](specs/40-workflows/30-FINDINGS.md);
- the shell on Windows (multi-line edits, locked jars, stray JVMs, git formats, test counts): [TOOLS](TOOLS.md).

### Code

- Keep the daemon side and the client side in step: `src/main/resources/.../gda-init.gradle` documents the raw map
  shapes that `DependencyExtractor.kt` parses. Change both together.
- Test against fixtures in `src/test/resources/fixtures/`, never against a mock of Gradle: a fixture is a small real
  build whose expected graph is known ([30-testing](specs/30-testing/10-FIXTURES.md)).
- The read cache (`~/.gda/cache`, `StructureCache.VERSION`) must change version when the read's shape changes.

### Safety

**Analyzing a project runs its build scripts** in a Gradle daemon. Run gda only against projects you trust: this
repository, its fixtures, a private project the user approved for structure runs (2026-12-06), and its sibling,
approved too (Q53, 2026-12-06): fetch it and build its main (or master) in a detached worktree, never the user's
checkout. A large open-source library is approved too (2026-12-26), in the user's own fork of it, which exists for
this work (update its trunk from upstream, check out a release tag detached; leave the user's branches alone). All
public-target work (POI) lives under the personal account `theaspect`: its fork `theaspect/poi` (remote `theaspect`
in the local POI checkout), its gists, and commits by gda's own author (this repository's `user.name` and noreply
`user.email`, passed with `-c` per command); never the work account or the work email (Q137). Other
sibling projects are read as source only. A new JDK, if a build needs one, only from Amazon Corretto (the user).

## Dependencies

Every dependency, plugin, tool or download needs the user's yes first, with a trust analysis (global CLAUDE.md §New
dependencies). The approved ranges, the decisions and the analyses live in **depbook** (`.depbook/`, group
`personal`; the [depbook skill](skills/depbook/SKILL.md)): `python .claude/skills/depbook/depbook.py check
maven:g:a@v` before a bump, `add` / `approve` / `reject` on the user's word. The former ALLOWLIST.md moved there
(2026-12-26). `.claude/skills/depbook/` is a copy of the depbook tool: change it in its own repository and bring it
here with `update`, never edit the copy. The Gradle wrapper pins `distributionSha256Sum`, and
`gradle/verification-metadata.xml` every artifact's SHA-256 (D194): a bump rewrites them in its commit. Without a
needed library (kotlin-reflect), use the JDK (Java reflection).

## Releases and version control

Version `0.1.0` in `build.gradle.kts`. CI (`.github/workflows/ci.yml`, D191) tests every push and pull request, and
fails on a skipped test; a pushed tag `v<version>` publishes a release (`release.yml`, D193). Nothing is released yet.

- **Commit on your own** when a logical unit of work is done and the tests pass (the user's standing permission for
  this project, 2026-12-06; it overrides the global rule against committing). Message: imperative subject under ~72
  chars, optionally a blank line and a short body saying *why*. Say in the reply what was committed.
- **No other state-changing git commands**: no `branch`, `rebase`, `push`, `merge`, `commit --amend`. Read-only
  inspection (`git status`, `git diff`, `git log`) is fine.

## Deliberate Differences

- **Tests touch the network once:** the extractor tests run real Gradle builds of the fixtures in
  `src/test/resources/fixtures` (D005: never a mock of Gradle), so the first run downloads Gradle's distribution; later
  runs use its cache.
