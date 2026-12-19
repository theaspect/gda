# Approaches and algorithms against gda's model

Two analyses (2026-12-20), made read-only from the plan, the specs, the journal and the code, after R098–R103: which decomposition approaches and graph algorithms would improve gda's recommendations, and how. Their proposals went into the plan (M7–M10, PY15–PY17, DM6, D155–D156); what was built and measured is in the journal (R104–R111).

## Decomposition approaches against gda's model (2026-12-20)

An analysis of the plan's decomposition approaches (ED1, DM1–DM22, CW1–CW4) against gda's terms, inputs and move
generators, with the disagreements each would have prevented (rows of 20-DISAGREEMENTS). Read-only, from the plan,
the cost spec, D040–D154, journal R093–R103, disagreements 1–44.

### Per approach

| # | What gda has / misses | How gda could use it | Rows | Effort / value |
| --- | --- | --- | --- | --- |
| ED1a–b effects input + report | has: tables per module (D084), entry points (D053); misses: read/write direction per reference; the Python reader drops SQL strings | **input**: repository methods / SQL verbs (JVM), SQL strings next to database calls (Python); **report**: per table its writing and reading modules, crossing reads + 2×writes | 18 | M / high (JVM); medium (one-store Python) |
| ED1c effects term | — | **term**: crossing reads + 2× crossing writes per table | 18, 44 | M / high, after ED1b is assessed |
| ED1d effect-cluster moves | cluster moves are connected components (D032) | **generator**: a table, its entity and writers as one move; "an element tied to one cluster joins it" is labels from users | 42 | M / medium |
| ED1e naming check | the agents judge moves | a line in the skill | — | S / medium |
| DM1 package principles | CCP as co-change (D071); ADP as the cycle rule and term (D148, D150); misses I/A/D, CRP | **metrics + report**: instability, abstractness, distance per module; **ADP**: the feedback-arc-set weight (PY15); **CRP**: a file where its users are (M7) | 41, 44 | S / high |
| DM2 Parnas | co-change, rebuild (D062, D071) | report: each module's "secret" (what changes only inside it) | 13 | S / low–medium |
| DM3 + DM22 Löwy | rebuild, co-change; misses the call rules (no sideways calls between managers, engines not calling engines) and file roles | **setting**: a strict layer, a sideways reference inside it costing like an upward one; file roles as input | 43 | M / medium |
| DM4/DM5 coupling/cohesion kinds | LCOM4 (D082); ED1 covers common coupling | report: control coupling (flag parameters), mutable module globals | — | M / low |
| DM6 layered | **built** (D153); misses a sideways rule, test uses, roles per file | extend D153: moving a callee down is rewarded like inverting the reference (R103) | 43 partly, 23 | S / high |
| DM7 clean architecture | consumer forbid lists (D069) price a class that can't load; library use per class (JVM); the Python reader drops external imports | **setting** `layer.<module>.forbid = <imports>`: a ground layer may not import a web server or a database, priced per file | 43 | S–M / high |
| DM8 hexagonal | vendor labels, misplaced, crossing (D048); contracts (D061); extension points (D100); extract a contract (D106) | **generator**: M5, inversion through a port/registry; report: an adapter without a port | 39 | M / high |
| DM9 screaming | — | report of package names | — | S / low |
| DM10 package by feature | feature scatter (D073), co-change | report: by-layer vs by-feature trees | 25, 26 | S / medium |
| DM11 C4 | "public, only its module uses it" (D095) | nothing new | — | S / low |
| DM12 DDD | labels are bounded contexts; allowed pairs are a context map | configuration: contexts as the label axis; aggregates are ED1 | 18, 31 | M / high via ED1 |
| DM13 GRASP | Information Expert as move-method (D125) | Indirection, Protected Variations are M5 | 39 | S / medium |
| DM14–DM21 | alike classes, contracts | stereotypes (entity/control/boundary) as role proposals; anemic models as a report | — | S / low each |
| CW1 team eras | teams today over a window (D064) | input: eras proposed in the survey for the owner to name | 29 | M / high on a multi-team build; none on a one-author one |
| CW2 surviving lines | — | team-term variant weighting surviving lines (`git blame`) | 29 | M–L / medium |
| CW3 fossil boundaries | — | report only, merge/realign candidates | — | S / high after CW1 |
| CW4 orphaned modules | bus factor from recent authors | report only | — | S / medium |

