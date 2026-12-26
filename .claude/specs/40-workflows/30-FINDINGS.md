# Findings

Read before writing, verifying or measuring a finding for a target.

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
  finding and remove the worktree ([docs/VERIFYING-A-FINDING](../../../docs/VERIFYING-A-FINDING.md)). `git worktree
  add --detach` and `remove` on the target are allowed with that yes; branches and commits there are not.
