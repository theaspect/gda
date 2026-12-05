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

Code: `Problem.kt`, `CostFunction.kt`, `Layout.kt` (the assignment and the incremental counters), `Optimizer.kt`
(`GreedyOptimizer`). Tests build problems with `ProblemDsl.kt` and `PlantedPartition.kt`.

- **Any number of levels.** Module / package / class is one case; a model can try 2 or 5.
- **Only atoms move**, one at a time. Moving whole groups (a package into another module) is a later step.
- **Size of a group** is the number of atoms in it.

## Cost

```
total = Σ_g  W_g × f(level_g, size_g)   +   Σ_g  h(level_g, exposed_g)
```

The sum runs over every group and every atom (an atom is the group at level 0).

### Edge term

`W_g` is the sum of the weights of the edges whose LCA is `g`: the smallest group holding both ends.

```
f(level, size) = 0                                    for level 0: an edge inside one atom
f(level, size) = levelBase^level × sizeBase^size      otherwise
```

Exponential in both level and size (D023). By level: an edge across modules costs more than one across packages. By
size: an oversized group costs more than a small one, which removes the trivial optimum of one giant group.
`sizeBase = 1` gives the level-only model.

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

| Parameter | Meaning | Default |
| --- | --- | --- |
| `levelBase` | how much dearer each level is than the one below | 10 |
| `sizeBase` | how much each extra atom in a group costs | 1.02 (proposed; tune on a real project) |
| `λ` | weight of the interface term against the edge term | 1 (proposed; tune on a real project) |

| Group size | 1.01^size | 1.02^size | 1.05^size |
| --- | --- | --- | --- |
| 30 | 1.3 | 1.8 | 4.3 |
| 300 | 20 | 380 | 2.3 × 10⁶ |
| 5 000 | 4 × 10²¹ | 10⁴³ | overflow |

**Overflow**: a `Double` holds `sizeBase^size` while `size < 709 / ln(sizeBase)`, about 35 800 atoms at 1.02. Compute
in log space if larger problems come up.

### Incremental delta

Both terms are sums over groups. Moving an atom changes `size`, `W` and `exposed` only for the groups on the two paths
from its old and new group up to their LCA, so a move's delta is computed from those groups alone, not from the whole
problem.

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

- **Top-level edges dominate.** The root always holds every atom, so its size factor is the same for every solution
  and huge: with 5 000 atoms at 1.02, one edge across modules outweighs any number of edges inside packages. One
  option: take `size` as the atoms in the two groups being joined just below the LCA, not the whole LCA. Decide by
  computing costs on a real project.
- **Declared visibility** (`public` but unused outside) could become a separate recommendation; it doesn't enter the
  cost.
