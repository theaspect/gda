# Questions

Every question asked of the user, with the answer and where it went. Numbers are unique across conversations
(CLAUDE.md); newest first, so the latest questions are at the top. Questions asked before numbering started (2026-12-06)
come last, unnumbered.

## Numbered

| # | Question | Answer | Led to |
| --- | --- | --- | --- |
| — | (2026-12-26) The metafile renderers win from their own module, but gda doesn't see the service tie: how do we take them out? | "а этой связи gda не видит. На деле выиграют рендеры - как это вынести?" | Checked in the sources: `hemf` + `hwmf` (68 files) have no imports to or from the rest of the scratchpad; the service registration is the only tie. The private finding P004 revised to a module the scratchpad requires transitively, ready to verify; plan SL1 amended with these facts and what to build |
| — | (2026-12-26) The ten references into HSSF were found by hand from closures, not proposed by gda: what does gda need to propose them? | "что нам нужно сделать чтобы это предложить?" | Plan M8 amended: a cut alone changes nothing at module level and HSSF's move alone is held back by the cut references, so the candidate is the pair; a diagnostic (`--try cut:`) first, then a min-cut generator with references priced by kind |
| Q125 | (2026-12-26) The library is public: may it be named in gda's commits instead of "a large open-source library"? | "125 да, кстати kept и сам gda тоже" | Apache POI, kept and gda may be named, with their modules, packages and classes; people stay private. CLAUDE.md *Named targets*; their term lists moved to `runs/privacy/public/`, outside the pre-commit hook |
| — | (2026-12-21) Assess the gathering enums and link them to moves; look the other way too: sealed types that should evolve, interfaces that should become enums; every one of the four shapes judged for a change into every other | "да сделай. имеет смысл в обратную сторону тоже смотреть сеалед классы которые возможно стоит эволюционировать, интерфейсы которые превратить в энам. т.е. все 4 вида имеет смысл оценить в трансформацию во все другие виды." | D182, F13: the *Variant shapes* section; R153 and its assessment |
| — | (2026-12-26) Analyze a large open-source library that just released a new major (its spreadsheet part in view); it ships a core module and a lite schema module beside the full one: is there a better split? Pull the repositories and run the analysis while the owner is away | "давай замахнемся на большой опенсорсный проект ... может есть более лучшее разбиение. я отойду а ты спулль необходимые репозитории и проведи анализ"; "возьми мой форк и обнови его"; "и работай в нем он для того и создан" | The owner's fork updated from upstream, a release tag checked out detached; R155–R159; D184; the survey's include fix; private findings |
| — | (2026-12-26) A new JDK only from Amazon Corretto, never Temurin (the owner: Temurin was recently compromised; unverified) | "temurin недавно взломали и если качать новое то только коретто амазон" | CLAUDE.md Safety; a memory; plan CI1 uses Corretto |
| — | (2026-12-21) Rewrite the old history too and force-push | "перепиши старую историю и сделай форс пуш" | Two lines naming the sibling by its short name (a code comment's example, a journal entry) rewritten in all 287 commits; history scans clean; force-pushed with a lease |
| — | (2026-12-21) A pre-commit hook | "i want some kind of hook on pre-commit" | D183: `scripts/hooks/pre-commit`, the privacy scan and private short-name patterns |
| Q124 | (2026-12-21) An unpushed commit named the Gradle target by its short name: rewrite the unpushed commits, push as is, or wait? | Rewrite, then push | The ten unpushed commits rewritten (filter-branch, the one line), pushed; D183 |
| — | (2026-12-21) Push everything, don't build yet | "push everything but don't build yet" | Pushed after the history scan; CI1 stays planned |
| — | (2026-12-21) A CI build as a to-do, releasing only from tags | "as a todo write a ci build but release only tagged" | Plan CI1 |
| — | (2026-12-20) Find enums gathering things of different modules, which beans and interfaces would split: a path to decomposition; tell them from a normal isolated enum; strategies: sealed interfaces, beans, several enums | "поищи на предмет таких энамов которые можно распилить на бины и интерфейсы что даст путь к декомпозиции ... подумай как сделать детектор который отличит от нормального изолированного энама"; "ну и разные стратегии"; "сеалед интерфейсы бины насколько энамов и прочее" | D181, F12: the *Gathering enums* section; R152 |
| Q123 | (2026-12-20) The job type enum: in the shared core (opened for extension) or each service its own? | "у [the sibling] свои джобы, и как аккуратно разнести энам не очень понятно"; "непонятно так же как разнести энам по отдельным модулям если они будут изолированы" | Each service its own; proposed in a private finding: an interface in the core, a registry resolving the stored id, each module an enum implementing it (Kotlin's sealed types can't span modules) |
| Q122 | (2026-12-20) Which classes make the shared job implementation (entity, status, repository, launcher, service, controller)? | "похоже на ядро, но у нас джобы описываются отдельно как реализации. у каждой джобы есть ссылки на тип джобы, дженерик данные, возможно имеет смысл вынести базовый контроллер" | R151: the core with the base controller as a planned consumer (D068); the jobs stay implementations |
| Q121 | (2026-12-20) The sibling service writes the job table too: (a) the job module published and the sibling takes it as an artifact, (b) the sibling writes through the target's API, (c) leave it | (a) is the goal; "[the sibling] живет в своем собственном окружении с независимой бд и [the job code] там просто копия которая уже разошлась ... на будущее нужно будет заменить на единую имплементацию которая как раз будет возможна при вынесении модуля [джобов]"; "даже если таблицы называются одинаково не значит что это одна и та же таблица"; "a) да конечная цель такая. но таблицы у модуля свои" | D179: effects only from the target's own modules; the drifted copy is a future consumer of the job module |
| Q120 | (2026-12-20) The target structure: a core module (ids, enum dictionaries, history, API log) below, feature modules (jobs, clients, projects…) above, each with its entities, repositories and writing services? | "пока не знаю, сам домен может остаться просто из него нужно обезжирить вынесение слабо связанных кластеров"; build ED1k and ED1l | ED1k recast: the domain module stays the core, its weakly coupled clusters leave above it |
| — | (2026-12-20) Go on; the Gradle target's repositories are partly split already; split its domain module, a dump; job handling into a module of its own with its entities and repositories | "да продолжай. для [the target] уже репозитории частично разделены. и хочется распилить [the domain module] на отдельные изолированные модули сейчас это свалка. например работа с джобами по ощущениям полностью должна уйти в отдельный модль с доменами и репозиториями" | R139–R145; ED1d closures; plan ED1k, ED1l |
| — | (2026-12-20) The data in the database is not modelled | "кстати да: аспект с данными в базе у нас не учтен насколько я понимаю" (by the way: the database data aspect is not accounted for, as I understand) → answered: report only (D084) until ED1; ED1c built, weight 0 by default, no run yet; gaps listed | Plan ED1g–ED1j |
| — | (2026-12-20) Whether the dependency graph is directed, for reads and writes; then data flow as a plan item | "ты когда граф строишь зависимостей этот граф направленный или нет? чтение/запись" (when you build the dependency graph, is it directed? read/write) → answered: directed (directed modularity, cycles, layers), a read and a write one edge there; the effects graph separate, read and write as weights 1 and 2; "хорошая идея" (good idea) to data-flow cycles | Plan ED1f |
| — | (2026-12-20) After each big improvement, reassess all three targets | "you already have 3 projects to analyze, after each big improvement reassess all three" | A standing rule: the Gradle target, the Python target and gda rerun and assessed after each improvement |
| — | (2026-12-20) Resource-based analysis, consumer and supplier, from the effect-based decomposition | "what about resource based analysis consumer/supplier for the roles that we discussed yesterday from ergonomic development", "ys ed1" | ED1a–c built (D176, D177) |
| — | (2026-12-20) Push, then SB6 and SB7 | "push and work sb6 and 7" | Pushed f105a72..62e0a02; package metrics (SB6) and no history outside git (SB7), R138 |
| — | (2026-12-20) Make the agreed moves in gda, then M10 | "walk over agreed and then m10" | The report package, the cycle finder to the cost model (R135: −307.3, upward and cycle to 0); SB6, SB7 queued; M10 built (D175): R137 no move left |
| — | (2026-12-20) Fix the self-run's report bugs, then package-level knowledge | "ok go on" | SB1–SB4 fixed (R130); M12 built (D173), a file into a new package (D174), SB5; R131–R134: 0/3/17 → 3/0/4 |
| — | (2026-12-20) Assess gda with gda | "you know what, let's assess gda itself" | R128–R129 on a snapshot clone, package depth; assessed 0/3/17; plan M12–M14, SB1–SB4; disagreements 54–58 |
| — | (2026-12-20) Push, then work on the three open items | "push and work on three items" | Pushed bcdfbd6; M9 chain lines (D170), command lines as data (D171), Split Phase (D172); R127 |
| — | (2026-12-20) Whether the work changes the target's code; then go on | "i don't understand do you change the [target's] code (except todos which are allowed) you work on gda analysis?" → answered: only the target's to-do list and its question row; runs read a snapshot copy; "ok, go on" | PY20, PY18, PY19 built (D164–D167); imports counted once (D169); the lift exemption removed (D168); R123–R126 |
| — | (2026-12-20) Write the target's remaining lean-core items as to-dos an agent can work on, then improve gda | "ok write a todo for 14-19 and let's work on improving gda", "todo into [the target's] repo", "so it's agent could work on" | The target's to-do list (its own repository); PY16c built (D161–D162), the lift price (D160), `--try` (D163); R118–R122 |
| — | (2026-12-20) After no disagreement is left, update the documentation; analyse project-structure approaches and the proposed graph algorithms for better heuristics and recommendations; work alone; document every investigation | "after no disagreement left, update documentation, and run analysis for different project structure approaches ... also analyze proposed heuristic algorhytms. could we imrove our recommendations"; "i will step aside, work on your own"; "make sure all investigation documented" | R099–R117 to Disagree 0 (R117: 3/3/0); D153–D159; 30-APPROACHES (both analyses); plan M7–M10, PY12–PY19; RUN-CONFIGURATION's Python starting configuration |
| — | (2026-12-20) Build PY12 and DM6, then the next run ("go on") | "go on" | D153, D154; R099–R103 |
| — | (2026-12-20) Investigate R095's Disagree verdicts | "and investigate disagreements" | R096–R098, one change each: the package `__init__` pinned, OCR's files labelled, the per-pair price off; journal |
| — | (2026-12-20) Write the assessment's agreed items as to-dos in the owner's project | "write agree items as todo into kept" | the project's own to-do list (its repository, not gda) |
| Q119 | (2026-12-20) Rewrite the 9 unpushed commits to remove two names of the owner's Python project that reached a code comment and the privacy skill's example (fixed in the tree, still in old versions), or keep them since the project is the owner's | "yes" | Rewritten in place since the last push; the fix-only commit became empty and was dropped; `scan --history` clean for both targets |
| Q118 | Next: PY7 with PY8 (deferred imports and module cycles shown and weighed), PY11 (assess R093), or push? | implement all of it, then assess the owner's Python project; the goal is a lean core and separate modules consuming and providing services, an architecture like the Eclipse platform | PY7–PY10 done (D149, D150); the goal modelled by the run's settings; an assessment |
| Q117 | Start PY1, the Python reader: the script's JSON into gda's model, the project's subpackages as modules, then a first run on the owner's project? | yes, go on | D147, D148; R093; plan PY7–PY11 |
| — | Put the Apache 2.0 license into the first commit, rebase, force-push, and republish the release, removing the old one | the owner | D145; LICENSE added to the root commit (filter-branch: an interactive rebase needs a terminal), in the zip; v0.1.0 republished |
| Q116 | Parse Python with the system Python (a stdlib script, `ast.parse` only) or with GraalPy embedded in gda? | the system Python now, replaceable by GraalVM if we distribute | D146: one script behind `PythonParser`, two runners |
| Q115 | A migration plan: the target versions (Java, the web framework, the DI framework), and read the target's cleanup umbrella as the starting list? | the latest possible | plan MG: a profile against the newest releases, confirmed when written |
| Q114 | A Python project: one distribution or several, a framework, a lock file? | check the owner's project; can we use GraalVM? | read: one distribution, standard library only, 13 subpackages, its own web server; plan PY0, PY6 |
| — | Let gda analyze a Python project; help plan the migration of the target's old stack to newer Java and framework versions, blocked by old code that may be deleted: a graph task | the owner | plan PY1–PY5, MG1–MG6; Q114, Q115 |
| — | Conway's law is said to make modules reflect the team; they reflect every team that has worked on the application | the owner | journal A9 (D064's premise revised); plan TODO *Past teams*, CW1–CW4 |
| — | Add a list of decomposition methods (two slides: Meyer, Jacobson, Reenskaug, Brown, DCI, Larman, Coplien, Wirfs-Brock, West, Righting Software, DDD; layered, Myers, screaming, Martin's package principles, Parnas, Löwy's volatility, Constantine, RUP, hexagonal, by feature, clean) and effect-based decomposition (Zhidkov, 2023) as items to investigate | the owner | plan ED1 (read: operations, resources, read and write effects; ED1a–e), DM1–DM22 (summaries from memory, unverified) |
| — | Which graph algorithm does the optimizer use (something like traffic optimization)? Write the alternatives down as items to investigate | the owner | answered: Newman's modularity with a resolution per level, greedy local search, connected components, Tarjan; plan GA1–GA8 (Leiden, Louvain, Kernighan–Lin / Fiduccia–Mattheyses, annealing, max-flow min-cut, multilevel partitioning, label propagation, min-cost flow) |
| Q112 | Push the quick-start commit? | update it with the current run information first (read as: the release's download-and-run steps), then publish | README and the agent page point to the release; pushed |
| Q111 | Publish a GitHub release with the distribution zip, so a user downloads, unzips and runs `bin/gda`? | yes | v0.1.0 with `gda-0.1.0.zip` |
| — | The README doesn't say how to run gda; clone it, or run a jar? | the owner | a Quick start (clone and build; no release yet), checked on a fixture copy; plan Q110 |
| — | A skill: how agents run the privacy scan, judge the hits Agree / Partly / Disagree and record the decisions; a page an agent is pointed to by URL that names the repository to analyze, so it does everything itself; for each disagreement, a reproducible test if possible | the owner | D143, D144; the gda skill's phase 2 and 4 |
| Q109 | The skill: the privacy scan as a script, terms per target in the git-ignored runs folder, hits judged Agree / Partly / Disagree with decisions recorded; or a guide for the agent inside the analyzed repository? | yes, and a URL on GitHub an agent is pointed to, naming the repository to analyze | D143, D144 |
| Q108 | Clean the history in place (filter-branch) or squash to one commit? | rewrite in place; author e-mail to the GitHub no-reply address | history rewritten 2026-12-18 (fixtures, a ticket prefix, module names in messages, the e-mail) |
| Q107 | Drop the analyzer's name from the target's module-structure file too? | neither in the commit nor in the file | the file reworded; the commit amended |
| Q106 | Amend the target's commit to drop the analyzer's name? | amend | amended |
| — | Put R092's Disagree and Partly verdicts into the TODO for future analysis | the owner | plan TODO (7 items); disagreements 34–38 |
| Q103 | Another session holds the target's main-tree claim (a day old, the tree clean): take it over to update its module-structure plan, edit in a worktree, or hand over a patch? | take it over | the plan updated from R092 (new item, reordered chain) |
| — | Run the assessment and update the target's module-structure plan | the owner | R092 assessed (13/4/2); plan Q104, Q105 |
| Q102 | Move the sibling's checkout to its main (106 commits on) before the rerun, or keep the rerun to the target's change? | pull it | R092 on both repositories' current sources |
| Q101 | No module was added, split or removed since R090 (one new module dependency); where is the structure change: elsewhere, or just rerun? | just rerun and check if the recommendations changed | R092 |
| Q91 | The production distribution of sizes (records per client, report sizes) for preload against on-demand loading: from the dashboards (their connector fails to connect now), a read-only query on a replica, or figures from the owner? | a query the owner runs (given, run, results returned) | private `runs/size-distribution.md`; plan Q99 unblocked |
| — | Find where much data is loaded and must run in batches (report processing, a record tree); the preload against on-demand trade-off | the owner's idea | plan Q97–Q99; Q91 |
| — | The target plans to replace the per-spec migrations with data separated by a generated client id (a large speed-up expected) | the owner, for context | plan Q81 |
| — | Run all the target's tests and profile its code for hot spots | the owner: into the TODO | plan TODO |
| — | A price for emptying a module the owner keeps? | don't know: evaluate first | plan Q96 |
| — | Q95 (library use density): try it; other languages (JS) into the TODO, not to do | the owner | D142 (the section); plan TODO |
| — | Measure whether a library is needed at all: how densely it is used, concentration against spread over the code | the owner's idea | plan Q95 |
| — | The API services' moves are good: they isolate vendor code from the business logic | the owner | Q90's led-to corrected; the findings restored or revised |
| Q90 | Is the second vendor API module (created in July next to the first, which the sibling takes) meant for the sibling too? Then a finding folding it into its vendor module undoes that, and it needs a consumer or a pin | a third core-system API module, like the others, still young: sync, projects and operations will follow; the first vendor refers to it, or will | clarified: moving the services out of the API modules is good (vendor code isolated from the business logic); the modules stay, each with a contract. The first API module's finding restored, the second's revised (keep the module, add a contract); R090's pins dropped (R089 stays the reference) |
| — | Scan the target's history as agreed (six months), skip the module-structure umbrella (it's current) | the owner | plan Q78–Q93; Q90 |
| — | Do 1–4 (labels from content, calibrate the package tie, tests a move carries, team isn't vendor); measure 5 (numbering) for facts; Q89 yes, in order, facts into the findings | yes (the owner) | D135, D136, D137; R083–R084; the numbering measured (journal); F045, F046, F002/F042 verified in worktrees |
| Q89 | Verify in worktrees the findings the agents call ready: F045, F046, F002 with F042? | yes, in order; record the facts in the findings | the findings' *Measured* sections |
| — | Update the docs as you go; say that gda is meant to run with agents reviewing its findings, and ask users to summarize and report back their disagreements and partial agreements | yes (the owner) | README's two paragraphs; the skill's assessment step; 20-DISAGREEMENTS rows 25–29 |
| — | Number atoms and groups (indexes) if it speeds the search up | yes, if it speeds up (the owner) | D133 amended; D134 |
| — | The runs slowed down: cache, parallelize, precompute or index something; statistics up the tree; a Bloom filter for classes and methods, if it applies | yes (the owner's direction) | D133: R081 in 15 minutes instead of 30, the same moves |
| — | Take the package-subtree tie next (plan Q67), if no question is open | yes (the owner) | D132; R081 |
| — | Alternative implementations of the same logic: YAML and JSON parsers, two LLM libraries, HTTP clients; find them, maybe from Maven's descriptions or the library itself | the owner's idea | Q87, Q88; plan Q75; D130 |
| Q88 | Alternative implementations: a report section first (who uses which, the MB each adds, the migration's size), a cost term only after a run shows it right? | yes | D130 |
| Q87 | Alternative implementations: where a library's category comes from: a built-in catalogue, shared service-provider interfaces and the POM's description, all offline (proposed); the network (Maven Central, a category site) only to refresh gda's catalogue in gda's repository, never during an analysis? | from everywhere possible; keep the catalogue and commit it, conflicts only, not every library; look at what Maven Central adds (it shows the POM's description); a short summary from the library's own site (its POM's URL) | D130: `alternatives.tsv`, service interfaces, the POM's description, `describeLibraries` |
| — | A short summary of the SDK pull request to post on the upstream issue, as a Markdown file | the owner posts it | `runs/issue-5687-comment.md` (private) |
| — | Assess R079; in the fork's pull request, the permanent fix, links to the native runtime and to the transform the target runs; agents on the Partly verdicts, to improve the model | yes (the owner's directions) | R079 assessed 12/5/5; the pull request's *Permanent fix* and *What we run until then*; D129; plan Q67–Q74; the cycle's witness in the dropped table |
| Q86 | Model applications' closures from declared project dependencies too (plan Q33)? The library weight's best move (R075) saves nothing until the declared but unused dependencies go (F031) | try it (the owner, while away) | D128: `declaredDependencies`; R079 |
| Q85 | Offer the target the build-side slimming (F039 level B, 48 → 4.9 MB) and the native runtime's platforms (variant F, 49.5 → 9.2 MB) as pull requests, verified in worktrees already? | record it in the findings; the owner files the pull requests | the private finding: status ready, level B and variant F as two patches, the description's points |
| Q84 | Open the SDK split upstream as a draft pull request (from the fork's PR #1), or keep it in the fork for now? | the owner opens it upstream | — |
| — | Check every variant, then a pull request in the fork with the analysis and tools to reproduce; then work on what needs no owner | yes (the owner's directions, while away) | F039 levels A, B verified, C fails, F verified; the fork's PR #1; B2 (D121), G1 |
| — | Add external libraries' weight and proposals to split them, now that jars can be split | yes (the owner's direction) | D120, R071–R072; plan L2 (a cost term) |
| Q83 | A Gradle plugin in the target that slims the SDK's service jar on every classpath (dev runs included), not only in the package? | start with level A (keep every request, response and marshaller; drop the rest) and record the further options | F039: level A prototyped in a worktree; levels B, C and more recorded |
| Q82 | Build the SDK in Docker: which image, what it may reach | yes: `eclipse-temurin:17.0.21_9-jdk-noble` by digest, the repository mounted, no credentials, a volume for the Maven cache | both ALLOWLISTs |
| Q81 | Build the SDK locally with `./mvnw` (downloads Maven and plugins, runs a third-party build)? | in Docker instead (Q82) | — |
| Q80 | How deep a split in the SDK: a packaging proof of concept, a code generator feature, or the analysis only? | the packaging proof of concept | the fork's pull request |
| Q79 | Where to open the SDK split's pull request: inside the owner's fork, or a draft upstream? | inside the fork, referencing the owner's issue #5687 | fork created under the owner's account |
| Q78 | How to launch the MCP server: (a) registered by each user, (b) the project's `.mcp.json`, (c) also tools that run no build? | document it (the options and their trade-offs); no choice yet | docs/MCP.md *Launch options* |
| — | File the findings; finish F8; F7 in the background and how to launch it; draw moves on a graph; split the SDK's service jar (the owner's issue) without moving classes between packages; mark the target's uses of it | yes (the owner's directions) | F033–F036, RC004; F8 stacks; D118 (`gda mcp`); plan G1; D119, J001 |
| — | gda as an MCP server, built in the background; how to launch it | stdio subcommand registered with `claude mcp add`, allowed run directories (the owner to confirm) | D118, docs/MCP.md |
| — | Do the remaining steps one by one | yes (the owner's direction) | F1–F3 built and measured (D110–D112, R061); F9, F11, F4, F8, F5, F12 (D113–D116, R062–R065); F6 (D117, R067); F7 (MCP) left for later, as the owner said |
| — | Job parameter classes, many, repeat alike parameters, though an interface exists | yes (the owner's direction) | plan F11 widened: role interfaces from the shared members, derivable serialization |
| Q77 | Should the enrichment handler for one vendor's line-of-business list set visibility too, as the handler rule says? It sets priority only | probably a gap, or the file is a partial one where visibility means nothing; analyze deeper. Analyzed: the list it writes is a standalone record source shown to users (only the report it reads from is partial), and the same flow hides companies missing from that report, so a gap | a private finding (follow-up) |
| Q76 | One vendor module has no package of its own (its classes sit in the application's packages): should its moved handlers take a new vendor package? | yes; the owner's idea: one large vendor module with a nested module per function | the private finding; plan F12 |
| — | Alike classes implemented each its own way (statistics classes): find them and propose a standard interface | yes (the owner's direction) | plan F11 |
| Q75 | Value flow for call chains: an own light interpreter over ASM's core visitor (no new dependency, approximate), or ASM's analysis package (exact, a new dependency)? | the analysis package, done fully; approved after the trust analysis (asm-analysis 9.10.1, ALLOWLIST) | D109, plan F10 |
| — | Telling what a string id holds needs call-chain analysis | yes (the owner's direction) | plan F10 |
| — | Recommend merging duplicated aliases, carefully: a policy id can be a UUID, a string holding a UUID, or a human-readable code | yes (the owner's direction) | plan F9 (d): one name and one type merge; one name with several types is several concepts, never merged |
| — | For Kotlin, propose type aliases or value classes for primitives such as strings, which at least visually guard against mixing them up | yes (the owner's direction) | plan F9 |
| — | Unneeded imports that require a module dependency: another analysis | yes (the owner's direction) | D108 |
| — | The spreadsheet code has a half-made DSL (a column definition base), and an export and an import class per report | noted | plan F8 (5), (6) |
| — | Tests deserve a DSL too; the pipeline spec is one | yes (the owner's direction) | plan F5 widened |
| — | Detect where extracting a DSL would cut complexity (much spreadsheet code); investigate how the model can find such places | yes (the owner's direction) | plan F8 |
| — | Later: gda as an MCP or ACP server | noted | plan F7 |
| Q74 | Take the catalogue's items in order: repeated switches, middle man, inline class; measure each first? | yes | plan F1–F3 |
| Q73 | Which book: the catalogue of Fowler's *Refactoring*? | yes; link the catalogue in the analysis where it applies, so the reader can look it up | report and findings link refactoring.com |
| Q72 | Fixtures: (a) gda's own test helpers shared, or (b) recommend shared fixtures to the target where tests repeat setup? | b meant; a is good too | plan F5 (b); a done |
| — | Narrowing: not only find interfaces but propose new ones, as one was introduced for a client id | yes (the owner's direction) | plan F4: Extract Interface |
| — | Findings record problems found on the way, not only moves | yes (the owner's direction) | findings rule: *Problems found*, a problem finding |
| — | Some splits are made for security, a read API and a writing API extending it | yes (the owner's direction) | D107: `guarded` |
| Q71 | Implement the first two pull requests of the enrichment chain (the contract and the runner, then the gate's list) in a detached worktree, measured before and after? | yes, measure only: no pull requests, no branches | an agent in the target's context, a detached worktree kept afterwards |
| Q70 | Do the handlers moved to vendor modules keep their package or take the module's own? | the module's own, probably; no strong preference | the finding |
| Q69 | When two handlers claim one upload: fail the job, or log and run none? | analyze whether it can happen; most likely fail, with detailed diagnostics why | the finding |
| Q68 | Place each enrichment handler with the system it writes to? | the target system first; it is a matrix (any system into two), readers look alike but read with the target's logic in mind, so don't merge them; analyze | the finding |
| Q67 | Are the "stages" the eleven enrichers, or the steps inside each? | the enrichers, with the filters and other classes; about four kinds that differed once and mixed over time | the finding |
| — | A preliminary run: collect committers, propose teams, the module hierarchy, detect vendor packages | yes (the user's direction) | plan Q25: `gda analyze survey` |
| — | Draw the hierarchy with what moves where | yes (the user's direction) | plan Q26 |
| — | Build the HTTP client extension in a worktree; assess R043 | yes, both | an agent in the target's context implements and measures the private finding in a detached worktree; another assesses R043 |
| — | Vendor packages carry much logic for audit, in heavily modified generated clients; can an HTTP client extension carry it instead? | measured: yes for the call log (an HTTP client interceptor through the generator's own client parameter), the change guard and change log in the hand-written writing wrapper; a private finding with the design and what is unverified | plan Q24 |
| — | A module's own package stops at the third level here; other projects have other conventions | yes | `packageDepth` |
| — | Vendor code lives in its vendor's package (the fourth level); that is fine, leave it | yes | vendor packages never adopted |
| — | Suggest renaming packages a module adopted, so each module holds only its own package; a rename per package is an acceptable pull request; a preferred package per module, optional | yes (the user's direction) | D091 |
| — | Keep the cost's terms apart, so a jump needs no investigation | yes (the user's direction) | the breakdown in the log, per move and in the report |
| — | Remove a business class name from a test, and from the history | done: renamed, the commits rewritten, the old objects pruned | memory: neutral test names |
| — | Build the client extension in a worktree | done: build passes, tests 1 143 → 1 145, one unrelated clock tie; a patch and six behaviour differences to review (private finding) | journal P2 |
| — | Domain classes have many small hierarchical interfaces: find parameters typed by a class that use one interface's members only; reward replacing them, as it can cascade a module dependency into an interface dependency | yes (the owner's direction) | D105 (a report), Q66 (the move) |
| Q64 | Why no longer split interfaces and contracts, interface segregation being a SOLID principle? | right: the criterion was wrong (by vendor), and the HTTP interfaces' callers are invisible; split interfaces by their clients instead | D104 `splitInterfaces` |
| Q63 | The enrichment service's stages as a chain of responsibility: a summary first, then an agent in a worktree? Vendor stages in vendor modules, or the chain in the library first? | check first; no preference | an agent analyzes it read-only (private finding); the worktree after the owner's yes |
| — | Own tests by prefix don't always work: a fat service may have specs per method group, named after the group | yes (the user) | D102: else by content, the class most of a test's references go to |
| — | Minimize a split's scope, counting the tests it makes change; specs split by size (several specs for one class) are acceptable | yes (the user's direction) | D102 |
| — | Move a method to another class and make the callee private; constants merged and split; copy a method rather than drag dependencies | ideas (the user) | plan Q35, Q36, Q37 |
| — | Do the plan's M1/M2 when nothing else is queued | yes (the user's direction) | M1 built (D101); M2 next |
| — | The target: a common core and vendor implementations holding everything vendor-specific (import, export, reports), the core abstract enough that no vendor detail leaks into it nor forces other vendors to implement what they don't need | yes (the user's direction) | D100 (a report section); the split waits on M1/M2 |
| — | Assess R050 | done: 7 / 1 / 1 of the 9, the run 32 / 7 / 1 | journal; Q32, Q33 |
| Q62 | A missing library: a price per library to add (a), or size only and settings for the cases (b)? | (a) | D099: `missingLibraryWeight` |
| — | Analyze the two remaining Disagree moves | done: the created-module chain came from tests' uses counted as runtime (D098); the sibling's move lacks four libraries priced by size only (Q62) | D098, D099 |
| — | Go on (the second generated client in a worktree, R044's assessment, the survey on the target) | done: the second client's audit moved, 2 087 → 2 089 tests, 0 failures; the survey finds both clients | journal P3, S009, S010 |
| — | In the contribution pull request, the assessment agents' Disagree verdicts are the most interesting part: put them in | yes (the user's direction) | the skill's phase 4: one anonymized row per Disagree (what moved, what the model missed, the term, how it was closed, the confirming run) |
| — | Assess R044 | done: 0 / 1 / 2 of the 3, the run 23 / 12 / 5 | journal; Q30, Q31 |
| — | Assess R043 | done: 9 / 1 / 4 of the 14, the run 24 / 11 / 5 | journal; plan Q27–Q29 |
| Q61 | The sibling is read-only to the user: freeze its modules, or keep optimizing it? | keep it: read-only means the user doesn't commit to its main branches directly, but pull requests are fine; every recommendation inside it is for its team; analyze it too | its moves stay; findings for it carry its prefix and its team |
| Q60 | The worktrees of the sibling's main and the target's main (for local publishing): remove or keep? | keep them for now | — |
| Q59 | The sibling's main doesn't build against the local publish of the target (20 November); publish the target's main locally? | yes, safely; the sibling is read-only to the user | the target's main built in a detached worktree and its five published modules published to the local Maven repository, the old ones backed up privately; the sibling's main built in its own detached worktree, nothing changed in it |
| — | Assess R041 | yes | 25 / 13 / 2 |
| Q58 | "Keep the enum findings" with repositories as a level: the copies findings (the sibling's copies to merge into the published module), the enum `.name` inlined constants, or both? | both | D087; a test for each (copy ties, `.name` across repositories) |
| Q57 | The skill reads source code: what must "can't leak" cover (network, web tools, pushes, the model API)? | as proposed: no web tools during a target's work, no pushes or `gh` on the target, builds local (network only for dependencies), read-only agents except the implementer in its worktree, the anonymized pull request the only way out, the sandbox optional | K1 |
| Q56 | The skill's anonymized pull request: to gda, opened by the skill after a privacy scan and the user's yes? | yes; gda isn't published yet, so for now the skill prepares it (a branch's worth of files) and opens nothing | K1 |
| Q55 | Tests before and after a change in a worktree: the whole suite or the changed modules and their dependents; with the build cache off? | configurable; for now the changed modules and their dependents, rerun without the cache | `verifyTests` (`dependents`, `all`) |
| Q54 | Repositories as a level: may moves cross repositories, or only the cross-repository dependencies and copies be priced? | yes: a class may move into another repository's published module, at a high price; copies are recommended for merging; other moves stay inside a repository | D087 (`repositoryMoveWeight`) |
| Q53 | Reading the sibling repository as a build runs its build scripts: approve it for structure runs, or read its sources only? | trusted: pull and build its main (or master) | CLAUDE.md Safety; built in a detached worktree of the fetched main |
| — | Implement only the moves the assessment fully agrees with, each by an agent in the modified repository's context; measure the repository and the tests (with times) before and after | yes (the user's direction) | K1 |
| — | Package the cycle as a skill: setup questions write the configuration; at the end an anonymized pull request with the statistics and the decisions; run safely, the code must not leak | yes (the user's direction) | K1 |
| — | Repositories as a new level: the team's two repositories, one importing several modules of the other; keep the enum findings | yes (the user's direction) | L1 |
| — | Make F016 in a worktree | done: applied in a detached worktree, the step's script checked on the target's own test reports, the patch kept privately, the worktree removed | C1 |
| — | Assess R034–R036 | yes | an agent |
| — | Defer verifying F001 in a worktree; gather more signals from the plan | yes | the plan: P1 deferred; G1, G2 next |
| — | Document verifying a finding: with the user's consent, apply it in a worktree, build, measure the improvement | yes | docs/VERIFYING-A-FINDING.md; `--metrics-file` |
| — | A recommendation that disappears is a signal too | yes: kept/dropped counts and a table of dropped judged moves | D072 |
| — | Are the 8 moves left to assess really new, or earlier ones skipped? | all 8 new: none shares a class with a judged move | — |
| — | A file of judged recommendations, indexed with the findings, so agents skip moves already triaged | yes | D072 |
| — | Each plan idea gets an estimate (simplicity, value) and, when done, the actual; both in the journal | yes | the plan; S entries |
| Q52 | Which new signals, in what order? | by simplicity × value; the git ideas and CI history (GitHub access exists) into a plan file | [20-PLAN](../10-product/20-PLAN.md); D071 first |
| Q51 | What to do next (assessments, quality fixes, capabilities, practice)? | by simplicity × value; measure a finding in a detached worktree of the target (allowed: no branch); defer the framework-migration study | the plan |
| — | Capture the work patterns (run, agent assessment, registration, conclusions) in CLAUDE.md | yes | CLAUDE.md |
| — | Simple metrics to count and compare a pull request's effect | yes | D070 |
| — | How incompatible are the framework's major versions really? Record it as a blocker | binary-incompatible beans (from memory, unverified); source changes moderate; recorded as a blocker | private findings |
| Q50 | Take the whole job service into the sibling service's library, or only the job lifecycle classes? | both, compared | two runs |
| Q49 | Will the sibling service replace its own job framework with the target's, copying its table? | ideally yes, but measure how far they diverged first | the copy comparison (D068) counts differing lines per file |
| Q48 | The framework gap: upgrade the target first (a), or a framework-free library (b)? | (b) if it isn't hard, else (a); measured hard (125 of 2569 needed classes use the framework), so (a): the upgrade is recorded as a blocker of the extraction (private findings) | D069 |
| — | The sibling service's copies of three classes: verify, record pull requests for that service, and have the optimizer recommend merging | one identical, one identical but for a comment, three diverged (a live clash); pull requests recorded privately | D068 |
| — | The application must not end up in the sibling service: it brings another model and other services | prohibitive, by the user | D067 |
| Q47 | The authors' mapping to teams, and the authors not named | the mapping holds; one person may use several emails; one more developer joins the core team; the director: any team or none; a non-programmer: ignore | D066 (outside the teams: not counted); mapping in private runs |
| Q46 | The sibling service's stack, to price the libraries it would take | the same framework, a newer version; the domain descriptions may be compatible | not priced yet (D065) |
| Q45 | The sibling service's database: the same tables, or its own? | its own database, part of the schema shared; it already holds copies of the job repositories, and the tables will be copied | an agent compares the two; then decide whether repositories follow or stay behind interfaces |
| Q44 | The classes the sibling service will take: the job framework and the chat-tool core | as proposed | the run's `consumer.<name>` (private) |
| — | Model extracting modules for a sibling service: libraries it will use, not entry points; the database code may follow; the tool core splits from each product's tools | yes | D065 |
| — | Reward module boundaries along team boundaries (Conway's law), from the commit history: a third weighter? | yes, three teams named by the user (kept in private runs) | D064 |
| — | Make the history window and every weight configurable, and tested; the history analysis pluggable | yes | D063; `RunConfigTest` |
| — | Weigh classes and modules by how often they change, so moving a package cuts the average build? | yes (D044 was approved earlier); the history window configurable, and check whether 30, 90, 180 or 365 days matter | D062; experiment |
| — | Keep a log of good findings to become pull requests for the target? | yes, one self-contained PR each | `runs/FINDINGS.md` (git-ignored) |
| Q43 | Contracts as labels: api modules by name, contract-shaped classes; price a contract leaving and a non-contract entering? | yes, try it; anything but interfaces and DTOs in an api module should cost (raising existing weights can't help: the move lowers them all) | D061 |
| — | Back to the project after the history rewrite: what first? | wraps, parallel search, tests, then a run assessed by an agent | D056, D057, D058; R012–R014 |
| — | Keep private research in the repo folder? | yes, ignored by git, not moved out | `.gitignore`: `60-research/runs/` |
| — | A dependency on a module with a controller drags it into the application's context: price it? | yes: "a good idea, the idea above entry points" | D054 |
| — | Applications as leaves nothing depends on; do they cover the api modules? | yes for applications; api modules merging with other libraries is open (Q42) | D053 |
| — | Weigh libraries by how many a module would have to add? | yes, by size; "half of Spring is not a small dependency" | D046, D052 |
| — | The repository will be published: keep the target project out of it | rewrite the history, anonymize the journal | CLAUDE.md "Public Repository" |
| Q42 | Should api modules hold only contracts (interfaces, DTOs), priced when anything else enters or a contract leaves? | only if API modules are detected reliably (name, share of interfaces and DTOs, consumers being other applications); closed 2026-12-06: built by name (`-api`) or list | D061, `apiModules`; contracts D106 |
| Q41 | Is `:svc-lambda` the Lambda packaging of `:svc`, so its depending on all of `:svc` is intended? | yes: the same service in another runtime (an agent confirmed from the target's history: one runtime per Gradle project) | D056 |
| Q40 | Can the search run in parallel, to be faster? | yes, later; done when the search reached 10–15 s a step | D057 |
| Q39 | Model build capabilities: a class needing a kapt processor only where the module has it? | yes, priced by how many libraries the module would need, weighted by their size | D046 |
| — | Vendor bounds: a ban or a weight? (asked again by my mistake: I had built a ban) | a large weight, no bans | `misplacedWeight`, `crossingWeight` |
| — | Renames (nearly a whole module to a new one)? | most should stay; once most moved, swap if dependencies allow | the swap in `ClusterMoves` |
| — | Analyze only svc's closure? | add the other modules: there aren't many | R006: the whole build |
| Q38 | Dead code: list unreachable classes in the report for review first, then a rewarded `Delete` move? | the list first (closed 2026-12-06): built; no `Delete` move, deletions go to findings after review | `DeadCode`, the dead-code report section |
| Q37 | Entry points: by annotations (`@Controller`, `@Scheduled`, `@EventListener`, Lambda handlers, `main`) plus an explicit list? | yes (the user: "top-level classes that are entry points are needed"; closed 2026-12-06) | D053, `EntryPoints`, the `entry.*` keys |
| Q36 | Vendor ↔ vendor: a ban or a large penalty? | a penalty | 20-STRUCTURE-COST "Ideas" |
| Q35 | VendorD, VendorE, VendorF, VendorC, CompanyB: vendors or core? | vendors (stubs or future extensions); VendorC is CompanyA, VendorA → VendorC allowed; CompanyB develops VendorB and VendorE | `runs/R003` |
| Q34 | Mark vendors by keywords in the run configuration? | yes, with explicit per-class overrides | `Vendors`, `vendor.*` keys |
| Q33 | How to mark vendor (VendorA, VendorB) modules and classes, and penalize vendor code in core and core depending on vendors? | to design | 20-STRUCTURE-COST "Ideas" |
| Q32 | Run R002 (R001 with the sibling project's classes in the shared library pinned) next? | superseded (closed 2026-12-06, the owner left it to me): its configuration was written; later runs model the sibling as a consumer and a repository instead | R003 onwards, D065, D087 |
| Q31 | A `Duplicate` move (copy a class where the dependency is incidental, as DTOs)? | yes | D045 |
| Q30 | A rebuild-cost term (git change frequency × dependent modules)? | yes, from a separate history analyzer giving weights | D044 |
| Q29 | How to treat `*-api` modules: freeze, or only forbid moving classes out? | partly covered by applications (no contract moved into an application), but unfrozen api modules were hollowed into other libraries in R011–R014: frozen again until they can be detected and priced (Q42) | runs freeze them |
| Q28 | Next: package depth, declared dependencies, or tune the cost after Q27? | wait for Q27 | |
| Q27 | Do R001's moves make sense? | needs more detail: a report file | `runs/R001-…report.md` |
| Q26 | Which trusted multi-module project to test on? | the target project, only `:svc` and its dependencies | `runs/R001` in the journal; the target project trusted (CLAUDE.md) |
| Q25 | CLI `gda analyze optimize --depth module\|package`? | yes | `OptimizeCommand` |
| Q24 | First adapter version: the project's own classes only, external edges dropped? | yes | `StructureAdapter` |
| Q23 | gda compiles the target itself (`classes` through the Tooling API)? | yes | `DependencyExtractor.compile` |
| Q22 | Next: (a) interfaces, (b) declared dependencies, (c) the real-project adapter? | (c); ASM approved | ALLOWLIST ASM `[9.10.1, 9.11)` |
| Q21 | Nested packages (`com.a` ⊃ `com.a.b`): synthetic groups and a search-time experiment now, or flat packages until a real project? | postpone; flat for now | deferred until the adapter (R014) |
| Q20 | Make modularity the basis of the cost instead of the level-and-size edge term? | yes, after E007 | D043 |
| Q19 | E007: a generator with module structure, and a resolution γ? | yes | E007 in the journal |
| Q18 | Next: (a) E006, a cost relative to a null model (modularity), or (b) interfaces and declarations first? | (a); "a dense closed class with few public methods should be rewarded, like a module" | E006 in the journal |
| Q17 | Next experiments: (a) other densities, (b) joined size, (c) why 1.2 degrades? | all three | E003, E004, E005 in the journal |
| Q16 | New defaults `levelBase = 2`, `sizeBase = 1.05`? | yes | D042 |
| Q15 | A `SplitInterface` move? | yes | D041 |
| Q14 | A cost term for dragged dependencies (ISP)? | yes | D040 |
| Q13 | External modules as pinned groups; does a declaration cost something? | yes | D039 |
| Q12 | Rules for transitive dependencies, with `api` / `implementation`? | yes | D038 |
| Q11 | What does limiting the depth mean? | a run setting: modules first, deeper costs more | D037 |
| Q10 | Order: node cost, `Relocate`, atom and edge kinds, interface moves? | yes | steps 1–2 done (`e69492d`); 3–4 pending |
| Q9 | The group cost at level 0 too, an atom costs 1? | yes | D036 |
| Q8 | Both `ExtractInterface` and `InlineInterface`? | yes | D035 |
| Q7 | A bonus `α < 1` for edges to abstract atoms? | none; check by experiment | D034 |
| Q6 | Edge kinds `CALL`, `INHERIT`, `INSTANTIATE`, `DYNAMIC`, `DYNAMIC = 0`? | yes | D033 |

## Before numbering (2026-12-05 – 2026-12-06)

| Question | Answer | Led to |
| --- | --- | --- |
| Size of the top-level LCA, or of the two groups joined below it? | unknown, "needs looking at" | open; experiment E004 |
| Generated ids `new-N`, `Pinned` on groups, emptied groups removed? | yes | D030 |
| Cluster candidates? | connected components; Leiden later | D032 |
| Does a group cost something? | yes, `levelBase^level` | D031 |
| Publicity from the graph or from modifiers? | from the graph | D027 |
| Shape of the interface term `h`? | linear in `exposed` | D027 |
| How are scenarios written? | a Kotlin DSL in tests | D029 |
| What moves: atoms only, or groups too? | atoms first | D028, superseded by D030 |
| How many levels? | any number | D026 |
| A free-form cost formula or a parametric family? | parameters; free formulas not needed now | D024 |
| Exponential by level, by size, or both? | both; "take a smaller base" | D023; the base was a guess, see D042 |
| What keeps the cost from the trivial optimum of one giant group? | a size factor (the hybrid of levels and Dasgupta) | D023 |
| What is an atom: a class or a class member? | a class for now; methods later | D023; "Methods as atoms" in 20-STRUCTURE-COST |
