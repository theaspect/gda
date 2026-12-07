# Verifying a finding in a worktree

A finding is a recommendation an assessment agreed with, written up as a pull request. Before anyone files it, it
can be checked for real: apply it to a throwaway copy of the target, build and test that copy, and measure how much
the repository improved. The check replaces "the optimizer predicts" with "the build passes, and the metrics moved
by this much".

**Only with the user's consent, each time.** The check changes the target's repository: it adds a worktree entry and
writes files in the worktree. It also runs the target's build. Use a detached worktree, so no branch is created,
and make no commit. Remove the worktree afterwards.

## Steps

1. **Measure the baseline** on the main checkout, once per run configuration:

   ```bash
   gda analyze optimize --config R021.properties --metrics          # writes R021.metrics.properties
   ```

2. **Create a detached worktree** next to the target, at the commit the run analyzed:

   ```bash
   git -C ../target worktree add --detach ../target-wt-F001 HEAD
   ```

3. **Apply the finding's *Change* section exactly as written**, in the worktree:
   - move files with `git mv`, so the diff shows them as moves;
   - edit the build files the finding names.

   Commit nothing.

4. **Build and test the worktree** with the target's own build, at least the changed modules and every module
   depending on them (`verifyTests`: `dependents`, or `all`). Run the same tests in the fresh worktree *before*
   applying the change too, and keep both counts. Without the build cache, so every suite really runs:

   ```bash
   cd ../target-wt-F001 && ./gradlew cleanTest test --no-build-cache        # before step 3, then again after it
   gda analyze -p ../target-wt-F001 test-times --out F001.tests-before.properties
   gda analyze -p ../target-wt-F001 test-times --baseline F001.tests-before.properties --out F001.tests-after.properties
   ```

   Everything must pass. If something breaks, the finding isn't ready: record what broke and why in the finding
   (an inlined constant left behind, an `internal` member, a test fixture, a re-export through `api(...)`). Then
   tell the model what it missed (README, step 7).

5. **Measure the worktree** against the baseline, writing its own metrics file:

   ```bash
   gda analyze -p ../target-wt-F001 optimize --config R021.properties --metrics \
       --baseline R021.metrics.properties --metrics-file R021-F001.metrics.properties
   ```

   The worktree gets its own read cache, read again whenever its sources change (D139: before D139, an after
   measurement on the same worktree needed `--refresh`). Its git history is the main repository's. History-based metrics
   (`suitesPerChange`, `teamForeignShare`, `coChangeSplitShare`) key files by their path under the source root, so
   a moved file keeps its history and counts in its new module.

6. **Compare with the prediction.** The finding's move in the report says which terms it changes and which module
   dependencies it adds or removes. Check that `moduleArcs`, `suitesPerChange`, `appDragged` and the rest moved as
   predicted, no more, no less. Add a **Measured** section to the finding:
   - the build result;
   - the metrics table, before → after;
   - whether it matches the prediction, and if not, why.

   Optionally keep the diff as a patch next to the finding: `git -C ../target-wt-F001 diff HEAD > F001.patch`.

7. **Remove the worktree:**

   ```bash
   git -C ../target worktree remove --force ../target-wt-F001
   git -C ../target worktree prune
   ```

## What it tells you

- **The build passes, and the metrics moved as predicted:** the finding is verified. File it with the measured
  improvement.
- **The build passes, but the metrics moved differently:** the model's picture of the build is off somewhere (a
  dependency it doesn't see, a test suite it miscounts). That's a journal entry.
- **The build fails:** the finding needs more steps, or isn't right. Either way, the assessment missed something.
  Record it, so the next assessment checks for it.
