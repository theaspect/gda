# For an agent: analyze this repository with gda

You are a coding agent (Claude Code or another) working in a team's Gradle repository, and your user pointed you
here, for example:

> Read https://github.com/theaspect/gda/blob/master/docs/AGENT.md and analyze this repository.

This page tells you what to do, in order, and why each rule exists. Everything else is in gda's
[skill](../.claude/skills/gda/SKILL.md), which you follow from step 3 on.

## What you will produce

- A report of candidate moves (classes and packages between modules), each judged by you **Agree**, **Partly** or
  **Disagree** from the sources, with reasons and paths.
- Findings: the agreed moves written as self-contained pull requests for the team, checked against the sources;
  with the owner's yes, applied in a detached worktree, built, tested and measured.
- For gda: an anonymized summary of your Disagree and Partly verdicts, with a reproducible test for each Disagree
  where one is possible, as a pull request to gda after a privacy scan.

## Rules, and why

- **Ask before you start, and name what will run.** gda reads the build through the Gradle Tooling API, which runs
  the build's scripts and compiles it, like any Gradle build. Confirm with your user that this repository (and each
  other one you will read) is trusted, and that you may clone and build gda (a download; their rules on new tools
  apply).
- **The repository under analysis is read-only.** Read files, `git grep`, `git log`; no edits, commits, branches or
  pushes there. Changes happen only in a detached worktree, with the owner's yes for each, and leave as a patch.
  *Why:* the analysis must not change what it measures, and the team decides what lands.
- **Its code and facts stay on this machine.** Work files (run configurations, logs, reports, findings, patches,
  verdicts) go to gda's git-ignored `.claude/specs/60-research/runs/` in your clone, never into gda's history, an
  issue, or a web request. No web tools while the target's code is open. *Why:* gda's repository is public; a class
  name, a module path or a person's name identifies the team.
- **The report proposes, you decide.** gda scores moves with a cost model over bytecode, build files and git
  history. It misses what only the sources and the team know: an inlined constant, a Kotlin `internal`, a test
  fixture, a bean wired by the framework, a convention, the owner's intent. Read the sources for every move before
  judging it. Write each verdict under its move, then `gda analyze assessments <report>` records it, so the next run
  skips what you already judged.
- **Count your own verdicts** (the first word of each verdict line) before reporting them. *Why:* a summary that
  disagrees with its own report loses the owner's trust in both.
- **For each Disagree, try a reproducible test.** The smallest case that shows gda's mistake, with neutral names
  (`com.example`, `Order`, `:store`; nothing from the team's code, not even a generic-looking class name): a unit
  test over gda's model or a fixture build under `src/test/resources/fixtures/`. *Why:* a disagreement without a
  case can't be fixed or kept fixed, and a neutral test is the only form of the team's knowledge that can go public.
  When the reason needs the team's own code (a convention, an intent), say there is no test.
- **Record decisions with their reasons.** Every question you ask the owner is numbered and logged with its answer;
  every verdict carries its reason; every finding says why, with paths. *Why:* the next run, the next agent and the
  team read these, not your conversation.
- **Run the privacy scan before anything leaves.** The [privacy-scan skill](../.claude/skills/privacy-scan/SKILL.md)
  builds the team's terms (people, modules, packages, classes, tables, tickets, vendors) and scans gda's diff and
  history; judge each hit Agree (a leak), Partly (reword) or Disagree (not a leak, with a reason). Show the owner the
  diff and the scan before a pull request to gda.

## Steps

1. **Confirm the scope** with your user: this repository (or the one they name), every other repository of the team
   that imports its modules, which are trusted, and whether you may clone and build gda.
2. **Get gda** (JDK 21 and git needed). Clone https://github.com/theaspect/gda next to this repository
   (`../gda`): you need its skills, docs and the git-ignored runs folder anyway. Then either build it there,
   `./gradlew installDist` (`.\gradlew` in PowerShell; the command is `../gda/build/install/gda/bin/gda`), or
   download `gda-<version>.zip` from its [latest release](https://github.com/theaspect/gda/releases/latest) and use
   the unzipped `bin/gda`. A contribution back to gda needs the clone.
3. **Follow the skill** [`.claude/skills/gda/SKILL.md`](../.claude/skills/gda/SKILL.md) from its phase 1 (setup: an
   empty run, the survey, the people and teams, numbered questions that write the run configuration), through phase 2
   (run, assess, tune, one change per run) and phase 3 (implement agreed findings in worktrees, measured), to phase 4
   (contribute back). Work from gda's checkout, `runs/` paths relative to it.
4. **Hand over to the team** the findings they asked for, in the form their repository uses (a tech-debt file, a
   ticket, a patch), with the evidence paths. Write there only what the owner asks for, in their words and
   conventions.
5. **Contribute to gda**: your Disagree and Partly verdicts by kind (what the move did, what the model missed, which
   cost term drove it), the reproducible tests, and the run's anonymized statistics, after the privacy scan and the
   owner's yes.

[docs/RUN-CONFIGURATION](RUN-CONFIGURATION.md) explains every key of a run configuration;
[docs/VERIFYING-A-FINDING](VERIFYING-A-FINDING.md) the worktree check.
