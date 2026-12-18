---
name: gda
description: Run gda's structure optimizer on a team's Gradle build end to end. Set up a run configuration from an empty run and the owner's answers; run, assess and tune; implement the moves the assessment fully agrees with in worktrees, measured before and after; prepare an anonymized pull request to gda. Use when asked to analyze, optimize or restructure a Gradle multi-module build with gda, to implement its findings, or to contribute a run's results back.
---

# gda: from a build to verified pull requests

This skill reads a team's source code. **Nothing of it may leave this machine** except the anonymized contribution
in phase 4, and only after the owner has seen it. Read [Safety](#safety) before the first command, and keep to it
in every phase and every agent you spawn.

The phases, each ending with something the owner checks:

1. **Setup**: an empty run, the people and repositories, a first assessment, questions → a run configuration.
2. **Cycle**: run, assess with an agent, tune; one change per run.
3. **Implement**: the moves the assessment agrees with outright, one agent and one worktree each, measured before
   and after.
4. **Contribute**: anonymized statistics, decisions and proposed improvements, as a pull request to gda.

Work files (run configurations, logs, reports, findings, patches) go to a private folder outside every target's
repository; in gda's checkout that is `.claude/specs/60-research/runs/`, which git ignores. Every question to the
owner gets a number unique across the conversation (Q1, Q2, …).

## Safety

- **Trust.** gda reads a build through the Gradle Tooling API: it runs the build's scripts. Read only repositories
  the owner names as trusted. Build another repository from its main (or master) in a detached worktree, never in
  the owner's checkout.
- **No web while a target is open.** No WebFetch, WebSearch or other network tools from the moment a target's code
  is read until phase 4 ends. A question that needs the web goes to the owner.
- **No pushes.** On a target: no `git push`, no `gh`, no branches, no commits. `git worktree add --detach` and
  `git worktree remove` only, each time with the owner's yes. The owner takes a change as a patch.
- **Builds stay local.** A build reaches the network only for its dependencies.
- **Agents.** Assessment agents are read-only on the target. An implementing agent writes only inside its worktree.
  Every agent gets these rules in its prompt.
- **The one way out** is phase 4's contribution, after the privacy scan and the owner's yes.
- For more isolation, the owner can run the session in Claude Code's sandbox (shell without network except the
  dependency repositories).
- The model's API sees the code it reads; whether that is acceptable is the owner's call, not this skill's.

## 1. Setup

1. **Build gda** (`./gradlew installDist`) and ask for the target's path and every other repository of the team
   that imports its modules (Q: "Which repositories are trusted and part of this build's world?").
2. **An empty run**: a minimal configuration (`project = …`, `maxMoves = 0`), then
   `gda analyze optimize --config R001-<target>-start.properties --metrics`, and a report with `--max-moves 0`.
3. **The survey**: `gda analyze -p <target> survey --out runs/R001-<target>.survey.md` reads the sources and git only
   and proposes the committers (one person's addresses merged), teams, module layers and applications, vendor
   candidates, generated (freeze) candidates and a draft configuration. Each is a proposal for the questions below.
   **The people**: check its committers against `git shortlog -sne --since=1.year` on each repository. Group addresses that belong to one person
   (same name, a noreply address). Propose teams from who changes which modules (`git log --format=… -- <module>`),
   and ask the owner to confirm, merge, or exclude (managers, non-programmers, bots).
4. **The repositories**: for each other repository, the target's modules it imports (artifact coordinates in its
   build files) and the copies it keeps (files at the same path).
5. **A first assessment** for the owner, in a few lines: modules, module dependencies, the deepest chain, the
   largest modules, applications and what they drag in, vendor or framework clusters, package cycles, dead code,
   the knowledge per module (bus factor). Facts only, each with its number.
6. **Questions that write the configuration**, one numbered question per unknown, each with a concrete example from
   the report and a proposed default:
   - applications (what ships), and wrappers;
   - frozen modules (generated or vendor code), pinned classes;
   - vendors (package keywords) and which may depend on which;
   - API modules;
   - teams (from step 3);
   - other repositories (`repository.<name>`, its group, what it can't load);
   - planned extractions (`consumer.<name>`);
   - the first weights: start from [docs/RUN-CONFIGURATION](../../../docs/RUN-CONFIGURATION.md) and mark each
     guessed weight with what it should equal ("a 200-class module dragged in costs 600");
   - `verifyTests`: the changed modules and their dependents (default) or all.
7. Write `R002-<target>-<what>.properties`, a header comment saying what it models and why.

## 2. Cycle

One run at a time, one change per run.

1. **Run** in the background: `gda analyze optimize --config R0NN-….properties > R0NN.log 2>&1`. Watch the log
   about once a minute; stop on `^Report:|Exception in thread|^Error:` only (config lines echoed into the log
   contain words like "Exception").
2. **Assess** with an agent that has the target's context (its CLAUDE.md, its specs), read-only. It judges only the
   moves the report's *Triage* line lists, Agree / Partly / Disagree, with reasons and paths, under each move:
   `**Assessment** (agent with project context): <verdict>. <reasons>. Finding: F0NN.`
   It checks compile and build risks: inlined constants, Kotlin `internal`, test fixtures extending a moved class,
   `api(...)` re-exports. Then `gda analyze assessments <report>` records the verdicts, so the next run skips them.
   Ask the agent to end with **a summary of its Disagree and Partly verdicts by kind**: what each move did, what the
   model missed, which term drove it. Keep those summaries: they are phase 4's material, and the reason gda runs with
   agents at all (the report proposes, the agents decide, and their disagreements improve the model).
   **For each Disagree, ask whether a reproducible test is possible**, and have the agent draft it when it is: the
   smallest case that shows the model's mistake, with neutral names (`com.example`, `Order`, `:store`; never a name
   from the target, even a generic-looking one). A unit test over gda's model (`LayoutTest`, a reader test on a few
   source lines) or a fixture build under `src/test/resources/fixtures/` (D005). It fails on today's gda, or asserts
   today's wrong move with a comment naming the gap, and becomes the regression test of the fix. A disagreement that
   needs the target's own code to show (a team's convention, the owner's intent) has no test: say so.
   Count the verdicts yourself (the first word of each line) before reporting them.
