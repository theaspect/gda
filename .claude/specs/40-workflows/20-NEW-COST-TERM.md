# Adding a cost term or input

Read before adding a term to the cost model or a new input to `Problem`.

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
