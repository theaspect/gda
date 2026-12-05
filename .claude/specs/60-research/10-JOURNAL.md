# Research journal

The structure optimizer's cost model is a hypothesis, not a known truth. This journal keeps what was checked, how,
and what it led to. Append-only: a later entry may correct an earlier one, never rewrite it.

Each entry: the question, the setup (reproducible: code and command), the facts observed, the conclusions drawn
from them, and what stays open. **Facts** are what the run printed; **conclusions** are our reading of them and may
be wrong.

## Assumptions not yet checked

| # | Assumption | Where it came from | Status |
| --- | --- | --- | --- |
| A1 | Level costs 1 / 10 / 100 (`levelBase = 10`) | the user's first guess, "from the top of my head" | contradicted by E002 on synthetic data |
| A2 | `sizeBase = 1.02` | proposed in conversation as "a small base"; never measured | contradicted by E001, E002 on synthetic data |
| A3 | `λ = 1`, `nodeWeight = 1` | proposed defaults | little effect in E001; not tuned |
| A4 | The planted layout (dense packages, one edge between neighbors) is the "right" structure | a human judgment, the premise of the planted-partition test | open: a cost model may legitimately disagree |

## E001, E002: does the cost merge planted packages? (2026-12-06)

**Question.** On the planted-partition test the default cost ended below the planted layout's cost (9 163 vs
12 049) by merging packages and modules. Which parameters, if any, keep the planted structure?

**Setup.** `MergingExperiment` (`src/test/kotlin/me/blzr/gda/optimize/experiments/`), run with
`./gradlew experiment`. Problem: 3 modules × 3 packages × 5 atoms; every atom references every other atom of its
package (20 edges per package, weight 1); each package references one atom of the next package; 8 atoms scrambled.
`GreedyOptimizer` with all three generators; 5 seeds per configuration. Measured: final packages and modules,
whether the final packages equal the planted ones ("exact"), whether a planted package was split, end cost over the
planted layout's cost.

**Facts.**

E001, `levelBase = 10`:

| sizeBase | packages (of 9) | modules (of 3) | exact | split | end / planted |
| --- | --- | --- | --- | --- | --- |
| 1.0 | 1.0 | 1.0 | 0/5 | 0/5 | 0.34–0.45 |
| 1.02 | 3.6 | 1.6 | 0/5 | 0/5 | 0.58–0.61 |
| 1.05 | 5.2 | 2.2 | 0/5 | 0/5 | 0.77–0.78 |
| 1.1 | 5.8–7.4 | 2.8 | 0–1/5 | 0/5 | 0.94 |
| 1.2 | 5.2–6.4 | 2.6 | 0–1/5 | 0/5 | 0.87 |
| 1.3 | 5.2 | 2.6 | 0/5 | 0/5 | 0.87 |

Each row spans `nodeWeight ∈ {0, 1}` × `λ ∈ {0, 1}`; the four variants were identical except at 1.1 and 1.2,
where only `nodeWeight = 0, λ = 0` kept more packages.

E002, `nodeWeight = 1`, `λ = 1`:

| levelBase \ sizeBase | 1.0 | 1.02 | 1.05 | 1.1 | 1.2 |
| --- | --- | --- | --- | --- | --- |
| 2 | 1 pkg, 0/5 | 8.8 pkg, 4/5 | **9 pkg, 5/5** | **9 pkg, 5/5** | 8.8 pkg, 4/5 |
| 3 | 1 pkg, 0/5 | 5.6 pkg, 0/5 | 8.8 pkg, 4/5 | 8.8 pkg, 4/5 | 8.4 pkg, 3/5 |
| 5 | 1 pkg, 0/5 | 5.2 pkg, 0/5 | 8.4 pkg, 2/5 | 8.6 pkg, 3/5 | 7.4 pkg, 3/5 |
| 10 | 1 pkg, 0/5 | 3.6 pkg, 0/5 | 5.2 pkg, 0/5 | 5.8 pkg, 0/5 | 5.2 pkg, 0/5 |

(mean final packages, exact recoveries). No configuration ever split a planted package.

**Conclusions.**

1. **With no size factor the trivial optimum is real**: at `sizeBase = 1` every level base collapses everything into
   one package and one module. This confirms the reason for the size factor (D023).
2. **`levelBase = 10` (A1) never recovered the planted layout** in 120 runs; `sizeBase = 1.02` (A2) never did at any
   level base above 2. Both defaults are unsupported by this data.
3. **`levelBase = 2` with `sizeBase` 1.05–1.1 recovered it in every run.** A steep level base makes one edge between
   packages so dear that merging them pays: for two packages of 5 inside a module of 15, keeping them apart costs
   `levelBase² × s¹⁵` for the edge between them, merging costs `40 × levelBase × (s¹⁰ − s⁵)` more on the inside
   edges, and at `levelBase = 10` the first wins for every `s` tried. (A derivation consistent with the data, not
   separately tested.)
4. **The optimizer only merges, never splits**, across all configurations: errors go one way.
5. **`λ` and `nodeWeight` barely matter** on this problem.

**Open.**

- One synthetic generator, one density (cliques of 5, one edge between neighbors), 5 seeds, greedy search. A real
  project may favor other values. A4 is a premise, not a fact.
- Why recovery degrades again at `sizeBase = 1.2` for `levelBase` 3 and 5: unexplored; the root's size factor
  (`s^45` on every edge across modules) is a candidate.
- The joined-size variant (size of the two groups below the LCA instead of the LCA) is untested.
- Defaults stay `levelBase = 10`, `sizeBase = 1.02` until the user decides; see Q16 in the conversation of
  2026-12-06.
