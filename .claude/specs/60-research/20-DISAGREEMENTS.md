# Disagreements

The assessment agents' Disagree verdicts (and Partly ones naming a model gap), by the knowledge the model lacked:
the most valuable output of the research, each one a reason the cost model changed. Anonymized; the verdicts
themselves are in the private triage file. Newest kinds last. A contribution from another build adds rows here
(the skill's phase 4).

| # | What the move did | What the model missed | Closed by | Confirmed |
| --- | --- | --- | --- | --- |
| 1 | Moved a holder of compile-time constants away from their users | Inlined constants leave no bytecode trace | Read from the sources (D075) | R021 → R031 |
| 2 | Moved a class whose enum entries others use by `.name` | An enum entry's name is inlined too | Enum `.name` read from the sources (D075, Q11) | R034 |
| 3 | Tied every class of a file to a constant only one of them used | A file's uses credited to all its classes | Credit the file's main class (Q11) | R034 |
| 4 | Moved a class whose companion constant another module imports | `Holder.Companion.CONST` unread | Companion constants read (Q16) | R037 |
| 5 | Moved a Kotlin file facade alone, splitting a file | A facade whose file has no same-named class | A facade folds into its file's class (Q17) | R038 |
| 6 | Moved a class declared in its user's file; an `internal` member broke it | A source file is the unit of a move | A file's classes are one atom (Q22) | R042 |
| 7 | Moved the only implementation of an injected interface into an application | A runtime tie through dependency injection | A use from the injecting module, along compile dependencies only (D089) | R038 |
| 8 | Chained core code and four vendors' classes into a fifth vendor's module | Misplacement all-or-nothing | A vendor's class in another vendor's module costs more (D086) | R035 |
| 9 | Moved a bridge class (named after one vendor, working on another's records) | A label by name | `vendor.class.<class> = core` (configuration) | R039 |
| 10 | Pushed small classes of a vendor-named package out of the vendor's module | A package segment starting with a vendor keyword | Such packages labelled (D090) | R041 |
| 11 | Put a vendor package into a new module while the vendor's module fit | Package moves never offered the vendor's module | Vendor homes offered (Q10) | R036 |
| 12 | Held agreed moves back with a bean price | Beans an application uses are its own business | Only beans no application reaches cost (Q9) | S008 |
| 13 | Kept one class with features it merely changes with | Co-change weight too strong | Weight 10 → 3 (configuration) | R031 |
| 14 | Valued a copied class's publication at a hundred times its worth | A copy priced as a use: the original's whole module closure per application | A tie priced per copy (D093) | R043 → R044 |
| 15 | Kept the sibling reaching a library through a copy of an unpublishable class | A tie to an original the sibling can't take | No such tie (Q27) | R044 |
| 16 | Moved contract-like classes into applications instead of publishing a copied original | The move publishing the original never generated | Tied originals offered the imported modules (Q28) | R044 |
| 17 | Published a copied class to one module, replaced the copy from another | Copy and original priced apart | A copy free only joining its original (D093 amended) | R045 |
| 18 | Moved an entity out of its domain module (both repositories) | A convention the cost can't see | `pinAnnotations` (D097) | R046 |
| 19 | Moved command-line subcommands into a library without their framework | A framework used through annotations only | Annotation jars counted (D096); by meaning entry points: the command annotation a default entry point | R047 |
| 20 | Moved a vendor package into a module a move created, then classes after it | Tests' uses counted as a runtime dependency: the vendor module seemed to drag into every application (+16 272) | Tests' uses out of the applications' reach (D098) | R049 |
| 21 | Moved the core's own sync metadata to a vendor module | A label from the package name only | `vendor.class.<class> = core` (configuration) | R048 |
| 22 | Moved classes inside the sibling into a module lacking libraries they need | Four libraries the target module lacks (checked: not even transitively), priced by size only (+51) | A price per missing library (D099) | R050 |
| 23 | Took a repository a library's own test uses out of the library | A test use costs one dependency, never more, even pointing against the main direction | Open (Q32) | — |
| 24 | Moved a helper for a stub application whose build file declares the library anyway | An application's closure from code references only; every foreign entry point counted as waste | Open (Q33) | — |
| 25 | Moved a constants object or a tiny private holder alone, away from its package's services, for the vendor term | A package's cohesion: nothing priced a class leaving the classes of its package that use it | The package tie (D132) | R079 → R082 |
| 26 | Pulled classes toward a catch-all parent package and fought vendor parsers through their framework's base package | A parent package is as often a hub or a framework as a feature's home | The tie same package only, no subtype-to-supertype pair (D132 amended) | R081 → R082 |
| 27 | Credited no savings to the move ending a module's last use of a client another module re-exports | A declaration used through `api` exports looked dead and held forever | Re-exported declarations hold while the use lasts (D129) | R079 → R080 |
| 28 | Pulled a vendor's planner out of the vendor's module toward an all-vendor package under a neutral name | A vendor label read from names only | Open: labels from content (plan Q71) | — |
| 29 | Moved a neutral class into its owners' vendor module on the team term alone | Ownership isn't vendor | Open (plan Q72) | — |
| 30 | Moved an interface below the module defining its parameter's type | A Kotlin typealias leaves no reference in bytecode (twice: R036, R085) | Open: typealiases from Kotlin metadata (plan) | — |
| 31 | Moved a package its owner keeps general on purpose into its only user application | A placement decision written in the owner's specs | A pin (configuration) | — |
| 32 | Credited a library leaving applications when its users moved | Every module declares it through a convention plugin | Convention libraries weigh nothing (D140) | F045's worktree check |
| 33 | Labelled a core registry's members with the vendor they configure | A class's family: a core base many classes extend | D135 amended | — |
| 34 | Split four classes of the sibling's application into a new module | The sibling's application failed to compile; its users were unread | Open (plan Q104) | — |
| 35 | Moved a health-indicator bean from the shared library into one application | An entry point reached through a library's abstract base class | Open (plan Q105); `entry.supertypes` meanwhile | — |
| 36 | Moved a split part to an application on the way to its vendor module | The greedy path's first step names the wrong target | Open (plan TODO: report the net of a chain) | — |
| 37 | Moved a class's spec with a split part that the spec doesn't test | A split part inherits the whole class's tests | Open (plan TODO) | — |
| 38 | Moved a vendor-neutral service with its vendor's helpers, then back | A group move carrying a member the next move takes back | Open (plan TODO) | — |
| 39 | Gathered the files reaching into a plugin into a module that already depended on it, or merged two modules | A per-(module, plugin) price falls when offenders concentrate; the fix the architecture asks for (a registry service instead of the reference) is no move | Configuration: the pair price off, the plugin bounds priced per reference (R098); plan M6, M5 | R098, R103 |
| 40 | Moved a package's `__init__.py` out of its package (a docstring-only file every plugin carried) | A Python package's `__init__` runs on every import of the package: it can't move; the reader drew no reference from `import pkg.mod` to it, so it looked unused | Pinned (D154) | R096, R102 |
| 41 | Merged modules on a cycle to remove the dependencies between them | A cycle term counting module arcs rewards merging, whatever is counted | Open (plan PY15); the term off meanwhile | — |
| 42 | Kept a plugin's helper in the core when its only user is the plugin | A label from the file's name: a file named neutrally that only one plugin uses gets no label | Configuration (`vendor.class`); plan: labels from users | R097 |
| 43 | Shuffled files between the core's own packages (the data folder into the ground package, the formatters into the store, the settings page into the job queue) on modularity alone | The roles inside one label: a ground every part stands on, the store above it, frames on top. With the start's cycle tolerated and the cycle term off, an upward reference costs nothing | A layer order (D153) and the roles the architecture names as configuration (pin, freeze); plan M10 | R103 → R111: 16 → 0 |
| 44 | Parked a file the plugins carry without using in a leaf module nobody depends on (a source's throttle in the transitions' module) | The `dragged` gain needs no tie to the destination: any module no application reaches is a free attic | `dragged` off for a Python project (it loads what it imports, ships whole); plan PY17, M7 | R108 |
| 45 | Moved a whole file where part of it should move (a settings catalog to the core, a summary and its one import out of the store) | A file's parts: its functions by cohesion, by the import only one of them needs, by their users | Partly: cohesion and upward-import splits (D158, D159); by users open (PY16c) | R112–R117 |
| 46 | Moved a shared helper to an unrelated module, then on with its caller (three moves for two destinations) | Greedy steps judged one at a time; a chain where net moves were meant | Each move names its chain and the net change (D170); the lookahead open (M3) | R115 → R127 |
| 47 | Counted a dependency gone that the code still has: a command called through `getattr` and by its command line in a job list | References by name in strings and attribute lookups | `getattr` lookups as references (D166); command lines in data as command references (D171) | R115 → R127 |
| 48 | Put a shape the modules implement (argv options, the card contract) with its largest caller | The role of a manifest's shape: beside the registry | Open (plan M10); the moves are Partly | R115 |
| 49 | Proposed a move the code can't make yet: the model catalog into the core, rewarded by an upward import elsewhere | A catalog that names every module's models in data; the fix is each module declaring its own | Configuration (its home pinned, as the architecture names it) | R117 |
| 50 | Lifted a file up the owner's layer order to escape its own upward import (an address helper of the ground into the store, for one constant) | The owner's layer order as a place, not only a direction of references; the cut of the one import as a change | A lift price (D160); the cut as a move kind open (plan M11) | R120 → R121 |
| 51 | Moved a split file's rest after its part, then rejoined them: the whole page into the runner by a chain the split's refund paid | Where the page belongs (the viewer); chains reported as net moves | The pin keeps the file, the part moves (D162); net moves open (M9) | R119 → R120 |
| 52 | Moved a catalog part whose module-level builder, constants and sibling tables stayed behind | Module-level statements rebinding a moved name; what the part's other users read beside it | Module-level statements under their name (D164); private reads and tables read together (D165) | R122 → R124 |
| 53 | Moved a whole function where only the statements using its one upward import should move | Splits below the function: by statement, by the keys each caller reads | Split Phase reported: the statements and dict entries using the import (D172) | R122 → R127 |
| 54 | Moved a file out of a large package into a small one it has no tie to (one-module build, package depth) | Package roles; modularity's size penalty alone rewards leaving a big package | Package layers (D173) and resolution 1 at packages | R129 → R132 |
| 55 | Pulled a reusable analysis into the package of the command calling it | A composition root calls everything and attracts everything | Package layers with the commands on top and the lift price (D173) | R129 → R132 |
| 56 | Merged a whole package into one using it, then into another | Package roles; a package's existence as a decision | Package layers (D173); the last merges into the data model priced by its role (D175) | R129 → R137 |
| 57 | Pulled a hub out of its own package into a near-empty one | The size penalty outweighs the hub's internal references at package resolution | Resolution 1 at packages | R129 → R132 |
| 58 | Made a new package of files sharing only a caller, gaining less than its listed alternatives | The cluster generator doesn't compare with existing packages | A single file offered a new package (D174); two new packages still merge for the node term alone | R129 → R133 |
| 59 | Moved a file down into a ground package because that is all it imports (a renderer into the data model, analyses reading source text into the cost model) | A package's role (plain data, the general model), which the imports don't show | Roles as configuration: forbidden imports, packages of contracts (D175) | R132 → R137 |
| 60 | Moved the MCP server into the Python reader | The run's layer order was wrong: the server starts gda by name and uses no command | The configuration: the server's package beside the Python reader | R132 → R133 |
