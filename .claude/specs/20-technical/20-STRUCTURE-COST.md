# Structure cost

Preparatory work for structure optimization (R020): a number that says how well a project's code is grouped, and
which moves would lower it. Not implemented yet.

## Model

- **Atom**: a class. Classes are what moves; moving members between classes is rarely safe.
- **Edge**: a dependency a → b between two classes, read from bytecode, weighted by `w(e)`, the number of references.
- **Groups**: a fixed hierarchy, project ⊃ module ⊃ package ⊃ class. For each edge, `LCA(e)` is the smallest group
  holding both ends.
- **Total cost**: the sum of `cost(e)` over all edges. Lower is better.

## Cost function

```
cost(e) = 0                                                 if a and b are the same class
cost(e) = w(e) × levelBase^level(LCA) × sizeBase^size(LCA)  otherwise
```

| Term | Meaning | Default |
| --- | --- | --- |
| `level` | 0 for a package, 1 for a module, 2 for the project | — |
| `size` | the number of classes in the LCA group | — |
| `levelBase` | how much dearer each boundary is than the one below | 10 (1 / 10 / 100) |
| `sizeBase` | how much each extra class in the group costs | 1.02 (proposed; tune on a real project) |

Both factors grow exponentially: by level, so a dependency across modules costs more than one across packages; by
size, so an oversized group costs more than a small one.

`sizeBase = 1` disables the size factor and gives the level-only model. The size factor is what removes the trivial
optimum: with levels alone, putting every class in one package costs nothing.

| Group size | 1.01^size | 1.02^size | 1.05^size |
| --- | --- | --- | --- |
| 30 | 1.3 | 1.8 | 4.3 |
| 300 | 20 | 380 | 2.3 × 10⁶ |
| 5 000 | 4 × 10²¹ | 10⁴³ | overflow |

**Overflow**: a `Double` holds `sizeBase^size` while `size < 709 / ln(sizeBase)`, about 35 800 classes at 1.02.
Compute in log space if larger projects come up.

## Open questions

- **Project-level edges dominate.** The project group always holds every class, so its size factor is the same for
  every solution and huge: with 5 000 classes at 1.02, one cross-module edge outweighs any number of package-level
  edges. The optimizer would then only minimize cross-module edges. One option: take `size` as the classes in the
  two groups being joined just below the LCA (for a cross-module edge, the two modules), not the whole LCA. Decide
  before implementing.
- **Constraints on moves**: the module graph must stay acyclic (Gradle requires it); public API and entry points may
  be pinned.
- **Optimizer**: local search from the current structure (Fiduccia–Mattheyses style), one class move at a time,
  output as a ranked list of moves with their saving.
