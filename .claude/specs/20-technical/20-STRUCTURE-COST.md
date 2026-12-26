# Structure optimizer

Preparatory work for structure optimization (R020): a number that says how well code is grouped, and the moves that
would lower it. Not implemented yet.

The optimizer is a general model, not tied to Gradle or bytecode, so it can be tested and experimented with on
hand-built and generated problems. An adapter (with R014) turns a real project into a `Problem`: classes become atoms,
packages and modules become groups, bytecode references become edges.

## Package `me.blzr.gda.optimize`

Pure Kotlin. It depends on nothing else in gda: no Gradle, no ASM, not even `me.blzr.gda.model`.

```
Problem
├── levels       names, lowest first: level 0 is the atom ("class"), then the groups ("package", "module", "project")
├── hierarchy    a tree of groups; Group(id, level, parent); the root is the one group at the top level
├── atoms        Atom(id) → its group at level 1
├── members      Member(atom, name), e.g. A.foo; every atom has at least itself as a member
├── edges        Edge(from: Member, to: Member, weight)
└── constraints  Pinned(atoms): never moved; AcyclicAt(level): the graph between groups of that level stays acyclic

CostFunction     the two terms below, with parameters levelBase, sizeBase, λ
Move(atom, to)   move one atom into another group at level 1
Optimizer        optimize(problem, cost) → Result(startCost, endCost, moves: [Move with its delta], atoms)
```

Code: `Problem.kt`, `CostFunction.kt` (`StructureCost`), `Layout.kt` (the hierarchy, the assignment and the incremental counters),
`Moves.kt` (`Relocate` and the candidate generators), `Optimizer.kt` (`GreedyOptimizer`). Tests build problems with `ProblemDsl.kt` and `PlantedPartition.kt`.

- **Any number of levels.** Module / package / class is one case; a model can try 2 or 5.
- **Moves**: `Relocate`, below (D030).
- **Size of a group** is the number of atoms in it.

## Cost

```
total = Σ_g [ node(level_g)  +  h(level_g, exposed_g)  −  μ(level_g) × (L_g − γ(level_g) × Dout_g × Din_g / m)
             +  W_g × f(level_g, size_g) ]
```

The sum runs over every non-empty group and every atom (an atom is the group at level 0). By default (D043) the
modularity term (μ, γ) carries the structure, the interface term `h` and the node cost are light, and the edge term
`W × f` is off; each is described below.

### Edge term

`W_g` is the sum of the weights of the edges whose LCA is `g`: the smallest group holding both ends.

```
f(level, size) = 0                                    for level 0: an edge inside one atom
f(level, size) = levelBase^level × sizeBase^size      otherwise
```

Exponential in both level and size (D023). By level: an edge across modules costs more than one across packages. By
size: an oversized group costs more than a small one, which removes the trivial optimum of one giant group.
`sizeBase = 1` gives the level-only model. `sizeMeasure = JOINED` passes the atoms of the two groups just below the LCA that hold
the two ends instead of the LCA's size (E004 in the journal: it splits every package into its own module).

### Modularity term (the default, D043)

`modularityWeight > 0` adds a reward per group at level ℓ ≥ 1: `modularity(ℓ) × (L − Dout × Din / m)`, its inside edges
(all of them, `L`) beyond those expected by chance given its atoms' summed out- and in-weights (Newman's directed
modularity, unnormalized). It has no trivial optimum either way: one giant group earns 0, singletons earn less.
`edgeWeight = 0` turns the edge term off. **The default since D043**, with the edge term off (E006, E007 in the
journal: it keeps packages where the edge term merges them).

The expected edges are weighted by a resolution γ per level (Reichardt–Bornholdt), `resolution × resolutionBase^(ℓ−1)`:
`L − γ × Dout × Din / m`. One γ for every level lays the same partition at every level; a γ falling with the level
(2 at packages, 0.5 at modules) recovers planted packages and modules both (E007).

### Interface term

`exposed_g` counts the elements inside `g` that something outside `g` references:

```
exposed(g) = |{ x ∈ g : some edge a → x has a outside g }|
h(level, exposed) = λ × levelBase^level × exposed
```

What counts as an element is set per level (`exposureUnit`):