**CW as a cost term would backfire**: pricing boundaries against past teams preserves the fossils CW3 exposes. Past
teams should only remove the protection today's teams give a boundary: a diagnosis, not a target.

### Conflicts

- Layers (DM6, DM3) against features (DM10) and effects/contexts (ED1, DM12): horizontal against vertical; one
  module level follows one primary axis. Scope them: effects/contexts across labels, layers inside the core label
  (`layers` per label, not global).
- Modularity against any declared order: it pulls a file to its heaviest neighbours across roles (R098, R103); the
  owner's terms must outweigh it, or a move threshold absorb it.
- Löwy's volatility against package by feature: he rejects functional decomposition.
- Conway against vendor/context labels: row 29 (D136 sided with labels); the inverse Conway manoeuvre puts structure
  first.
- Stable-dependencies inferred from the graph against declared layers: ill-defined in a cyclic graph (D153).

### The owner's intent against inferred

| Configuration (intent) | Inferred, proposed by the survey | Inferred, used directly |
| --- | --- | --- |
| layer order and scope; strict layers | file roles (imports, stereotypes) | co-change, volatility |
| forbidden imports per layer | team eras | effects (ED1a) |
| contexts/plugins and allowed pairs | fossil boundaries | I/A/D; cycles and their feedback-arc weight |
| the registry M5 targets | contexts from effect clusters | unused imports (PY14) |
| the target style | | |

### The five changes, in order

1. **A displacement cost** (S, high): `displacedWeight` per atom outside its start module, state-based (a chain
   pays once, a move back is free): the review work a moved file costs, zero today, so a −0.3 move is proposed.
   Experiment: planted partitions with scrambled atoms, false moves of unscrambled atoms against restored ones at
   weights 0, 5, 10, 20; then the real run with it on.
2. **Roles per file, priced like misplaced labels** (S–M, high; DM7 + DM3 + DM16): external imports kept by the
   Python reader, `layer.<module>.forbid`, roles proposed from imports; separates "move the callee down" from "the
   callee belongs up" (row 43). Experiment: the real run with roles, count the core shuffles (target ≤ 3), assess.
3. **M5, inversion through a registry** (M, high; DM8 + DM13 + DM20): the only change aimed at row 39's real fix.
   Experiment: a layout test with a core file, a plugin and a registry atom; on the real run, count crossing
   references and assess the inversions.
4. **Cheap principle measures** (S, medium–high): I/A/D in the metrics; ADP as the feedback-arc-set weight (PY15,
   row 41); CRP as M7 (row 44). Experiment: the real run with M7, the attic moves gone and nothing agreed lost.