3. **Findings**: an Agree move or chain that is a self-contained pull request becomes `runs/findings/F0NN-<what>.md`:
   Summary, Team (commit counts per team), Status, Source, Why, Change, What follows, Checks. Problems met on the
   way (a drifted copy, a swallowed exception, an untested class) go in a *Problems found* section, and a finding of
   their own when the fix is self-contained. Link the refactoring in Fowler's catalogue where one applies.
4. **Tune**: sort each disagreement. A term decides every move: change its weight. Missing knowledge a setting
   holds (a pin, a freeze, an API module, a vendor override): add it. Change one thing, rerun. What no setting fixes
   is a gap in gda: note it for phase 4.

## 3. Implement

Only findings whose moves the assessment agreed with outright (**Agree**; not Partly), and only with the owner's
yes for each worktree.

For each finding, spawn **one agent** in the context of the repository it changes (its CLAUDE.md and conventions),
not this conversation's: this keeps the analysis out of its way and its edits out of ours. Give it the finding
file, the paths below, and the Safety rules. It works in a detached worktree and reports the measurements.

1. **Before**, on the commit the run analyzed:
   - structure: `gda analyze optimize --config R0NN.properties --metrics` (once per configuration);
   - tests: `git worktree add --detach ../<target>-wt-F0NN <commit>`, then in the worktree run the tests
     `verifyTests` names, without the build cache:
     `./gradlew <modules>:cleanTest <modules>:test --no-build-cache` (`dependents`: the finding's modules and every
     module depending on them; `all`: `cleanTest test`), then
     `gda analyze -p ../<target>-wt-F0NN test-times --out F0NN.tests-before.properties`.
2. **Apply** the finding's *Change* exactly: `git mv` for moves, the build files it names. Commit nothing.
3. **Build** the changed modules and their dependents. If something breaks, the finding isn't ready: record what
   broke and why, and what gda missed.
4. **After**:
   - tests again, the same command, then
     `gda analyze -p ../<target>-wt-F0NN test-times --baseline F0NN.tests-before.properties --out F0NN.tests-after.properties`;
   - structure: `gda analyze -p ../<target>-wt-F0NN optimize --config R0NN.properties --metrics --baseline
     R0NN.metrics.properties --metrics-file R0NN-F0NN.metrics.properties`.
5. **Record** in the finding a *Measured* section: the build result, the tests before → after (count, failures,
   seconds per module), the structure metrics before → after, and whether they moved as the report predicted.
   Save the change as `F0NN.patch` (`git diff` in the worktree, plus `git diff -M --stat`).
6. **Remove** the worktree (`git worktree remove --force`, after the patch is saved). The owner files the pull
   request from the patch.

## 4. Contribute

What the run taught gda goes back as an anonymized pull request to gda's repository.

1. **Write** in gda's checkout, on a branch the owner approves:
   - **the assessment agents' Disagree verdicts first**: they are the most valuable part, each a piece of knowledge the
     model lacked. For every Disagree (and every Partly whose reason is a model gap), one anonymized row:
     - what the move did, in neutral words ("a class declared in its user's file moved alone");
     - what the model missed, as a kind: an inlined constant, a Kotlin `internal`, a test fixture, a runtime tie
       (injection, reflection), a convention (where entities live), a framework used through annotations, a copy, a
       vendor label, a cost term's size, a move generator gap, a cross-repository resolution;
     - which term drove it (the move's *Breakdown* line), and by how much;
     - how it was closed: a setting (which key), a gda change (which decision), or still open (a plan item);
     - the run that confirmed the fix (the verdict dropped from the triage counts);
     - its reproducible test, when phase 2 drafted one: the test file in the pull request, its row naming it.
     `runs/assessments.tsv` holds every verdict with its reason: read the Disagree and Partly rows from there, and
     add the rows to [20-DISAGREEMENTS](../../specs/60-research/20-DISAGREEMENTS.md) (a kind already there: its count
     and the run);
   - a journal entry ([10-JOURNAL](../../specs/60-research/10-JOURNAL.md)): setup, facts, conclusions, kept apart;
   - the agreement over runs (Agree / Partly / Disagree per run), and what each tuning changed;
   - decisions and questions (their logs), with the rationale and the rejected alternative;
   - proposed improvements to gda (the [plan](../../specs/10-product/20-PLAN.md)): each disagreement no setting
     fixed, with an expected effort and value;
   - measured findings: the predicted and measured metrics, never the code.
2. **Anonymize**: "a service", "a shared library", "VendorA", "the sibling repository". No project, module,
   package or class name, no vendor, no person, no path, no code.
3. **Privacy scan**: the [privacy-scan skill](../privacy-scan/SKILL.md). `scripts/privacy_scan.py terms` builds the
   term list from the target's sources and git (people, modules, packages, classes, tables, tickets, paths; add the
   run's vendor keywords by hand), `scan --staged` checks the diff, and each hit gets a verdict: Agree (a leak, fix
   it), Partly (a generic word in the target's sense, reword it) or Disagree (not a leak, recorded with its reason).
   Before the first publish of a branch, `scan --history` too.
4. **Show the owner** the diff and the scan's result. Open the pull request (`gh pr create`) only after their yes,
   and only once gda's repository is published; until then, leave the branch for them.