| Level | Unit counted | Example |
| --- | --- | --- |
| atom (class) | `MEMBER` | methods and fields used from other classes |
| package | `ATOM` | classes used from other packages |
| module | `ATOM` | classes used from other modules |

This rewards narrow interfaces. Ten outside calls to one facade and ten outside calls to ten classes cost the same in
the edge term; the interface term makes the second ten times worse. Exposure comes from the graph, not from declared
modifiers: it measures the visibility that is actually needed.

### Parameters

| Parameter | Meaning | Default (D043) |
| --- | --- | --- |
| `modularityWeight` | weight of the modularity term | 1 |
| `modularityBase` | its growth per level | 1 |
| `resolution`, `resolutionBase` | γ at level ℓ: `resolution × resolutionBase^(ℓ−1)` | 2, 0.25 (2 at packages, 0.5 at modules) |
| `lambda` (`λ`) | weight of the interface term | 0.1 |
| `nodeWeight` | weight of the node cost | 1 |
| `levelBase` | how much dearer each level is, for the interface term, the node cost and the edge term | 2 |
| `edgeWeight` | weight of the level-and-size edge term | 0 (off) |
| `sizeBase` | the edge term's growth per atom in a group | 1.05 (D042) |
| `sizeMeasure` | the edge term's size: the LCA's or the two joined groups' | LCA |
| `pairPullCap` | a class pair's most pull in the modularity term, its references beyond it pulling nothing more (SL6, D195) | 5 |
| `utilityFanIn` | above this many referring packages, a class's references pull `utilityFanIn / packages` of their weight (SL6, D195; no effect yet) | 0 (off) |

| Group size | 1.01^size | 1.02^size | 1.05^size |
| --- | --- | --- | --- |
| 30 | 1.3 | 1.8 | 4.3 |
| 300 | 20 | 380 | 2.3 × 10⁶ |
| 5 000 | 4 × 10²¹ | 10⁴³ | overflow |

**Overflow**: a `Double` holds `sizeBase^size` while `size < 709 / ln(sizeBase)`, about 14 500 atoms at the default 1.05 (35 800 at 1.02). Compute
in log space if larger problems come up.

### Incremental delta

Both terms are sums over groups. Moving an atom changes `size`, `W` and `exposed` only for the groups on the two paths
from its old and new group up to their LCA, so a move's delta is computed from those groups alone, not from the whole
problem.

### Node cost (D031, D036)

Every non-empty group pays `node(level)`, by default `nodeWeight × levelBase^level`: the price of one edge at that
level; an atom pays `node(0)` = 1.
A new group costs it; a group that a move empties disappears and saves it. Without it nothing stops the optimizer
from creating ever more small groups.

## Moves (D030)

Moving one atom at a time gets stuck: moving one method of a tightly knit cluster turns its edges inside the cluster
into outside edges, so every single move costs more, even when moving the whole cluster would save. Hence one
general move:

```
Relocate(nodes, target)
  nodes:   any number of nodes of one level k: atoms (k = 0) or groups (k ≥ 1)
  target:  a parent at level k + 1, existing or new; a new one is created under an existing group of level k + 2,
           or as a chain of new groups (a new module → a new package → a new class)
```

Moving one atom is `Relocate({A}, p2)`; moving a package to another module is `Relocate({p}, m2)`; extracting is
`Relocate({methods}, a new class in package X)`.

- **New groups** get generated ids (`new-1`, ...); the report names them by place: "a new class in package X".
- **Emptied groups** are removed and listed in the result.
- **`Pinned`** holds atoms and groups in place: no move takes a pinned node, or a group holding one.
- **The delta stays incremental**: take the nodes' edges out of the counters, rehang the nodes, put the edges back;
  only the groups on the affected paths are recomputed.

Since every subset can't be tried, candidate generators propose moves, each pluggable:

1. **Atoms**: each atom into each level-1 group (today's move).
2. **Groups**: each group under each possible parent one level up.
3. **Clusters**: the connected components of each group's inside edges, each tried in the group where its outside
   users are, existing or new under the same parent. This catches a knit set of methods used only from another
   module. Community detection (Leiden) may replace components later (D032).

## Interfaces (planned, D033–D036)

An interface hides implementations: a client that depends on it is not bound to the module of the implementations.
The model should reward that where it pays, and penalize an interface for every class. It does so with no special
bonus, through the same cost:

- **Atom kind**: `CONCRETE` or `ABSTRACT` (an interface or an abstract class).
- **Edge kind**, each with a weight multiplier in the cost function (D033):

  | Kind | From bytecode | Multiplier by default |
  | --- | --- | --- |
  | `CALL` | a method call, a field access | 1 |
  | `INHERIT` | `implements` / `extends` | 1 |
  | `INSTANTIATE` | `new A()`: explicit wiring | 1 |
  | `DYNAMIC` | an instance found by dynamic lookup (ServiceLoader, a DI container) | 0 |

  An edge to an interface is priced by where the interface lives, not where the implementations do. Dynamic lookup
  is invisible in bytecode: the adapter must recognize it (a ServiceLoader file, DI configuration).
- **Atoms pay too**: the group cost of D031 applies at level 0, so a new interface costs 1 (D036).
- **No abstraction bonus** (D034): an edge to an abstract atom costs the same as any other. Revisit after experiments.
- **Two moves** (D035):
  - `ExtractInterface(impls, target)` creates an abstract atom `I` with the members that every implementation has
    and that are called from outside; redirects the clients' `CALL` edges to `I`; adds an `INHERIT` edge from each
    implementation to `I`; places `I` under `target`, existing or new. `INSTANTIATE` edges stay: someone still
    creates the objects.
  - `InlineInterface(I)` undoes it; it finds interfaces in existing code that don't pay for themselves.

Worked example: levels cost 10 / 100 / 1000, `sizeBase = 1`, `λ = 1`, a node costs `levelBase^level`. `Client` in
module app calls `A.run` and `B.run` of module impl; `Main` in app creates A and B.

| Variant | Edges | Interface | Nodes | Total |
| --- | --- | --- | --- | --- |
| No interface | 4000 | 224 | 0 | **4224** |
| `I` in a new api module, explicit `new` | 5000 | 334 | 111 | 5445: worse |
| `I` in the api module, dynamic lookup | 3000 | 112 | 111 | **3223**: better |
| No interface, 5 clients | 12 000 | ... | 0 | ≈ 12 200 |
| `I`, explicit `new`, 5 clients | 9000 | ... | 111 | ≈ 9 400: better |
| An interface for one class | + one `INHERIT` edge | + 1 | + nodes | always worse |

An interface for a single class only retargets the same client edges and adds an `INHERIT` edge, a node and an
exposed element. One for two implementations wins once it hides the wiring or serves enough clients, each holding
one edge instead of two.

## Declared dependencies (planned, D037–D041)

A second layer next to the class graph: what each module **declares** (module → module or external module, `api` or
`implementation`), against what its bytecode **uses**.

- **Optimization depth is a run setting** (D037), not a property of the code: a first quick run looks at modules
  only; a deeper one (packages, classes, methods) costs more. The adapter collapses the levels below the chosen depth.
- **Rules for declarations** (D038), deterministic, as R009/R010:
  - used directly but only arriving transitively → declare it;
  - declared but not used directly → remove it; if the classes it brings in need it, it still arrives transitively;
  - its types appear in the module's public API → `api`, otherwise `implementation`.
- **External modules** (D039) are pinned groups of pinned atoms: their classes never move, but edges to them count,
  so moving a class that uses a library into a module without it needs a new declaration. What can change is which
  module declares a library, or dropping it. Every declaration costs something in the optimizer.
- **Dragged dependencies** (D040): a module pays for what sits on its compile classpath beyond what it uses directly.
  An interface whose signatures reference types of module X drags X onto every client's classpath, even one that calls
  a single method; this term makes `InlineInterface` (depend on the class directly and drop its `implements`) win
  exactly when the interface drags in more than it hides: the interface segregation principle.
- **`SplitInterface(I)`** (D041), next to D035's moves: split `I` by what each client uses, the interface segregation
  principle proper.

## Optimizer

The first implementation is greedy local search from the current structure: apply the allowed move with the most
negative delta, repeat until no move improves or a move limit is reached. The `Optimizer` interface lets a
Fiduccia–Mattheyses style search (one that accepts worsening moves to leave a local minimum) or simulated annealing
replace it later.

## Testing and modeling

- **Kotlin DSL** builds problems in tests:
  ```kotlin
  problem(levels = listOf("class", "package", "module", "project")) {
      group("m1") { group("p1") { atoms("A", "B") } }
      group("m2") { group("p2") { atoms("C") } }
      edge("A.foo", "C.bar", weight = 3)
  }
  ```
- **Planted-partition generator**, seeded: build an ideal structure (dense inside groups, sparse between them),
  scramble some atoms, check that the optimizer puts them back.
- **Invariant**: after every move, the incrementally tracked cost equals the cost recomputed from scratch.
- **Hand-checked costs**: small problems whose total is worked out by hand in the test.

A text scenario format and a CLI command come when experiments need them.

## Methods as atoms (later)

The model doesn't fix what an atom is; the adapter chooses. With levels `method / class / package / module`, methods
and fields are the atoms and classes are level-1 groups. A method whose best move has a negative delta is one that
belongs elsewhere: the "forgotten" method that was never extracted (feature envy).

- **Static methods** depend only on their parameters and what they call, so they move freely.
- **Instance methods** carry edges to the fields of their class (fields are atoms too); moving one pays for those
  edges, and moving it may need the object passed in. The adapter may pin them or let the cost decide.
- **The optimizer can't create groups**: splitting a class needs an empty target class to move into. Spare empty
  groups in the problem are one way.

- **Lambdas** (the user's note, 2026-12-06): a lambda in a Kotlin chain (`map`, `filter`, any `inline` function)
  leaves no trace, its body inlined into the caller; a Java stream lambda or a non-inline one becomes a synthetic
  method of the same class (`lambda$run$0`) through `invokedynamic`; one passed out as a parameter looks the same,
  and only a data-flow analysis of where the `invokedynamic` result goes tells it apart. With classes as atoms all of
  them stay in their class; with methods as atoms, an escaping lambda is a movable unit and a chain lambda is not.

## Ideas from the first real runs (2026-12-06, not yet designed)

- **API modules isolate implementations.** A `*-api` module exists so clients don't see the implementation; moving
  classes out of it (R001: `svc.api` classes from `:svc-api` to `:lib-vendorc`) breaks that intent, which the cost
  doesn't know. Needs a rule for such modules (Q29).
- **Rebuild cost** (D044). A class that changes often, inside a module many others depend on, recompiles most of
  the project on every change (the user on `:lib-rules`: concrete clients next to the shared DSL). A separate history
  analyzer reads the git log into per-class weights; the cost weighs each class's change frequency by the modules
  depending on it, transitively, rewarding volatile code split out.
- **Duplication instead of a dependency** (D045). Sometimes a dependency is incidental and situational, and the
  right move is to copy a class rather than depend on it, as DTOs are made to keep database infrastructure out of a
  client. A `Duplicate(atom, into)` move: the copy takes the edges of the users in `into`, the original keeps the
  rest; it pays a node and a maintenance cost.
- **Vendors as extensions** (the user, Q33). VendorA and VendorB should be like extensions of a vendor-neutral core:
  vendor-specific code in core modules, and core modules depending on vendor modules, should cost. R001's move 1
  shows why: 36 `endpointcheck` classes went to `:lib-vendora-vendoramaps`, their heaviest user, so `:lib-services` and
  `:lib-dump` would depend on a vendor module. Needs a way to mark modules and classes as core or vendor-specific
  (by name, package or configuration) and a term for the wrong direction.
- **Dead code** (the user, Q37, Q38). Code nothing uses should be found, and deleting it rewarded. Static analysis
  can't see every use, so: roots (entry points) are classes called from outside our code (Micronaut `@Controller`,
  `@Scheduled`, `@EventListener`, function beans; AWS Lambda `RequestHandler` implementations; `main` methods;
  classes other projects take, as the sibling project's; an explicit list in the run configuration for what only runtime shows); a
  class is reachable through edges from a root, and an implementation is reachable when its interface or superclass
  is (dynamic dispatch, conservatively); the unreachable are candidates, listed in the report and reviewed before any
  `Delete` move earns a reward. Reflection, class names in configuration files, Jackson DTOs and Micronaut
  introspection can hide uses. Needs the bytecode reader to keep annotations.
- **Vendor boundaries** (R003, R006): vendors by keyword per run (any CamelCase word of the name), overridable per
  class, with allowed pairs (`vendora>vendorc`); priced, never banned (Q36): `misplacedWeight` per class sitting
  where its labels don't belong (a core class in a vendor module, a vendor's class in core or another vendor's),
  `crossingWeight` per unit of weight from a core module to a vendor's or from one vendor's to another's. A module a
  move creates takes the labels its classes share.
- **Module dependencies cost** (`dependencyWeight`, per distinct arc between two groups at a level), so a move that
  makes three more modules depend on a target pays for it.
- **Swap, not rename**: when nearly all (> 80 %) of a module would move to a new one, the few left move out instead.
- **Scope**: the whole build is read; projects outside `include` stay frozen but their uses count; classes frozen
  code refers to are pinned; a class name defined in two projects is two atoms (`name@:project`), each reference
  resolving to its own project's copy, then to a dependency's.
- **Build capabilities** (from the API-module investigation, Q39): a class needing an annotation processor
  (`@MappedEntity` needs Micronaut Data's; `@Singleton`, `@Controller`, `@Introspected` need Micronaut's) can only
  live in a module whose `kapt` configuration has it. R001 moved an entity into `:svc-api`, which has none.
  Readable from Gradle (each module's `kapt` dependencies); not yet modeled.
- **Applications, the idea above entry points** (the user). An entry point is a class called from outside our
  code; an application is a module holding entry points, deployed whole (a service, a CLI, a Lambda). Entry points
  stay in their application (`pinEntryPoints`), and nothing depends on an application: `applicationArcWeight`
  prices every dependency on one, so a library two applications share (`:lib-dump`, used by `:svc` and
  `:admin-svc`) doesn't fold into either. Applications are the modules holding an entry point, unless the run lists
  them (`applications`).
- **A parallel search** (the user, Q40, for later). Each step's candidates are evaluated independently, so they
  split across cores: one `Layout` copy per thread (a delta mutates and restores its layout), the best move applied
  to every copy afterwards. Close to linear in cores; R006–R007 take 6–10 s a move on one.
- **Terms for real builds** (D047–D058), all off by default (0) and set per run:

  | Parameter | Prices |
  | --- | --- |
  | `misplacedWeight`, `crossingWeight`, `crossingArcWeight` | vendor bounds (D048) |
  | `dependencyWeight` | each distinct module dependency (D049) |
  | `libraryWeight`, `processorWeight` | libraries a module would have to add, by size; missing processors (D046, D052) |
  | `applicationArcWeight` | each dependency on an application (D053) |
  | `foreignEntryWeight` | each entry point an application drags in from another module (D054) |
  | `draggedWeight` | each class an application drags onto its classpath (D055) |
  | `contractWeight` | a contract leaving its api module, or a non-contract inside one (D061) |
  | `rebuildWeight` | each change of a class times the test suites it reruns; history from `historyDays` of git (D062) |
  | `teamWeight` | each commit to a module by a team other than its main one; teams as `team.<name>` (D064) |
  | `coChangeWeight` | each commit that changed two classes now in different modules; `coChangeMaxFiles`, `coChangeMin` (D071) |
  | `subtreeTieWeight` | each class referring to a class of its own package or one above it, the two in different modules (D132) |
  | `featureScatterWeight` | each module a task's commits touch beyond the first; `taskPattern` (D073) |
  | `newModuleWeight` | each module a move creates (D078) |
  | `cycleWeight` | each module dependency on a cycle, counted from the edges alone (D148, D150); a one-module build's package dependencies (D173) |
  | `upwardWeight` | each unit of reference weight from a module to one of a higher layer; `layers` (D153) |
  | `displacedWeight` | each atom outside its start module (D155); its start package in a one-module build (D173) |
  | `liftedWeight` | each atom in a higher listed layer than its start's (D160, D168) |
  | `forbiddenImportWeight` | each atom in a group forbidding one of its imports (M10, D175) |
  | `effectReadWeight`, `effectWriteWeight` | each class reading, writing, a table from outside its entity's group (ED1c, D177) |
  | `splitPackageWeight` | each module beyond the first holding a package's classes (D185) |
  | `draggedBeanWeight` | each bean an application drags in, on top of `draggedWeight` (D085) |
  | `foreignVendorWeight` | each vendor class in another vendor's module, on top of `misplacedWeight` (D086) |
  | `repositoryMoveWeight` | each class in a module of another repository than its own; repositories as `repository.<name>` (D087) |
  | `copyTieWeight` | each identical copy another repository keeps of a class not in a module it imports (D093) |
  | `missingLibraryWeight` | each library a module needs directly and lacks in any version (D099) |
  | `classSplitWeight` | each extra module a split class's parts sit in; classes split with `splitClasses` (D101) |
  | `splitScopeWeight` | each class (caller or test) a split makes change, once split (D102) |

  Run settings beside them: `pinEntryPoints`, `applications`, `wraps` (D056), `threads` (D057); tests are read as
  external uses (D058). `consumer.<name> = classes` models a planned extraction for another service (D065): a frozen,
  empty application module using those classes, priced by `draggedWeight` and `foreignEntryWeight`, and by
  `consumerApplicationWeight` per application in its reach, however indirect (D067). `consumer.<name>.modules`
  (published) with `consumerOutsideWeight`, and `consumer.<name>.copies` for the classes it copied (D068);
  `consumer.<name>.forbid` with `consumerForbiddenWeight` for the classes it can't load (D069).
- **Metrics** (D070): plain counts with no weights, for comparing a build before and after a pull request:
  `optimize --metrics [--baseline <file>]`, and a before/after table in every report.
- **Classes another project uses** stay where they are: `pin` in a run. `the sibling project` takes 14 classes of a shared library as an
  artifact (R002).

## Compared with coupling and cohesion metrics

| Metric (where) | What it counts | In this model |
| --- | --- | --- |
| CBO, coupling between objects (CK; PMD, Sonar) | distinct classes a class uses or is used by | the edge term, but weighted by references, per boundary level |
| Ca / Ce, afferent and efferent coupling (Martin; JDepend) | distinct outside classes depending on a package / it depends on | the interface term counts the inside elements used from outside, not the outside users |
| Instability `I = Ce / (Ca + Ce)`, distance from the main sequence | which way dependencies point | not modeled; only `AcyclicAt` looks at direction |
| LCOM, LCOM4 (CK; Hitz–Montazeri) | methods of a class sharing no fields; LCOM4 > 1 means the class falls into parts | implicit: inside edges are cheap and the size factor punishes big groups, so loose parts pull apart once methods are atoms |
| Feature envy, ATFD / LAA (Lanza–Marinescu) | a method using another class's data more than its own | a method atom with a negative move delta |
| Move-method suggestions (JDeodorant) | distance of a method to each class by shared entities | the same question, answered with a global cost |

Linters measure one unit at a time against a threshold and say what is wrong. This model scores the whole hierarchy
with one number and says which move fixes it, and by how much; across levels, a move that helps a package but hurts
a module shows up as a net cost.

## Open questions

- **The cost favors merging.** On the planted-partition test the cost then default (levelBase 10, sizeBase 1.02) ended at 9 163, below
  the planted layout's 12 049: it merges planted packages and even modules. Every group costs a node, an edge between
  groups costs more than one inside, and the size factor only bites on edges whose LCA is that group, so a group with
  little own `W` (a module whose packages don't talk to each other) has nothing arguing for it. Options: a larger
  `sizeBase`, the size factor on every edge inside a group rather than only its own, or pinning groups that exist for
  other reasons (deployment). First experiments: E001, E002 in the
  [research journal](../60-research/10-JOURNAL.md): `levelBase = 10` never keeps the planted packages, `levelBase = 2`
  with `sizeBase` 1.05–1.1 always does, on synthetic data.
  E003 then showed that this holds for one generator shape only: with packages of varied size or three edges
  between packages, no setting keeps the planted layout. The joined size (`SizeMeasure.JOINED`, E004) splits every
  package into its own module instead. A cost relative to a null model (modularity) is the next candidate.

- **Top-level edges dominate.** The root always holds every atom, so its size factor is the same for every solution
  and huge: with 5 000 atoms at 1.02, one edge across modules outweighs any number of edges inside packages. One
  option: take `size` as the atoms in the two groups being joined just below the LCA, not the whole LCA. Decide by
  computing costs on a real project.
- **Declared visibility** (`public` but unused outside) could become a separate recommendation; it doesn't enter the
  cost.
