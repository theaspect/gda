# The research cycle

Read before a run on a target: configure, run, assess, tune, register, conclude.

The cost model is a hypothesis tuned against expert judgment. One cycle per run, on a real target:

1. **Configure** ([docs/RUN-CONFIGURATION](../../../docs/RUN-CONFIGURATION.md) explains every key; a new key gets a row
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
   - New signals and queued work live in the [plan](../10-product/20-PLAN.md), ordered by simplicity × value;
     an idea from a conversation goes there with an **expected** effort (S/M/L) and value (high/medium/low) and why.
     When done, the item gets its **actual** effort and value (measured on a run) and an **S** journal entry
     comparing the two, then moves to *Done*.

**Facts about a target come from its sources, read-only**: `git grep`, `git log`, `git shortlog`, reading files.
Never run another project's build (Safety). A sibling project is compared from its sources (`Copies`), not built. A
fact from memory, not checked (a framework's migration notes), is labelled unverified.
