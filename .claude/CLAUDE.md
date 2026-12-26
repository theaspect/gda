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

```bash
./gradlew test                                   # all tests (the extractor tests run Gradle on a fixture)
./gradlew installDist                            # build/install/gda/bin/gda
build/install/gda/bin/gda analyze optimize --config <run>.properties            # a run; writes <run>.report.md
build/install/gda/bin/gda analyze optimize --config <run>.properties --metrics  # plain metrics; --baseline <file>
build/install/gda/bin/gda analyze jar <lib>.jar --uses OpA,OpB --out <file>     # split a library jar (D119)
build/install/gda/bin/gda mcp --allow <runs dir>                                 # MCP server (docs/MCP.md)
./gradlew experiment                             # synthetic experiments; results go to the journal
```

## Specs Are the Source of Truth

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

## The Research Cycle

The cost model is a hypothesis tuned against expert judgment. One cycle per run, on a real target:

1. **Configure** ([docs/RUN-CONFIGURATION](../docs/RUN-CONFIGURATION.md) explains every key; a new key gets a row
   there). Copy the previous run to `runs/R0NN-<target>-<what>.properties`. A header comment says what
   changed and why. Each guessed weight gets a comment saying it is a guess and what it is meant to equal
   ("a 200-class module dragged in costs 600"). Classes another project uses are pinned, or better, modelled as a
   consumer.
2. **Run** in the background:
   `build/install/gda/bin/gda analyze optimize --config R0NN-….properties > R0NN.log 2>&1`.
   - Report progress about once a minute with a Monitor on the log, each event as `move N/40 (P%) - S s/move -
     about M min left - cost C` (the phase while reading). Its end condition must match only
     `^Report:|Exception in thread|^Error:`: config lines echoed into the log contain words like "Exception".
   - Read the report: the moves table, the per-move terms, the planned consumers, copies, metrics.
   - Run two variants in sequence when a question compares options (Q50).
   - Use `--max-moves 0 --report <other file>` for a quick look at the start alone.
   - Use `--try '<move key>'` to price the move an assessment says is the right one: its terms show what holds it back.