5. **Effects** (ED1a then ED1b; M, high on the JVM target): a report first, a term once assessed (D084's path).
   Experiment: tables written from two or more modules against the history (consolidated by hand later?), then the
   term at 0 and on.

Report only, not targets: CW1 with CW3.

## Graph algorithms against gda's search (2026-12-20)

An analysis of the plan's graph algorithms (GA1–GA8, M3, PY15) against gda's optimizer, from `Optimizer.kt`,
`Moves.kt`, `Layout.kt`, the synthetic experiments, the journal and the disagreements. Facts checked first: JGraphT
is not used (Tarjan is hand-written in `PackageCycles.components`); one trial delta costs about 0.1 ms on a large JVM
build (a step about 10 s over about 110 000 candidates); candidates are rebuilt every step; the stopping threshold is a
float-noise guard (`−1e−9 × |total|`); in R098, 13 of 25 moves gained under 12, and one file moved twice.

### The algorithms

| # | What it addresses | How it fits | Cost | Expected effect |
| --- | --- | --- | --- | --- |
| GA1 Leiden | move generation: communities inside a group instead of connected components | replaces `ClusterMoves.components`, optimising the cost's own RB modularity; cached per layout version | O(m) per pass; M (own code); no dependency | better cluster candidates (a shared helper no longer fuses two features); thin evidence, maybe row 38 |
| GA2 Louvain benchmark | diagnosis: how far greedy stops from the modularity optimum | a report line and an experiment | S | decides whether a stronger search is worth it; E007's end/planted column does this on synthetic data |
| GA3 Kernighan–Lin / FM | search: accept worsening steps, keep the best prefix | a new optimizer; gda's non-local terms make each step a full scan, so a bounded escape (k worsening steps, moved atoms locked) with replay to revert | each step a greedy step; M | lower cost possible, but a stronger search games flawed measures harder (rows 39, 41, 44); chains are hard to review |
| GA4 annealing / tabu | search, stochastic | a new optimizer, then splitting the end state into moves | ~10⁶ trials; M | least explainable; low |
| GA5 max-flow / min-cut | "the least to cut so X stops reaching Y": generator and diagnosis | atoms split in/out (capacity: the move price, ∞ when pinned), references as arcs (the per-reference price); source the core's entries, sink the plugin's classes; the source side a `Relocate`, the cut references an "invert these imports" list (M5's candidates) | Dinic, under 1 s per pair; M; no dependency | **high**: the change row 39's experts asked for; names what a cycle needs cut (row 41); MG5 needs it |
| GA6 METIS multilevel | a green-field layout picture | separate from the moves | L | low |
| GA7 label propagation / spectral | cheaper communities | GA1's place | S / eigensolver | not needed at 20k atoms |
| GA8 min-cost flow | — | no flow-shaped term found; DM6 is a linear-ordering / feedback-arc problem | — | a note |
| M3 two-move lookahead | search: joint gains without a generator per case | top K first moves (≈20), second moves on their atoms and neighbours only; `Layout.trial` restores itself, so it nests | ~1 s a step on a large build; M | report the pair as one move at its net destination: rows 36, 38, the file moved twice |
| PY15 merge-proof cycles | the cycle term's measure | a feedback arc set on the module graph is not merge-proof alone; either (a) measure one level below the modules, which a module merge leaves unchanged, or (b) charge the references of a minimum feedback arc set (Eades–Lin–Smyth, O(m)) | O(m) per trial, only when the weight is on; M | closes row 41; a heuristic's value jumps, so test its deltas |

### Where greedy is weak (from the journal)

1. It games measures counted per pair or arc (R095 row 39, R094 row 41, row 44): measure defects; a stronger search
   finds more of them, so measures come first.
2. It reports a path, not a destination (rows 36, 38; R098 moved one file twice; earlier moves set up later ones).
3. No stopping rule: gains of 0–10 fill reports (row 43).
4. Joint gains need a hand-made generator each time (ConsumerMoves, D068; copy ties, Q28).
5. Order matters under a move budget; ties go to generator order.

### The changes, in order

| # | Change | Why | Synthetic experiment |
| --- | --- | --- | --- |
| 1 | a significance rule; moves under it listed apart, not recommended | S; removes the tail (13 of R098's 25) | planted partitions unscrambled (every move a false positive) and scrambled (recall) |
| 2 | fix the gamed measures first: M6, PY15, M7 | rows 39, 41, 44 | planted back-edges closing a module cycle; per-pair against per-reference prices with scattered offenders |
| 3 | GA5 min-cut as a generator and an "invert these imports" section, feeding M5 | row 39's real fix | planted leak atoms holding every A→B reference: recall and moves needed, greedy against min-cut |
| 4 | chains reported as net moves; the local M3 lookahead | rows 36, 38 | a tied pair scrambled together, where moving either alone is worse |
| 5 | GA1 Leiden candidates, GA2 as the gauge; only then GA3 | better clusters; whether a stronger search pays | two packages joined by a shared helper, started as one |

### The significance rule

A move is recommended when its gain clears the larger of two hurdles, both from the cost and its data:

- **The price of doing it**: the references it rewrites (the moved atoms' references whose module pair changes, plus
  every importer whose import line changes; in Python every importer) times the smallest per-reference price in use.
  R098's move 21 rewrites about 15 references against a gain of 1.9. As a transition price in the search
  (`delta + w·E < 0`), path-dependent, so outside the state's cost.
- **The noise in the data**: resample the counts (edge weights as Poisson, commits with replacement), keep ~30
  resampled layouts in step, recommend only when the 95th-percentile delta is below 0. For modularity alone:
  noise ≈ `modularityWeight × √(references between the moved atoms and their old and new groups)`; R098's move 21:
  √6 ≈ 2.4 against its 1.9 gain.

The report then states each move's margin ("gain 1.9 against a hurdle of 15").