3. **Assess with an agent.** Spawn a subagent with the target's context: read-only on the target, git-ignored files
   only.
   - The report's *Triage* line lists the moves still to assess; moves judged before on the same sources carry
     their verdict (`cached from R0NN → F001`). The agent assesses only the listed ones, and ends each verdict that
     became a finding with `Finding: F004.` Afterwards,
     `gda analyze assessments <report>` records its verdicts in `runs/assessments.tsv`, so the next run skips them
     (D072).
   - It judges every move Agree/Partly/Disagree with reasons, writes its verdict under each move in the report, and
     adds findings.
   - Verify its tallies yourself (grep the verdict lines' first word); don't relay them unchecked.
   - Record agreement over runs: R001 1/6/13 → R014 9/5/6 → R016 13/6/1.
4. **Tune the configuration.** Sort each disagreement. Calibration comes first:
   - a term decides every move: adjust the weight;
   - missing `pin`, `freeze`, `apiModules`, `wraps` or a vendor override: add it.

   Change one thing per run and rerun. Only what no setting fixes goes to step 6.
5. **Register.** One commit, with the code change if there was one:
   - an anonymized journal entry: setup, facts, conclusions; private details in `runs/JOURNAL-private.md`;
   - decisions and questions;
   - findings in `runs/findings/`.
6. **Conclude.** A disagreement no setting fixes names knowledge the model lacks: tests, applications, contracts, history, teams,
   consumers…
   - Add it as a new input or cost term (below), then rerun.
   - Penalties, never bans: a ban hides what it costs.
   - Measure before deciding: count what an option would carry (Q48) rather than argue it.
   - When greedy single moves miss a gain that only a joint move reaches, add a move generator (`ConsumerMoves`).
   - New signals and queued work live in the [plan](specs/10-product/20-PLAN.md), ordered by simplicity × value;
     an idea from a conversation goes there with an **expected** effort (S/M/L) and value (high/medium/low) and why.
     When done, the item gets its **actual** effort and value (measured on a run) and an **S** journal entry
     comparing the two, then moves to *Done*.

**Facts about a target come from its sources, read-only**: `git grep`, `git log`, `git shortlog`, reading files.
Never run another project's build (Safety). A sibling project is compared from its sources (`Copies`), not built. A
fact from memory, not checked (a framework's migration notes), is labelled unverified.

## Adding a Cost Term or Input

The checklist. Each item has bitten before.

1. **Model:** a field in `Problem` (its own data class, documented: what, why, which level).
2. **Weight:**
   - the method and the field in `CostFunction`/`StructureCost`, default 0, so old runs are unchanged;
   - in `RunConfig`: the `describe()` line, `load()`, and the `COST_KEYS` list;
   - extend `RunConfigTest`'s `everything`: its reflection check fails on a field the config doesn't write.
3. **`Layout`:**
   - an incremental counter, updated in init and on both sides of a move, wherever `countChanges` is;
   - the same term from scratch in `costFromScratch`;
   - a hand-computed `LayoutTest` asserting the total, `costFromScratch() == total`, and one move's delta, on a case
     the new input changes the total of (R079: a test that passed without the from-scratch half let a run drift).
4. **Adapter:** `StructureAdapter.problem(...)` builds it from the read; a fixture test when it reads bytecode.
5. **Docs:** a row in `docs/RUN-CONFIGURATION.md` for each new key.
6. **Wiring:** `OptimizeCommand` passes the input (read the history and teams for `--metrics` too). The report
   section and a `Metrics` count, when the term is countable.
7. **Logs:** a D-number decision, the weights table in `20-STRUCTURE-COST.md`, the question row.

## Findings

Verified refactorings for a target go to `runs/findings/` (git-ignored), one file per self-contained pull request,
indexed by `findings/README.md` (ID, title, summary, status, team).

- **Name** a file by what it does, not only its number: `F001-move-billing-service-to-its-app.md`. Prefixes:
  `F…` the target, a sibling project's initials for its own (kept in the private findings), `B…` blockers.
- **Each file has:**
  - **Summary** (one or two sentences);
  - **Team**, by who committed most to its files in the last year, with the counts;
  - **Status**: ready, follow-up or idea;
  - **Source**: optimizer, agent, copies or owner;
  - then Why (evidence with paths), Change, What follows, Checks.
- **Problems found on the way** go in too, not only moves (the owner): a *Problems found* section in the finding
  that met them, each with path:line evidence, and a finding of its own when the fix is self-contained.
- **Link the refactoring** in Fowler's catalogue where one applies (`https://refactoring.com/catalog/…`), so the
  reader can look it up.
- **Ready** means checked against the target's sources: imports, users per module, build-file dependencies, the
  version catalog. An agent's or the optimizer's claim alone is an idea.
- **A blocker** says what it blocks, its verified facts, and the unverified ones apart.
- **Verify a ready finding** in a detached worktree of the target, **with the user's yes each time**: apply it,
  build and test, then measure with `--metrics --baseline … --metrics-file …`. Add a *Measured* section to the
  finding and remove the worktree ([docs/VERIFYING-A-FINDING](../docs/VERIFYING-A-FINDING.md)). `git worktree
  add --detach` and `remove` on the target are allowed with that yes; branches and commits there are not.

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
[privacy-scan skill](skills/privacy-scan/SKILL.md)); before a push or publish, `--history` too. The pre-commit hook
(`scripts/hooks/pre-commit`, installed per clone as its header says) runs that scan for every private term list and
greps the added lines for the short names the scan skips (`runs/privacy/hook.patterns`, private): a leak stops the
commit. Never bypass it (`--no-verify`) without the user's yes. Test fixtures and examples use neutral names (`other`, `alpha`,
`com.example`), even in a test about a feature the target inspired.

## Safety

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
(2026-12-26). The Gradle wrapper pins `distributionSha256Sum`: a Gradle upgrade changes it too. Without a needed
library (kotlin-reflect), use the JDK (Java reflection).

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
- The read cache (`~/.gda/cache`, `StructureCache.VERSION`) must change version when the read's shape changes.

## Tooling Notes (Windows, Git Bash)

- **Multi-line edits.** Write a Python script to the scratchpad with the Write tool and run it with `python -I`.
  Python inside a bash heredoc turns `\n` and `\t` into real newlines and tabs, and `perl -pi` mangles `\u`.
  Check escapes afterwards (`od -c`), or make small fixes with the Edit tool.
- **`installDist` while a run is going.** Windows locks the jars of a running run: wait for it to end.
- **Stopping a run.** Stop its Java process, not only the shell: a stray JVM keeps writing into the same log and
  report, and two runs mix (R043). Read the start-cost breakdown in the log before investigating a cost jump.
- **Git output formats.** `git log --format=@` is invalid; use `--format=tformat:…`. An email holds `@`, so mark
  commits with `%x01`. msys rewrites `refs/...:path` arguments; use a hash.
- **Test results.** Read `build/test-results/test/*.xml` for counts and failure messages; `./gradlew test -q` prints
  little.
