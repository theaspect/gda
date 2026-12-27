# Research journal

The structure optimizer's cost model is a hypothesis, not a known truth. This journal keeps what was checked, how,
and what it led to. Newest entry first. Entries are never rewritten: a later entry corrects an earlier one.

Each entry: the question, the setup (reproducible: code and command), the facts observed, the conclusions drawn
from them, and what stays open. **E** entries are synthetic experiments (`MergingExperiment`); **R** entries are runs
on real projects. This repository is public: a real project's names, modules, classes and reports stay out of it.
Run configurations, reports and unanonymized notes live in [runs/](runs/), which git ignores, and R entries here
are anonymized summaries. **Facts** are what the run printed; **conclusions** are our reading of them and may be wrong.

## Assumptions not yet checked

| # | Assumption | Where it came from | Status |
| --- | --- | --- | --- |
| A1 | Level costs 1 / 10 / 100 (`levelBase = 10`) | the user's first guess, "from the top of my head" | contradicted by E002 on synthetic data; replaced by 2 (D042) |
| A2 | `sizeBase = 1.02` | proposed in conversation as "a small base"; never measured | contradicted by E001, E002 on synthetic data; replaced by 1.05 (D042) |
| A3 | `λ = 1`, `nodeWeight = 1` | proposed defaults | little effect in E001; not tuned |
| A4 | The planted layout (dense packages, sparse edges between) is the "right" structure | a human judgment, the premise of the planted-partition test | open; E003 shows the cost disagrees as soon as packages vary in size or talk more |
| A5 | `levelBase = 2`, `sizeBase = 1.05` | best in E002, on one synthetic generator | holds only for that generator: fails every other shape in E003 |
| A6 | The LCA's size is the right size for an edge | D023 | the joined size (E004) is worse; the LCA's size makes the root dominate (E005) |
| A7 | Planted modules (packages grouped with no extra edges between them) are "right" | the generator's design | E006: modularity dissolves them; E007 plants modules with structure instead |
| A8 | γ 2 at packages, 0.5 at modules; λ 0.1; node weight 1 (D043) | best in E007 and its follow-up | synthetic only; untested on a real project and on deeper hierarchies |
| A9 | Module boundaries should follow the current teams (D064's premise: the team term counts commits by teams other than a module's main one, teams named as they are today, over a recent window) | D064, the user's first reading of Conway's law | **revised by the owner (2026-12-19):** a structure reflects every team that has worked on it, not only today's; a boundary can be a former team's, and still hold after that team is gone. Open: plan CW1–CW4 |

## R191–R192: Apache POI's gains in bytes (D201; 2026-12-27)

**Setup.** The owner: the write-up's numbers should be ones a reviewer weighs, bytes, not gda's counts or cost units.
gda at a422e73 (class files' bytes in the cut section), the POI configuration, `--max-moves 0`, on trunk 3ce8e3c73f,
each patch alone and all four (R191); the full trunk run again with `--expect` (R192). The built jars of `poi`,
`poi-ooxml`, `poi-scratchpad` and `poi-metafile` on the same six trees (JDK 17), and the stack's `poi` jar entries.

**Facts.**
- The class counts equal R186's on every user and tree; both published fingerprints reproduced (the bytes are not in
  them).
- Class files needed, trunk → all four: the renderer 7.5 → 2.8 MB (patch 3), .xlsx 13.4 → 11.2 MB (patch 1 alone
  12.6), .pptx 12.8 → 12.0 MB; the others within 13 kB.
- Built jars per user: only the renderer's change, 7.55 → 6.22 MB (patch 2: the 0.63 MB metafile jar for the 1.97 MB
  scratchpad); the others' within 10 kB, `poi` 8 kB larger with patch 3. A rebuild moves a jar by about 1 kB.
- 7.0 (finding 4): HSSF and the one class moving along are 907 kB of the stack's 3.30 MB `poi` jar, 2.2 MB uncompressed,
  equal to the cut section's carried bytes (25 978 → 23 774 kB): an .xlsx user's POI jars 5.59 → 4.68 MB.

**Conclusions.** Each patch's gain now reads in bytes a reviewer can check against a build. The class files' bytes count
the reached schema classes too, so the OOXML users' needs exceed their POI jars; the write-up says so. Unchecked: how
close a shrinker's output comes to the reach (reach is an upper bound, reflection aside).

## R187–R190: Apache POI's cuts planned in one run (D200; 2026-12-27)

**Setup.** Q165: what the POI write-up had by hand. gda at bd1d74e (D200: each cut reference's kind from the
bytecode, the minor release's reach, the subtree's move with what moves along, the cuts in the fingerprint), the POI
configuration pinned to trunk 3ce8e3c73f: a full search on trunk (R187), `--max-moves 0` on the four patches
cherry-picked (R188); both again from the published configuration with `--expect` (R189, R190). `--apply 1` on a
fresh trunk worktree, compiled with JDK 17, then removed.

**Facts.**
- Trunk: one move, the metafile module (69 classes, -1 191.2); no other.
- Needs, both runs, equal R186's on every consumer (trunk .xlsx 3 589, the stack 2 998; the renderer 1 226 → 383).
- Each finding as a cut, kinds as the patches had judged them by hand:
  - finding 1: .xlsx, four references from the part base into XWPF, all bodies; needs 3 589 → 3 388 (the patch
    measured 3 388);
  - finding 3: the renderer, six references, five bodies and one exception thrown to callers (the patch cut the five,
    Q164 left the exception); needs 1 226 → 382 (the patch: 383, its two new types);
  - finding 5: .xlsx and .docx, three references: a body, an `@Internal` signature, a public signature (the patch
    deprecated that overload);
  - finding 4, on the stack: five references, two bodies, two deprecated constructors and the thrown exception; HSSF
    out with one more class (`MainExtractorFactory`), .xlsx carrying 7 615 → 7 270.
- The first R188 read the exception as a body reference: it is thrown by a private constructor the public ones
  call. Exceptions are now followed through calls within the class.
- On trunk, HSSF out for the renderer would take 397 more classes of `poi` along (ddf, formulas) and still be carried
  through `poi-ooxml` and the scratchpad: the renderer's jars shrink only through the metafile module, as measured.
- `--apply 1` on trunk: 85 files moved, the new module and the scratchpad compile.
- Both fingerprints reproduced from the published configuration.

**Conclusions.** The write-up's numbers and its 6.x/7.0 split now come from one run and its fingerprint; the hand
judgment matched the bytecode's kinds on all five findings, once an exception thrown through a private helper counted
as thrown. Unchecked: the internal markers by simple name (`Internal`, `InternalApi`, `VisibleForTesting`), and
reflection, which no kind shows.

## R186: Apache POI's four patches measured together, one gda on one base (2026-12-27)

**Setup.** A document review of the POI write-up found its class counts taken from four runs and two consumer models.
gda at 6fb2f05, the POI configuration, `--max-moves 0`, on trunk 3ce8e3c73f, on each patch's branch, and on all four
cherry-picked together (no conflict; no file touched twice); the stack's :poi, :poi-ooxml, :poi-scratchpad and
:poi-metafile tests with JDK 17. The P001 branch gained a second commit first: the extractor factories without HSSF,
without reflection (the owner, Q164).

**Facts.**
- Needs (reached) trunk → all four: .xlsx 3 589 → 2 998; .pptx 3 448 → 3 249; the renderer 1 226 → 383; .docx, .xls,
  .doc, .ppt unchanged. Carries (the jars): only the renderer's changes, 8 132 → 7 684.
- Each patch alone: the part base 3 589 → 3 388 (.xlsx); XSLF's two signatures nothing alone, 390 more with the part
  base; the shared layer's 6.x cut: the renderer 1 226 → 383 (its path into HSSF was the extractor factory), the
  others +2 to +5 (the new types); the metafile module changes carries only.
- After all four, the cut section: 5 references (two deprecated constructors, `HeaderBlock`) hold 356 classes of HSSF
  on .xlsx; one deprecated overload holds 388 classes of XSLF on .docx.
- With the metafile patch, gda shows .doc and .ppt carrying 69 classes fewer: it doesn't count the scratchpad's new
  `api` dependency, which no class reference shows (a declaration without use, read only with
  `declaredDependencies`).
- The stack's tests: 8 301 / 4 959 / 3 932 / 71, only the three time-zone failures trunk has.

**Conclusions.** The 6.x patches change one user's jars (the renderer) and two users' reach inside the same jars; the
rest is the 7.0 preparation, now counted. Of the findings, one came from the move search, two from the cut section,
two from reading paths by hand: the cut-and-move generator and reference kinds (M8 b) would automate the rest (asked,
Q165).

## R182–R185: compile edges to supertypes (D199; 2026-12-27)

**Setup.** Disagreement 83's half that the dependency term follows direct references only: per user, an edge to each
ancestor of a class it uses, weight 1, no pull. The four targets on that build (POI R182, gda R183, kept R184, the Gradle
target R185); R185 twice.

**Facts.**
- First R185: the Gradle target's move 33 fell from -230.7 to -30, but six agreed moves of a vendor's file sheets were
  blocked by a cycle: their base move (the vendor's file package) now cost +472, the vendor crossing term +1 125 from
  the new edges, which repeat a reference already crossing.
- The new edges then marked compile-only: they make a dependency exist and count in no weighted term (crossings,
  upward references, the interface, the edge term, the reports' reference counts, the vendor relabelling).
- Second R185: all 40 moves judged before; Agree kept 30 (as R180), Disagree dropped 31 of 34; move 33 at -31, past the
  budget (its remaining gain a consumer carrying seven small classes fewer). POI, gda, kept: the same moves and costs as
  R178, R179, R181.

**Conclusions.** A compiler's need is a dependency, not a reference: counting it as one more reference doubled every
boundary term it touched. As an arc alone it removes the false gain of a class leaving its supertype and costs
nothing elsewhere. The other half of 83 (a dependency reached through another module's `api` priced as a build-file
line) is left: no move turned on it once the compile need was seen. Agreement: no new move on any target.

## R178–R181: typealiases read; the four targets again (D198; 2026-12-26)

**Setup.** R174's move 40 (Disagree: a shared module's interfaces moved without the typealiases they use) priced with
`--try` before and after reading aliases from the sources; then each target's last configuration on that build: POI
(R178), gda (R179), the Gradle target (R180), kept (R181).

**Facts.**
- Move 40: -128.8 (dependency -100, dragged -48, modularity +19) → +1 486.4 (subtreeTie +1 500, dragged -48,
  modularity +34): the module dependency stays, and the interfaces' package ties them to their aliases.
- First try: a false cycle between the Gradle target and its sibling repository, a package of the same name in both;
  aliases now match within one repository. Uses of inlined constants and aliases read: 3 501 → 8 056 on the Gradle
  target (wildcard imports now seen too), 22 on gda, 5 729 on POI.
- POI: the same one move (P004). gda: none. kept: unchanged (a Python project; the same fingerprint as R175). The
  Gradle target: move 40 gone (delta +1 485); one new move, Disagree: a package's context classes to the shared
  module for two module dependencies that are no declarations (both modules reach the old module through another
  module's `api`) and that a supertype left behind would keep anyway.
- Two moves agreed in R149 are no longer proposed on the Python target: it made them (its OCR module holds both files).

**Conclusions.** Erased names (inlined constants, enum names, typealiases) are read from the sources; the rest of
the move-40 kind is the dependency term itself: it prices code arcs as if each were a build-file line, and follows
direct references only, while a compiler also needs a used class's supertypes. Both are open (disagreement 83).
Agreement: the Gradle target's new move 0/0/1.

## R168–R177: the three targets and Apache POI reassessed; a pair's pull saturates; compatible moves; cuts (SL5, SL6, M8; 2026-12-26)

**Setup.** Q157: the Gradle target (R154's configuration and snapshot), kept (R149's, on a fresh snapshot 223 commits
on) and gda (R150's, on today's master) rerun on today's gda as the before (R168–R170), each new move assessed by an
agent with the target's context. Then SL6's weight study on Apache POI (R165's configuration): the fan-in discount at
4, 8, 16 and 32 (R171), a class pair's pull capped at 3, 5 and 10, alone and with fan-in 8, on POI and on the other three
(R172, the Gradle target's). SL5 on POI (R173). The after runs on gda with the pair cap at 5 (R174–R177; gda's layer
order with its `apply` package added; POI with `compatibleMoves`). M8's section on R177.

**Facts.**

- The before: the Gradle target 40 moves, 22 to assess: 17 Agree, 2 Partly, 3 Disagree. kept 1 move, Disagree (a CLI
  command file into the store it calls 30 times). gda 1 move, Disagree (a package missing from the layer order). R165's
  fingerprint reproduced on the new build with the pull as doubles.
- R171: the HSLF helpers' move (disagreement 75) stays at every fan-in threshold (delta -37.7 off, -32.0 to -35.5 on).
  85 of the helper's 106 references go to one enum, used by 4 packages; 16 to a byte reader used by 47.
- The pair cap: on POI at 3, 5 and 10 the helpers' move goes and the metafile move (P004, Agree) stays. kept at 5: the
  CLI command's move goes. gda: unchanged. The Gradle target at 5 (R172): its move 10 goes (Disagree: a framework package
  split by 90 calls from one class to one save helper); one Agree move becomes the same move of its whole package; one
  new move. Fan-in 8 on top changed no move anywhere.
- R173/R177 (SL5): the metafile split gains 1 349 in 6.x and 1 757 in 7.0 without the cap; 779 and 1 187 with it.
- The after: POI 1 move (P004), kept 0, gda 0 (with `apply` in its layer), the Gradle target: the same 40 moves as R172; of its two new ones, one Agree (the whole package of a move agreed before) and one Disagree (a shared module's interfaces moved without the typealiases they use, which leave no bytecode).
- M8 on POI: per consumer, the subtrees whose entering references free the most. An .xlsx user: 16 references from the
  shared code into HSSF free 359 classes (R159's hand-found split); two references (a theme and an XPath helper into
  the slide show format) free 316, PowerPoint's model, from every .xlsx and .docx user. The run takes twice as long.

**Conclusions.** What the moves judged wrong shared was not a utility's popularity but many references from one class
to one other: a table, a mapper, a command and its store. Counting each as coupling overstates how tightly two classes
belong together; saturating a pair at 5 removed three wrong moves on four targets and none right (D195). The fan-in
discount is kept off until another build shows its use. A published library's split pays in two steps, and the report
now says how much in each (D196). The cut section names the splits no single move can show; whether a cut is
compatible (a body call or a public signature) is the owner's call until the read keeps reference kinds (D197).
Unchecked assumption: the cap of 5, chosen between 3 and 10, which gave the same moves on POI. Agreement: the before
17/2/3 on the Gradle target, 0/0/1 on kept and on gda; the after's two new moves on the Gradle target 1/0/1.

## R167: Apache POI's metafile move applied by command (A1, D189; 2026-12-26)

**Setup.** `gda analyze -p <worktree at REL_6_0_1> optimize --config R165 --apply 1 --module-name new-1=:poi-metafile`, in a
detached worktree of the owner's fork; compared with the hand-made patch of the same change (on trunk, by an agent).

**Facts.**
- First try: stopped at a service registration listing both moved providers (the second line's removal met the file
  the first had changed). Fixed: a registration whose every provider moves moves whole, with its header.
- Second try: 72 files moved; one file and its package's tests stayed: `HemfRecord.java` declares a second top-level
  class the move left out, and the test packages with no main class (`…hwmf`, `…hemf.hemfplus.extractor`) didn't
  follow. Fixed: a file's second class goes with the file's own class; a root whose every package leaves takes its
  test packages along.
- Third try: 78 renames, `include 'poi-metafile'`, the module's build file (the origin's plugins, `api project(':poi')`),
  `api project(':poi-metafile')` for the examples. Against the hand-made patch's 85 renames: the 7 left are files trunk
  has and 6.0.1 hasn't. `:poi-metafile:compileJava` passes on the skeleton.
- Left as a checklist: the module-info lines (exports, `provides`), the scratchpad's compatibility dependency (SL5),
  the build's lists (publishing, docs, Ant, OSGi).

**Conclusions.** The mechanical part of a recommendation, file moves, module skeleton and dependencies, reproduces a
person's change; what stays manual is project convention and compatibility policy. The model's own gap shows here
too: a file's second top-level class is a separate atom a move can leave behind.

## R166: R165 on another JDK (2026-12-26)

**Setup.** R165's configuration and gda (2dfdcd7, Gradle 9.9.4) after the machine moved from Temurin to Amazon Corretto
(21.0.13.1.2 for gda, 17.0.21.1.2 for POI's toolchain; Gradle sees no other JDK). `--refresh` (the build read again)
and `--expect` on R165's fingerprint.

**Facts.** "Reproduced: the fingerprint matches": cost 283 462.2 → 281 705.1, the same two moves. The compile step took
14 s for POI's 12 projects.

**Conclusions.** gda's own JDK doesn't change the result. Whether POI's classes were compiled again by Corretto 17 or
reused from the earlier build is not known (14 s suggests reuse): the bytecode across JDKs stays unchecked (RS2).

## R165: Apache POI's run pinned and reproduced (RS2, D187; 2026-12-26)

**Setup.** R164's configuration with the target named (`target.repository`, `target.commit` = the 6.0.1 release's
commit), the history window ending at that commit's date (`historyUntil`), and a comment on every key saying why it
has its value (the owner: a shared configuration explains each setting). Run once, then again with `--expect` on the
first run's fingerprint.

**Facts.**
- The same result as R164: cost 283 462.2 → 281 705.1, the metafile module (−1 719.4) and `hslf.util` (−37.7). The
  pinned window changes nothing: no history weight is on, the history only fills the report's columns.
- The second run: "Reproduced: the fingerprint matches". `--expect` on a report without a fingerprint (R164, before
  D187) stops before the search with an error.

**Conclusions.** On one machine the run repeats exactly. Untested: another machine and JDK for gda itself (the target's
build pins JDK 17 by its toolchain).

## Assessment of the POI runs, R159–R164 (2026-12-26)

**Setup.** An agent with POI's context, read-only on the 6.0.1 sources, judged every move of R160, R161 and R164 as
it did R159's (the owner asked for the Agree/Partly/Disagree analysis); the verdicts are recorded in the private
triage file. Counted here from the first word of each verdict line.

**Facts.**

| Run | What changed | Moves | Agree / Partly / Disagree |
| --- | --- | ---: | --- |
| R159 | consumers per format, closed tools | 40 | 0 / 1 / 39 |
| R160 | split packages priced (D185) | 3 | 0 / 1 / 2 |
| R161 | users as public packages, missing libraries priced | 2 | 0 / 1 / 1 |
| R164 | named services (D186), a renderer user | 2 | 1 / 0 / 1 |

- The metafile module: Partly in R159–R161 (its gain credited to .ppt/.doc users, who keep the classes through the
  scratchpad's re-export), Agree in R164 (the renderer's gain, −1 359, decides it). Applied on trunk, tests pass.
- `hslf.util` → core: Disagree in all three runs (modularity −68 from utility references against 5 from callers).
- `xslf.draw` → core (R160): Disagree, an optional library unpriced; R161's `missingLibraryWeight` removes it.
- Findings: the parts' base Agree, applied and tested; the binary-spreadsheet references and split Partly; reworked
  for fixed names (five of eight groups compatible in 6.x).

**Conclusions.**
- For a published library, what can move comes first: whole packages (D185), public API used outside (consumers as
  public packages), runtime ties (D186), optional libraries. With those in, the noise of R159 (39 Disagree) is gone:
  R164's two moves are one Agree and one Disagree.
- Two gaps no setting closes: the compatibility edge a re-export needs (SL5) and utility references weighed like
  coupling (SL6).

## R163–R164: Apache POI's service providers (SL1, D186; 2026-12-26)

The library of R155–R161 is Apache POI 6.0.1 (named since Q125).

**Setup.** R161's configuration with the service registrations read (D186). R163: every planned consumer reaching a
loader takes every provider of that service. R164: only a consumer naming a service takes its providers; a seventh
consumer, the slide renderer (`org.apache.poi.xslf.util.*`: `PPTX2PNG`, `EMFHandler`), names `ImageRenderer`.

**Facts.**
- 12 providers of 5 services in 3 modules: `ExtractorProvider`, `ImageRenderer`, `MetroShapeProvider`,
  `SlideShowProvider`, `WorkbookProvider`; one loader each (`ExtractorFactory`, `DrawPictureShape`, `HSLFMetroShape`,
  `SlideShowFactory`, `WorkbookFactory`).
- R163: the .xls user's carried classes 1 223 → 7 994 (dragged 3 669 → 23 982), the .ppt user's likewise: through
  `WorkbookFactory` it took `XSSFWorkbookFactory` and with it every module. The metafile classes moved into :poi
  (delta −1 446), the one module every user then carried.
- R164: the users carry what they did in R161, the renderer 7 994 classes (the whole scratchpad for the metafile
  renderers). The metafile packages `hemf` + `hwmf` (68 classes) to a new module, delta −1 719: the renderer −1 359
  (453 classes fewer), the .ppt and .doc users −204 each, the new module +500, one dependency +400. Then `hslf.util`
  (2 classes) to :poi, −38, as in R161.
- Checked in the sources: `hemf` and `hwmf` import nothing else of the scratchpad and nothing in it imports them.

**Conclusions.**
- A service provider is optional: a factory works with whichever providers are on the classpath. Taking every
  provider made the model claim each format needs every other (R163), so D186 takes only the named services.
- With the tie seen, the metafile module's gain goes to the user who renders, as the R159 assessment said it should;
  the .ppt/.doc share stays (users who never render).
- A loader in a plugin module loading a core-level service implemented elsewhere (`HSLFMetroShape` in the scratchpad
  loads `XSLFMetroShape` from the OOXML module): a runtime tie between two sibling modules no build file shows.

**Open.** Applications' entry points don't take providers yet; the services a user needs are named by hand.

## R155–R161: a large open-source library and its split (2026-12-26)

**Setup.** A large open-source document library (Java, Gradle, twelve projects, every jar a named module), its latest
release, in the owner's own fork. The question: is there a better split than its core, OOXML, scratchpad and two
schema modules? R155: the start alone (the generated schema modules frozen). R156: six users as planned consumers
(the spreadsheet, word and slide formats, OOXML and binary). R157: 40 moves. R158: the tool modules closed (D184).
R159: the binary formats' users added. An agent with the library's context assessed R159. R160: the split-package
term (D185). R161: users as public packages, a new external library priced. Measured outside the search: shortest
reference paths between formats and each user's closure with named references cut.

**Facts.**

- R155: one package cycle of 55 packages in the core module, 38 in the OOXML module; bus factor 1 everywhere (84–92 %
  of a module's commits by one person). The survey saw 4 of 12 projects: a Groovy include continued after a comma
  (fixed).
- R156: an OOXML user of any of the three formats needs ~3 300 classes (the same set within 17); the binary spreadsheet
  user 1 001 of the core's 1 223. Paths: the OOXML parts' common base imports three formats' classes; the shared
  spreadsheet layer reads ranges from the binary format's record stream; the shared colour code uses the binary
  palette.
- Closures with the bridges cut: ten references from nine shared or OOXML classes to nine binary-spreadsheet classes
  hold 443 of the core's classes in an OOXML spreadsheet user's closure (1 009 → 566, 44 %); the parts' base, 68 of the
  OOXML module's for that user.
- R157: the shared slideshow API (121 classes) into the OOXML module; library classes into the examples; benchmark
  builders into the core. R158 (tools closed): the slideshow move stayed, the binary-format module came to depend on
  the OOXML module (951 references). R159 (binary users modelled): that move gone; a module for the metafile formats proposed.
- R159's assessment: Agree 0 / Partly 1 / Disagree 39 (counted from the verdict lines). Every class move split a
  package across named modules; enums moved to their one in-build user; generated types without a banner; references
  the class files lack (a SOURCE annotation, inlined interface constants); service providers reached only through
  the module path; a class extending an optional library's class; dead classes drifting into a new module. The
  findings: the parts' base (Agree); the ten bridges, the binary split and the metafile module (Partly: a palette the
  shared enum lacks, public exception names, forwarders that keep the reference, the provider registrations).
- R160: 3 moves, whole packages (the metafile module, a 2-class helper package, a 4-class drawing package). R161: 2.

**Conclusions.** For a library the users are outside the build: modelled as packages they program against, with
tool modules closed and split packages priced, the search proposes little, and what it can't propose (the binary
format out of the core) is held by a handful of references the closures measure exactly. The better split exists
but starts with source changes, not moves: the ten bridges, then the binary spreadsheet code as a module of its own.
Unchecked assumptions: the weights (a carried class 3, a new module 500, a split package 5000).

## R153–R154: variant shapes, both ways, assessed (2026-12-21)

**Setup.** The *Variant shapes* section (F13, D182): enums, sealed types, open interfaces and enums sharing an
interface, each judged for a change into the others. New reads: each sealed type's permitted subclasses, each class's
supertypes, fields, statics, methods, instructions and constructor arguments, each method's `instanceof` tests (cache
versions 29–33). The gathering enums gained each enum's changes in the history window and the modules above its
module. R153 on R147's configuration of the Gradle target, the start alone; an agent with the target's context
assessed its 7 families; R154 with the lessons. gda checked each time.

**Facts.**

- R153: 7 families: 5 enums (4 → beans, 1 → an enum per module), a sealed type of six cases → enum, an interface of
  three objects → enum. Two false-positive kinds closed on the way: abstract repositories a framework implements read
  as stateless implementations; the search's own move generators (stateless objects, a page of logic each) read as
  constants (on gda).
- The assessment: Agree 0 / Partly 1 / Disagree 6 (counted from the verdict lines). Partly: the job kinds, whose cost
  is real (67 changes in the window, each rerunning 24 modules here, 14 test modules by the target's own note) but
  whose cases are already controllers of one base taking their constant: move the enum with the job model into a job
  module rather than reshape it. Disagree: a vendor enum and a category enum (their classes only compared or passed the
  constant), an ML-origin enum (stored data; its behaviour already in beans keyed by it), a response tag (a value
  hierarchy already; at most a sealed base without the tag), the sealed type (its cases pass a path to the base), the
  objects (their properties load large files).
- R154: 3 families: the job kinds → move, the ML enum → move (1 change in the window), the response tag → untag.
  gda: none.

**Conclusions.** Naming alone over-reads: a case class must hold its constant (constructor or getter), and one base
under the case classes means the polymorphism exists and only the enum's place is wrong. State hides in a base's
constructor and an object's statics. The rerun cost (changes × modules above) separates the one enum the owner's goal
is about from keys that rarely change. Unchecked assumptions: the thresholds (a third, three cases, a quarter, 60
instructions, three methods); the sealed → beans and beans → sealed rules fired nowhere yet.

## R152: gathering enums (2026-12-20)

**Setup.** The *Gathering enums* section (F12, D181) on R147's configuration of the Gradle target, the start alone, and
on gda itself (R150's configuration). A new read field, each enum's constants (cache version 28).

**Facts.**

- First cut (a constant's own users in other modules): 46 enums flagged on the Gradle target, every one "beans",
  colours (164 constants), field lists (22 to 82) and project kinds among them.
- With case classes required (naming one constant and named after it, three at least and a quarter of the constants
  used): 5 enums. The job kinds (94 constants, 74 with classes of their own: a service, a controller, a parameters
  class); the systems of record (vendors, 7 of 17); the ML algorithms (5 of 12), all beans; a vendor's category
  enum (6 of 6), an enum per module; a response type in a shared library (5 of 5), beans.
- gda: none.

**Conclusions.** Users spread over modules don't tell a registry from a vocabulary: both are named everywhere. Classes
named after one constant and naming only it are a case's implementation, and they tell the two apart. The three main
finds are the target's known extension points: the job kinds (R151), the vendors (Q33's "vendors as extensions") and
the ML algorithms. Unchecked assumptions: the thresholds (a third for a shared user, three cases and a quarter for a
registry); a generic constant name (`CLIENT`) can match classes not of its case. Not assessed yet.

## R151: the shared job core as a planned consumer (2026-12-20)

**Setup.** R147's configuration of the Gradle target plus a planned consumer: the 15 classes of the job core the owner
named (Q122: the entity, its state and parameters, the repository, the launcher, the base controller; the jobs stay
implementations, the job type enum stays each service's own, Q123), with the sibling service's published modules and
its forbidden framework (another major version, checked in both build files). The start alone.

**Facts.** The core needs 462 classes transitively, 108 of them unloadable in the sibling; the most from a DSL module
(195) and the domain module (126). It reaches an application (its base controller lives in one): the consumer cost
1 000 000 by D067's weight; 2 161 classes outside the published modules (43 220 at 20 each) counted over every class
the consumer's closure brings. The consumer moves offer two moves, both closing a cycle. The job type enum has 40
constants and only metadata; 188 files refer to it, three enumerate it and one switches on it.

**Conclusions.** The shared implementation is far from a module move: the core reaches the DSL and the domain module
and lives partly in an application, on a framework version the sibling can't load. What the model shows is the size
of the precondition, not a move. A closed enum of job kinds in the core is knowledge coupling, not a code cycle: an
interface the core knows plus a registry is the usual way out, and it is the target's design, recorded in a private
finding. Open: which core class pulls in the DSL.

## R146–R150: a table is a database's; feature moves; the reassessment (2026-12-20)

**Setup.** On R145's configuration of the Gradle target. R146: effects from the target's own modules only (D179; the
owner: the sibling service runs its own database, its job table a drifted copy). R147: the feature moves (ED1k as the
owner recast it, Q120: the domain module stays the core, its weakly coupled clusters leave above it) and the writers
of only a cluster's tables moving with it (ED1l), D180. R148: the start alone with the rebuild cost on (weight 1), to
see what slimming the domain module saves in rerun test suites. `--try generator:<Name>` (new) prices every move a
generator offers at the start. R149, R150: the other two targets rerun on this gda.

**Facts.**

- R146: the job table's writers lost the sibling's two modules (five classes); the start cost fell by 3 350. A
  hand-picked up closure of the job entity closed a cycle: it missed users in the module the generator's closure finds.
- R147: the same 40 moves as R145, end cost 3 350 lower (278 706.7). At the start the feature moves offer 173 allowed
  moves (12 forbidden, cycles through the sibling or a new module), the effect moves 121 (179 forbidden). The best
  feature move costs +455; the job area's +1 022 to +3 016. A new module costs 500 and each module dependency 100
  (4 to 13 of them); the modularity gain is tens. The job entity itself is shared (reached from three packages of its
  module or more), so it stays.
- R148: the rebuild term is 67 132 at weight 1; each job-area feature move saves 30 to 81 of it. The job classes'
  users are three service modules every application depends on: a change there reruns nearly the same suites wherever
  the class sits.
- R149 (the Python target): the same 3 moves, all Agree from the triage. R150 (gda): no move.

**Conclusions.** In the target's present graph a job module gains nothing the build terms measure: every application
uses the jobs, so neither dragged classes nor rerun suites drop, and the split pays a module and its dependencies.
What the owner wants from it is elsewhere: one implementation shared with the sibling service in place of its
drifted copy (Q121), which the model prices as a consumer (D068) once the shared part is named, and ownership (the team
term moves by -80 per job group). Unchecked assumption: the three packages that make a class shared. Agreement: no
new moves to assess.

## R139–R145: effects on tables on the Gradle target; the reassessment of all three (2026-12-20)

**Setup.** ED1a–d (D176–D178) on the Gradle target's main, a local clone (the build runs there, not in the owner's
checkout), its last configuration (R092) otherwise. R139: 0 moves, the effects report. R140: the effects term (a
crossing write 100, what one module dependency costs; a read 50; guesses) and the effect moves, 40 moves. R141:
without the configuration's pin on mapped entities (D097's convention, entities stay in the domain module: the owner
now wants that module split, "a dump"). R144: two modules pinned (their own classes) instead of frozen, a dump/load
layer and a test-support module, frozen since R024 to stop the search emptying the first into an application. R145:
the effect moves taking an entity's closure in its module (down: what it uses; up: what uses it). Then the other two
targets rerun with the same gda (R142, R143), the rule after each improvement.

**Facts.**

- R139: 29 tables with effects, every one with its home (the entity's module) in the domain module, the repositories
  in four others: nearly every effect crosses (434 crossing reads, 75 crossing writes). The job table is written from
  four places, two of them in the sibling service.
- R140, R141: the same 40 moves (vendor moves, as since R092); the effects term unchanged (21 700 + 7 500). Every
  effect move forbidden: all entities pinned, by the entity pin, and with it lifted (R141) by the two frozen modules,
  which pin every class they use (67 and 54 domain classes).
- R144: the entities free; an entity alone or with its repositories closes a module cycle (a value type left behind
  refers to it; a repository's base class sits in a shared module that reaches the domain module). Three moves differ
  from R141, the repository base class among them; one moves a class into the dump/load module, which the freeze had
  prevented. The effects term unchanged.
- R145: the same moves and end cost as R144 (282 056.7): no closure move wins. A move of the job entity with its
  closure (7 files) or with its 86 job-parameter classes as well, priced with `--try`, closes a cycle through shared
  base classes (an id generator, an enum dictionary, history types, the API log entity) the job classes use.
- R142 (the Python target, R127's configuration): the same 3 moves, all Agree from the triage. R143 (gda, R137's): no move.

**Conclusions.** The effects term prices a table's writers against its entity's module, so an entity moving with its
repositories but without its writing services gains nothing: the article's cluster takes the operations along, and
ED1d (D178) rejected that. The owner's split of the domain module is held by its shared base classes more than by
any table: a feature module cut out of it either takes the shared classes with it or closes a cycle. That points to a
split in two steps: the shared base types down into a core module first, then the feature modules (jobs among them)
above it, each with its entities, repositories and the services writing its tables. The configuration's old
conventions (the entity pin, the two frozen modules) were bans that hid this: without them the moves name what holds
the split. Open: ED1k (a core-types extraction), ED1l (writers with their table). Agreement: not assessed yet (no new
move of interest).

## R138: package metrics and a project outside git (2026-12-20)

**Setup.** R135's two configurations again with `--metrics` after SB6 (package counts when packages are read:
packages, package dependencies, those on a cycle; upward references under `layers`; files breaking a `forbid` rule;
misplaced contracts at their own level) and SB7 (no history read outside a git work tree). Then the refactored tree
copied without `.git`, the case that aborted in R135.

**Facts.** Before → after the agreed refactoring: packages 10 → 11, package dependencies 19 → 21, on a cycle 2 → 0,
upward references 4 → 0; the module counts unchanged (1 module, 0 dependencies). The copy without `.git` runs through,
the log saying no history was read.

**Conclusions.** A one-module build's refactoring is measurable by plain counts now; the start cost terms (R135)
and the metrics agree. The two package dependencies added are the new report package's own.

## R136–R137: roles as configuration on gda (2026-12-20)

**Setup.** gda after the agreed moves (a snapshot at cdd5f8f), R134's configuration with the report package layered
between the adapter and the Python reader and MCP server. R136: that alone. R137: R136 plus M10 (D175), the two ground
packages' roles from the architecture spec: the data model a package of contracts (`apiModules`) that refers to no
Gradle class, the cost model referring to no Gradle, ASM or `kotlin.text.Regex` (`forbid.*`); `forbiddenImportWeight`
and `contractWeight` 300 (guesses: what a misplaced file costs on the Python project). R137-try: the 29 report-section
files of the adapter's package into a new package, the split the R133 assessment proposed next.

**Facts.**

- R136: 4 moves, the four R134 rejected (the renderer and the extractor into the data model, −22 and −21; two
  source-text analyses into the cost model, −10 and −4), all four Disagree from the triage.
- R137: 0 moves. The roles cost 0 at the start (gda's code keeps them); each of the four moves now pays 300.
- R137-try: +742.8 (modularity +410.8, displaced +290, cycle +40, node +2). The adapter calls three of the sections
  (dead code, library weight, split scope): the split makes a package cycle.

**Conclusions.** The roles the architecture states, written as configuration, remove the last rejected moves without
a ban: each still shows its price under `--try`. The run ends with nothing to recommend, which for gda after its
agreed refactoring is the expected verdict. The split of the report sections from the adapter is a matter of role,
not of ties: modularity rejects it by 411 and it needs the three sections the adapter calls to move first; it stays an
idea. Agreement over the self-run: R129 0/3/17 → R132 1/2/5 → R133 3/1/6 → R134 3/0/4 → R137 no move left.

## R135: the self-run's agreed moves applied to gda (2026-12-20)

**Setup.** The three moves R133–R134's assessments agreed with, made in gda: `MoveReport` and `Assessments` to a new
package `me.blzr.gda.report` (with their four test classes), `PackageCycles` to `optimize`. Measured on R134's
configuration at 0 moves: before on the snapshot at f105a72, after on a clone of it with the refactoring applied
(uncommitted), the report package layered between the adapter and the Python reader and MCP server.

**Facts.**

- The tests: 289 before, 289 after, all passing; nothing else changed (imports, package lines, the architecture spec).
- Start cost −8 263.8 → −8 571.1 (−307.3): upward 80 → 0 (four references, the cost model calling the cycle
  finder), cycle 40 → 0, modularity −8 592.8 → −8 782.1, node 105 → 107 (the new package). The three moves' deltas in
  R134 summed to −274.3. The layers section reads "Nothing depends on a higher layer"; no package cycle is left.
- `--metrics` counts modules only: in a one-module build every count is 0 and shows nothing of the change. A project
  outside git (a copy without `.git`) aborts the run at the history read instead of skipping it.

**Conclusions.** The refactoring did what the moves priced, a little more (the report package in a layer of its own
rather than the adapter's). The plain metrics need a package-level count for a one-module build (packages, package
arcs, package cycles, upward references): open, SB6; the history read on a project without git: open, SB7.

## R131–R134: gda on itself with package layers (2026-12-20)

**Setup.** R130's configuration (gda's snapshot at f105a72, one module, package depth) plus M12 (D173): `layers` over
packages, from the architecture spec (the cost model and the data model at the ground; the readers; the adapter; the
Python reader and the MCP server; the commands), and displaced files and cycles counted at packages. The layered
Python project's starting weights: upward 20, lifted 50, displaced 10. R132: modularity's resolution at packages 1
instead of 2. R133: the MCP server's package below the commands (R132's assessment: it starts gda by its main class's
name and uses no command), a single file offered a new package beside its own (D174), the layers section reading
packages (SB5). R134: `cycleWeight` 20 per package dependency on a cycle. Each run's new moves assessed by an agent
with gda's context.

**Facts.**

- R131 (resolution 2): 16 moves, every one decided by modularity (a single file up to −258 against a lift's 50);
  the cost-model package moved into a new module, eight analyses to a new package and seven of them back.
- R132 (resolution 1): 8 moves. **Agree 1, Partly 2, Disagree 5.** Agree: `PackageCycles` into the cost-model package,
  which breaks the one package cycle (upward −80). The MCP server moved into the Python reader to escape a wrong
  layer; the move report into the commands' package (lifted +50, modularity −111); four files down into the two ground
  packages, the only gda packages they import.
- R133-try: the move report into a new package −109.4 (modularity −121.4, displaced +10, node +2), into the commands'
  package −52.5. The search had never offered a single file a new package.
- R133: 10 moves; the move report, then the triage file, into a new package. Over all 10: **Agree 3, Partly 1,
  Disagree 6** (the five new: 2/1/2). Disagree: the adapter moved into a second new package, away from the reader
  and cache it uses, while a file left behind calls it (a cycle at `cycleWeight` 0); the two new packages merged
  (node −2, modularity −1.2): a shared caller, no shared role.
- R134 (cycle 20): 7 moves, all judged before: **Agree 3, Partly 0, Disagree 4.** The adapter stays. Left: the renderer
  and the extractor merged into the data model (node −2 each, −22 and −21), two analyses reading source text into
  the cost-model package (−10, −4).

**Conclusions.** At package level the module-level knowledge carries over: layers keep files out of the commands'
package, the cycle price keeps the adapter with its reader. Resolution 2 at packages, chosen on planted partitions
(E007) and never checked on a real package level before, made a large package's size decide every move; 1 removed
that (a guess, confirmed on one run). The agents' recurring right answer, a package of its own, was unreachable for
a single file. What remains is a package's role: a file moves down into a ground package because that is all it
imports, and the cost has no notion of "plain data" or "the general model". Agreement: R129 0/3/17 → R132 1/2/5 →
R133 3/1/6 → R134 3/0/4. The agreed change for gda: `MoveReport` and `Assessments` to a `report` package,
`PackageCycles` to `optimize`.

## R130: the self-run's report bugs fixed (2026-12-20)

**Setup.** R129's configuration after SB1–SB4: chains and the net result compare each file's own group (its package
at package depth), comments are skipped when reading configuration keys, a library only named as a type is listed
apart, the module-local section is left out of a one-module build, a test idiom's rotations count once.

**Facts.** The same 20 moves, their verdicts taken from R129 by the triage. The chain lines name package moves
("`BuildModel` model → extractor; `TreeRenderer` render → extractor; `StructureAdapter` structure → extractor" for
moves 2, 4 and 5); the net result lists 16 analyses and 5 command files ending in `new-2`. No configuration key, no
module-local section; the annotations library on a line of its own; one test idiom instead of three.

**Conclusions.** The report reads right at package depth; the moves are still R129's: the model needs package-level
knowledge (M12).

## R128–R129: gda on itself (2026-12-20)

**Setup.** gda's own build, a snapshot clone at f105a72 (the run's Gradle build runs there, not in the checkout).
One Gradle module, so `depth = package`; everything else at its default: only the node, exposure and modularity
terms price a move. R128: the empty run (`maxMoves = 0`). R129: 20 moves, `minGain = 1`. An agent with gda's
context assessed the 20 moves. gda is public, so names here are gda's own.

**Facts.**

- 73 source files (the atoms), 2 663 edges. `structure` holds 49 of them: the reader and adapter, about 35 report
  sections, the move report. One package cycle: `optimize` ↔ `structure`, on one edge (`Layout` calling
  `PackageCycles.components`).
- R129 ran in 3 s, cost −5 711.5 → −6 642.0. The moves: `MoveReport` to `optimize` (−295), `StructureAdapter` to
  `model` (−252), then with `model` into `render` and into `extractor`; eight analyses to a new package; six
  analyses and the history weigher into `cli`; `CostFunction` out of `optimize` into `cli`; the whole `cli` package
  twice into new packages.
- Assessed: **Agree 0, Partly 3, Disagree 17.** Partly: the move report and the assessments file leave `structure`
  (to a `report` package, not where they went); `PackageCycles` leaves it (to `optimize`, which breaks the cycle).
- By kind: a file leaving the big package for any small one, tie or not (3); an analysis pulled into the command
  calling it, the composition root (7); whole packages merged (4); a hub pulled out of its own package (1); a new
  package of files sharing only a caller, gaining less than the alternatives the report lists for it (2).
- Report bugs at package depth: every chain line (D170) says "nothing moves", the net compared at the module level
  where all files are in `:`; the ties-per-module table shows only `:`.
- The keys that would hold the moves don't reach packages: `layers`, `freeze`, `apiModules` and the cycle term are
  per module; `displacedWeight` and `liftedWeight` count modules.
- The start report's sections on gda: a configuration key `a.b` read in a doc comment's example; the nullability
  annotations library counted as used by 2 770 methods; 72 of 73 classes "public, but only their module uses them",
  meaningless in a one-module build; one test idiom listed once per rotation. Real: `DeclaredDependencies` in four
  unrelated groups, `format` and `mb` copied three times each, eight sections taking the same three parameters.

**Conclusions.** Modularity alone, at package level, is blind to what a package is for: it rewards leaving a large
package and joining whatever a file's strongest caller holds, and a composition root calling every analysis is
everyone's strongest caller. On the Gradle targets the module terms (dragged, applications, vendors, layers) carried
that meaning; inside one module none applies. What gda needs for a one-module build is the module knowledge at
package level (layers first), and references from a composition root that attract nothing. The structural
problems the run points at are real: `structure` mixes the reader, the analyses and the report, and the cycle hangs
on one call. Open: M12–M14, the report bugs (SB1–SB4 in the plan).

## R127: chains named per move, command lines as data, functions to split (2026-12-20)

**Setup.** The owner's Python project on the snapshot, R126's configuration, with three additions to what gda reads and
reports: each move names the chain it belongs to and its net change (M9, D170); a tuple of strings naming a command
table's key path refers to what that entry reaches (PY22, D171); a part split off by an upward import whose function's
statements divide between the import and the file's own members is listed as a Split Phase (PY21, D172).

**Facts.**

- The job list's five command lines into the command table are seen: the runner now reaches the command files.
  Counted first as deferred imports, they made the command functions used from a lower layer, and one file's part was
  split off to move down to the jobs (−12.7); as a kind of their own that adds no edge to the cost, that move is gone.
- Split Phase, first: three functions, one only because its other lines used the file's logger (a name 40 of 135
  files bind). The data folder's summary appeared only once a dict returned whole counted by its entries (its folder
  facts and its models list are entries of one dict). With a top-level name many files bind left out: two functions.
- Both judged **Agree**: the summary's lines (32 and the models entry, 38–39) are the owner's own to-do item; the
  installer's wait splits into the core's process wait and the secret store's agent wait, the second called by the
  one caller already at the top (the owner's item 19 names that import). Gaps: a local variable crossing the split
  (the wait's deadline) is not listed as a parameter; which callers read which entries of a returned dict is not seen.
- The moves: 3, each judged Agree before: **Agree 3, Partly 0, Disagree 0**; no chain among them.

**Conclusions.** Some changes the owner wants are no move of a file: a function split by statements is one, and the
report can name it with its lines. A command line is a dependency to show, not an import to price. Agreement holds at
3/0/0 for the moves, with two Agree recommendations beside them.

## R123–R126: a part's closure, lookups by name, imports counted once (2026-12-20)

**Setup.** The owner's Python project on the snapshot, R122's configuration. R122's assessment: the catalog part (a
settings page's catalog, moving to the core) left behind the module-level merge building it at import, its builder
and two constants; the summary part moved whole where only its models list should. R123: module-level statements
counted under the name they build (D164). R124: lookups by name as references (D166), and the part closed over
private reads and the tables read with it (D165). The report's tests line counts a part's own tests, and a part's
members enter its verdict's hash (D167). R125: an import repeated in several functions counted once (D169). R126:
R125 without R122's lift exemption for parts split off by an upward import (D168).

**Facts.**

- R123: the catalog part takes the merge, its builder and the two constants (12 members); the moves as R122's. The
  triage first gave the grown part R122's verdict (a key names the part, not its members): fixed (D167), the four
  part moves re-assessed. **Agree 3, Partly 5, Disagree 0**: the three unchanged parts' verdicts held; the catalog
  part now self-contained (it can live in the core alone), but a section table rebuilt from its private merge stayed
  in the page, and so did the tables a command reads with the catalog.
- R124, first try: the tables-read-together rule counting functions too took nearly the whole page into the part
  (the page's handlers read the catalog with the drawing functions), which then moved to the steps. Names only
  (D165): the part takes the section and when-applies tables (14 members) and moves to the core (−28.3).
- R124: the two command parts no longer move (−549, −722 in R123): the core's table reaching them through `getattr`
  is now a reference, and moved, they would add dependencies on a cycle (19 → 21).
- R124 assessed: the catalog part **Agree** (item 17's catalog, layering and validation, self-contained; every caller
  served from the core; the page keeps the drawing): **Agree 4, Partly 2, Disagree 0**. It also found the report's
  count of a command file's references to the part wrong: 56 for 8, the file importing the page in seven functions,
  each import counting every use in the file.
- R125: imports counted once, the references fall from 3 171 to 2 411 (a quarter were such copies), and the moves
  change: the catalog part's modularity falls from −32.3 to −6.5 (−2.5 in all), and the runner's part calling it,
  split off by its upward import and exempt from the lift price, moves up into the viewer instead (−3.6) for the same
  upward reference. The secret store's commands no longer move (+2.6).
- R126: without the exemption, 3 moves, each judged Agree before: **Agree 3, Partly 0, Disagree 0**. The data folder's
  summary part (Partly in R122, the owner preferring a split of the function) no longer moves.

**Conclusions.** A part is a file of its own only if it carries what builds it at import; the reader now attributes
module-level code to the names it builds, which also keeps a table of a file's functions from gluing its halves.
Reading together is evidence for tables, not for functions. A lookup by a literal name is a reference like any other:
seen, the move it hid closes a cycle, which is what the assessments said in words (publish the command, then move
it). An upward reference is fixed by moving the callee down or the caller up; with the
caller's part exempt from the lift, the search took the wrong one as soon as the counts were honest, so the exemption
(added in R122 on no verdict) is gone. Earlier runs' modularity was inflated where files repeat local imports: R095–R124's
numbers stand as measured, with that bias. Agreement: R122 3/5/0 → R124 4/2/0 → R126 3/0/0. Open: splits below the
function (PY21), command lines kept as data, net moves (M9).

## R118–R122: a file split by its users, the lift price, `--try` (2026-12-20)

**Setup.** The owner's Python project on the snapshot, R117's configuration. The aim: the change two earlier
assessments asked for and three pins stood in for, a page's settings catalog moved to the core while the page stays
(the owner's to-do item 17). R118: PY16c built (D161), the page unpinned. R119: `upwardWeight` 5 → 20 (5 was a guess
equal to a reference into a plugin, never tuned). R120: the page pinned again, a pin now keeping the file and freeing
the parts a split extracts (D162). R121: `liftedWeight` 50 (D160, a guess: more than the largest lift judged wrong,
−27). R122: a part split off by an upward import exempt from the lift. `--try` (D163) priced the moves asked about.

**Facts.**

- R118: 8 files split by their users, the page among them: its part is the function changing a setting with
  what it uses (the catalog, its check, the error type: seven members), what a lower layer (the background runner) calls.
  No move takes it: `--try` gives +12.2 to the core (modularity −21.8, upward −10, against the split +20, its scope
  +14, displacement +10). The split ends R111's Disagree whole-page move (−28 only as a joint move of both parts).
- R119: the part to the core (−17.8: upward −40); then the page's rest to the steps (−11, modularity alone) and the
  part on to join it there (−29.8: the split's price refunded). Net, the whole page in the runner's layer again.
- R120: pinned, the page stays; the part to the core (−17.8) stays there. The data folder's summary part (D159) moves
  to the steps beside the model catalog it reads (−29.2). But the address helper of the ground goes up to the store
  for its one upward import (−10.5): R103's Disagree back, which upward 5 had fought (+5).
- Measured on R095–R117's judged moves, by the direction in the owner's layer order: up 17 Disagree, 2 Partly,
  2 Agree (both in R097, before the layers); down 7, 5, 4; into a plugin 0, 2, 3.
- R121: the helper stays (lifted +50); so does the summary part (a lift too). Disagree dropped 36 of 36.
- R122: the summary part moves again (−29.2), the catalog part (−17.8); 8 moves, two not judged before.
- R122 assessed: **Agree 3, Partly 5, Disagree 0** (2 new, both Partly). The summary part removes the store's one
  upward import, but the owner's fix splits the function: only the models list leaves, the folder's facts stay
  (its callers read different halves of the returned dict). The catalog part goes the owner's way, but is not whole:
  the module-level merge of the plugins' declarations into the catalog stays behind (the core's copy would refuse
  every plugin's setting), so do two constants the catalog's literal reads, and so do the catalog's sections, which
  the other callers read beside it. The report's test lines counted the whole file's tests, not the part's (PY19).

**Conclusions.** A file split by its users is the move the assessments named; it needs an upward price that values
the import the order forbids (20, not 5) and the page's home kept by a pin that holds the file, not its extracted part.
The layer order is also a place: a file moved up it was nearly always wrong (D160); a part extracted to go up is the
exception. What the search still lacks: net moves (R119's chain, M9), the cut of a single upward import as a move
(M11), a part's closure over module-level code and the siblings its users read together (PY20), and splits below
the function (PY21). Agreement: R117 3/3/0 → R122 3/5/0, the two new moves the right direction, each one step short.

## R116–R117: the split fixes and the last role (2026-12-20)

**Setup.** R115 assessed on the snapshot: **Agree 3, Partly 4, Disagree 2** (6 new verdicts, 3 cached). Its findings:
a command table filled at module level made its functions look unused once the file split (module-level code's uses
of the file's own names were dropped); the upward-import split took one part per file, so the second plugin's twin
command stayed behind; a chain moved the command line's options and run commands through an unrelated module (three
moves for two destinations); a command reached by `getattr` and by a job's command line looked free to move. R116:
the two split fixes. R117: R116 with the model catalog pinned where the architecture names it.

**Facts.**

- R116: both plugins' command functions go to their plugins (−693, −504); the chain is gone; 7 moves, the model
  catalog into the core the one judged Disagree (cached from R115: each module should declare its models, to-do
  item 15; the move is won by the data folder's upward import of it).
- R117: 6 moves; the triage: every earlier Disagree dropped (36 of 36); the five judged moves Agree 3 (the OCR
  plugin's two files, the secret store's commands), Partly 2 (the OCR command function: the core still calls it by
  name until the plugin publishes it; the card contract: the core, not the runner); the sixth, the Whisper command
  function into its plugin, Partly too (the same name lookups; and one owner decision proposed as two moves).
- R117 assessed: **Agree 3, Partly 3, Disagree 0**. Its assessment found the split parts' report lines counting
  the whole file (callers, tests to change, dead code), not the part.

**Conclusions.** Agreement over the investigation, by run: R095 4/6/20, R103 4/3/14, R111 4/1/2, R115 3/4/2, R117 3/3/0. The Disagree went by four routes: configuration of the owner's architecture (labels, layers, roles as
pins and freezes), what Python is (the `__init__` pinned, imports by name, no `dragged`), the price of a move
(displacement, least gain), and part moves (splits). What is left are Partly verdicts naming gaps: references by name
(PY18), shapes beside the registry (M10), splits by users (PY16c), net moves (M9).

## R112–R115: Python file splits (2026-12-20)

**Setup.** R111 assessed on the snapshot: **Agree 4, Partly 1, Disagree 2**. The two Disagree (the settings page
into the runner, the data folder into the viewer) and the Partly (the installer into the viewer) each moved a whole
file where the assessment named the part to move: the settings catalog to the core, the summary and its import of
the model catalog out of the store, the restart handshake beside the launcher. R112: Python files split by cohesion
(D158, `classSplitWeight` 20 and `splitScopeWeight` 2, guesses: a split costs two moved files' review, each changed
importer 2). R113: a function alone importing a layer up split off (D159). R114: such a part labelled by the plugin
its import reaches. R115: the settings page and the data folder pinned where the architecture puts them.

**Facts.**

- R112: 17 files split into 40 parts; the data folder not among them (its summary and its move code share a size
  helper); the installer split (its restart pair), whose whole-file move its split's price then blocked. Moves as
  R111, the installer's aside.
- R113: 9 files split by an upward import. The data folder's two parts moved together (−17); the command line's
  OCR command function, split off, went to the launcher (−271: entry points the plugins got through the command line).
- R114: labelled, that function goes to OCR's module (−493); then the command line's options and run commands move
  to the root module and on into the jobs (a chain of three moves), which earlier runs judged wrong.
- R115: the two pinned files stay; 9 moves, 6 not judged on these sources.

**Conclusions.** The cohesion split doesn't separate what the assessments asked for: a file's halves share data or a
helper. The upward-import split does name one real change (a plugin's command into the plugin, the owner's to-do
item 13), and its label sends it there; but it moves a dependency into the plugin (the command line's options), and
the search follows with a chain. What the files need is a split by users (PY16c), and chains reported as net moves
(M9). R115 sent to an assessment.

## R104–R111: R103's verdicts worked off; a snapshot; the price of a move (2026-12-20)

**Setup.** R103 assessed by an agent with the project's context: **Agree 4, Partly 3, Disagree 14** (one Partly
cached from R095; tallies checked by the verdict lines). Then one change per run. R104: a price per displaced file
(D155, `displacedWeight` 10, a guess: two references into a plugin). R105: R104 on a fixed snapshot of the project (a
local clone at one commit: the live tree changed during R096–R104, the owner working through the lean-core to-do
list), with three fixes from the assessment: no package references (D154 revised), sources hashed for Python's triage
(the hash was of empty text, so cached verdicts were never checked), an absolute project path read as such. R106: the
configuration the assessment found missing (the new plugin as a module, application, label and entry point; the
plugin list in the lowest layer). R107: dynamic imports read (PY13, D157), and a transition named after a plugin
labelled the core's. R108: `dragged` off. R109: the store's schema file pinned, the plugin list's module frozen.
R110: `minGain` 1 (D156). R111: the transitions' package frozen too.

**Facts.**

- R103's assessment: the 11 moves gaining under 10.3 were all wrong; the Disagree's gaps were moves gda can't make
  (split a file, cut one import), references it doesn't see (an import by name, SQL tables), roles it doesn't know
  (the transitions only the upgrade may import, a package's defining file, a dependency-free leaf), modularity
  pulling a hub down, and `dragged` counting every file of a module as carried, where Python loads what it imports.
- R104: the tail went (14 moves; the last ones gaining 0.0 to 0.2 were transitions, unseen references).
- R105 (snapshot): 13 moves; the triage judged none "on the same sources", rightly: the old verdicts carried the
  empty hash, and the sources had changed.
- R106: the plugin's transition moved into the plugin by its name (−283), fixed in R107; R107: the transitions no
  longer move (PY13).
- R108: without `dragged`, the upgrade plan into the transitions, the process guard into the launcher and the
  throttle into an attic are gone (9 moves).
- R109–R111: the schema stays; the card contract stops landing in the plugin list's module (R109) and in the
  transitions' (R110), and goes to the core (R111); `minGain` drops a 0.0 move (R110). R111: 7 moves: the plugin's two
  files, the secret store's commands beside it, the settings page into the runner, the data folder into the viewer,
  the installer into the viewer, the card contract into the core.

**Conclusions.** Of R103's 14 Disagree, configuration fixed the roles (pin, freeze, labels, layers), PY13 the unseen
imports, the displacement price and the least gain the noise, and `dragged` off the attics. What remains in R111 by
the earlier verdicts is two moves of a whole file where part of it should move (PY16: Python file splits). R111 sent
to an assessment on the snapshot.

## R099–R103: the `__init__` references and pin, the plugin list's module, the layer order (2026-12-20)

**Setup.** The owner's Python project, R098's configuration (the per-pair plugin price off, the plugin's two files
labelled) with one change per run. R099: PY12 as references (each file referencing its package's `__init__` and its
ancestors' in the same module), the R096 pins removed. R100: the plugin list as a module of its own. R101: the core's
layer order from the project's own architecture (the ground < the archive and the secret store < the runner and the
jobs < the frames and the data's upgrade < the launcher), `upwardWeight` 5, a guess: what a reference into a plugin
costs. R102: R100 with gda pinning every `__init__` (D154 corrected). R103: R101 with a module in no layer above them
all, and the pin. The working tree held the owner's unfinished work (a new plugin); its one new file moved into it in
each run.

**Facts.**

- R099: no docstring-only `__init__` of a module's own package moved. Three moved still: the transitions' package
  `__init__` (it holds their registry; its one user outside is the upgrade plan, −65), and the empty `__init__` of
  two packages whose children are all other modules (nothing in their own module references them).
- R100: the plugin list's move into the core (R098: −808, foreign entry points and dragged files from grouping it
  with the launcher) is gone; the list still moves into the core late (−6), the registry reading it.
- R101: the start's upward references weighed 65 (13). Move 4 put 21 files of the ground into the plugin list's
  module, which no layer listed: a module in no layer was free, so the whole ground escaped the order (−36).
- R102: no `__init__` moves; otherwise R100's moves.
- R103: a module in no layer above them all: upward references at the start 190 (38: the core's references into
  plugins count now). No escape; 21 moves, all of R095's 20 Disagree gone (triage: dropped 20 of 20). Left: the
  plugin's two files into it (−331, −312), single files moved down the order to their users above (the settings page
  into the jobs, −35), or up the order to drop their own upward import (the data folder into the viewer, −38: its
  import of the model catalog, which the earlier assessment says to cut instead), and a tail of gains under 10.

**Conclusions.** A package's `__init__` is a fact, not a weighing: pinned (D154). An order with holes is no order: a
module outside it must sit on top (D153). The layer order stops files moving up to their users, but not a file moving
up to escape its own upward import, which the code fixes by cutting the import: the move kind gda lacks (M5's). The
tail of tiny gains asks for a significance rule. R103 sent to an assessment.

## R096–R098: R095's Disagree verdicts, one cause per run (2026-12-20)

**Setup.** The owner's Python project, R095's configuration, one change per run, each a hypothesis for a group of
R095's 20 Disagree verdicts. R096: every package's `__init__` pinned. R097: R096 with a plugin's two neutrally named
files labelled the plugin's. R098: R097 with the per-(module, plugin) price off. Not assessed: the report's triage
carries R095's verdicts for the moves that came back. The project's working tree held one new, unfinished file of the
owner's (one move of it in each run, the same kind as the `__init__` moves).

**Facts.**

- R096: the seven `__init__` moves are gone, and the move they set up (a file joining a moved `__init__`): 8 of the
  20 Disagree. The reader draws no reference from `import pkg.mod` to `pkg/__init__`, so a docstring-only `__init__`
  looks unused, and moving it saves its `dragged` (21: seven plugins × 3).
- R097: the two files move into the plugin (−332, −323), the largest gains after the merges; R095 moved one of them
  into the core instead (Disagree): 9 of 20 gone.
- R098: the three concentrating moves are gone, and with them the moves that undid part of the merges: 19 of 20
  gone. The one left moved the data folder into the ground package, keeping its load-time import of the model
  catalog on the cycle.
- R098's 25 moves: 2 into the plugin (R097's), 1 configuration miss (the plugin list into the core, R095 Partly), 16
  on modularity alone between the core's own packages (the settings page into the job queue, the installer into the
  viewer, the archive into the ground package; one judged Partly in R095), 5 parking files the plugins carry unused
  in leaf modules no plugin reaches (a source's throttle into the transitions' module; the GPU lease and the model
  catalog with three more files into the ground package), 1 the unfinished file.

**Conclusions.** R095's Disagree verdicts had four causes, each confirmed by removing it: the pair price gamed by
concentration (3 moves, 7 500 of 8 581), the `__init__` files the reader saw as unused (8), a label from a file's name
(1), and single files moved between the core's own packages (8). The first three are confirmed by removing them; the
last is a kind, not a setting: no change removed it, and with the larger terms off it is 21 of R098's 25 moves. Inside
one label gda has no roles, so modularity alone moves files across the core's layers, and `dragged` rewards an attic. Plan: PY12
as references rather than a ban, DM6 (a layer order) raised to high, M7 (no attic).

## R094–R095: the owner's Python project against its target architecture (2026-12-19)

**Setup.** The owner's goal for the project from R093, also its own written architecture: a lean core, and modules
that publish and consume services through a registry, "like the Eclipse platform". Modelled with gda's terms, no new
term: each plugin the build's list names a module (D151) and an application (nothing may depend on one; a core file
one plugin alone uses weighs on the others, D055); the launcher wraps them; the plugins' manifests entry points.
R094 priced dependencies on plugins (`applicationArcWeight` 2000) and module cycles (`cycleWeight` 300, D150). R095
priced the boundaries per file and reference with gda's vendor labels, one per plugin (misplaced 300, crossing arc
1 500, crossing 5), the cycle term off. Assessed by an agent with the project's context (read-only), R095 only.

**Facts.**

- One module cycle held 12 of 16 modules; three of its modules reach each other at import time, the rest through
  deferred imports (the assessment, from the report's cycle section).
- R094: 30 moves merged core modules into one another (−2 384, −1 356, −478) and moved core files into a plugin the
  core already depended on (`ocr`); the merges escaped the cycle term, the swallowing cost nothing.
- R095, first try: 36 plugin files misplaced at the start: a module path with dots got no label. Fixed (module names
  split on dots); start: 12 forbidden module → plugin dependencies, 26 crossing references.
- R095 assessed: **Agree 4, Partly 6, Disagree 20.** No move removed a reference from the core into a plugin (26 →
  26); 7 500 of the 8 581 gained was the per-dependency term, earned by gathering the files reaching into plugins
  into modules that already had those dependencies, merging two surfaces of the program.
- The report listed another target's 153 verdicts (fixed, D152), and nonsense package renames for dotted paths
  (fixed, D152).
- Beyond the moves, the assessment wrote 15 findings for the owner (private): unused imports holding 2 of the 4
  plugin → plugin dependencies, core files reading a plugin's results by implementation, a plugin's private helper
  used by another, two load-time imports holding the cycle's core.

**Conclusions.** gda's terms describe the target architecture's boundaries well enough to measure them (the start
cost's terms and the report's sections were the assessment's evidence), but not to reach it: the moves gaming the
per-dependency price show that what the architecture asks for, a reference replaced by a registry service, is no
move gda can make. The plan's M5 (an inversion through a service) and M6 (pricing references, not pairs) follow; so
do Python's own gaps (a package's `__init__` moved, unused imports unseen, dynamic imports unseen).

## R093: the first run on a Python project (2026-12-19)

**Setup.** The owner's own Python project (one distribution, standard library only, about 13 subpackages), read by
the new Python reader (D147) on the system Python 3.12; nothing of the project ran. A minimal configuration:
`maxMoves = 20`, `historyDays = 365`, every weight at its default.

**Facts.**

- 129 source files and 73 test files parsed in about a second, no syntax errors; 12 modules, 129 atoms, 1 184
  edges from 3 075 references.
- The first attempt stopped: the start held a module cycle, which a Gradle build can't have. With D148: one
  strongly connected set of 8 of the 12 modules, logged. Most imports between those modules were local (inside a
  function).
- 20 moves, cost −1 709.5 → −2 182.8, the search 1.4 s; the run 18.8 s, 16 s of it scanning the tree for Kotlin
  constants, which a Python project has none of.
- Among the moves: whole packages into the root package, the root's `__init__` moving out, single files between
  subpackages. Not assessed.

**Conclusions.** The reader and the rest of gda fit: no change past the read but the cycle rule. The defaults were
tuned on JVM builds and the run is unassessed, so its moves are no recommendation yet (PY11). Local imports and
module cycles are the Python project's most visible structure, and gda shows neither yet (PY7, PY8).

## R092: the previous configuration rerun on both repositories' current sources (2026-12-16)

**Setup.** R090's configuration unchanged; the target eight days on (one new module dependency, two renames, a
formatter applied to nine modules, feature work), the sibling moved to its main (106 commits on). gda: report
sections only since R090 (D141, D142).

**Facts.**

- Start cost 346 768 against 331 463. Largest shifts: the sibling's API application drags far less of the target
  (dragged 7 296 → 672, library MB 6 109 → 1 035); misplaced +7 200; modularity credit −24 215; the target's
  applications' library MB −12 830.
- Read: 114 classes split into parts (133), 14 interfaces split by clients (20), 2 828 inlined-constant uses (3 235).
- 35 of 40 moves the same as R090's, deltas within a few percent; two the same move with more classes (two
  vendor-feature groups grown by the new work).
- New: a vendor feature package added since R090 leaving the application for its vendor module (−3 757, the
  largest new one); a framework helper leaving the common library for its one application (−269); in the sibling,
  an API client package split out of its application into a new module (−234; an artifact, see the correction).
- Gone: a small reader class (both copies) toward the utility library; three model classes toward their application.
- Triage: 21 of 40 moves keep their verdicts; 19 to assess, most of them unchanged moves whose classes' sources
  changed (the formatter, feature work), so their cached verdicts no longer apply.

**Assessment** (an agent with the target's context, the 19 moves the triage listed): Agree 13, Partly 4,
Disagree 2. The two Disagree: a health-indicator bean taken out of the shared library (an entry point reached through
a library's abstract base, plan Q105), and the sibling's split (below). Of the Partly: a stop on the way to a vendor
module, a vendor-neutral class riding with a vendor group (the next move takes it back), a build convention, a helper
moved without its package. One earlier Agree changed its target: shared vendor helpers written since now belong in
the vendor module, not the application. A model gap seen on the way: a split class's part inherited the whole class's
test (the test covers the part that stays).

**Correction (same day).** The sibling repository's API application failed to compile in this run (the log: "some
projects failed to compile; reading what was compiled"); R090's read had compiled it. Its start-cost fall above
(dragged 7 296 → 672) and its split move are artifacts of that read, not of the sibling's changes. Plan Q104.

**Conclusions.** The recommendations are stable under eight days of ordinary work: the new moves come from new code
(a vendor feature placed in the application, as the earlier vendor-feature findings did), not from the model. The
verdict cache keys on sources, so a formatter pass on a module invalidates every verdict there: unverified whether a
whitespace-insensitive key would keep them.

## P001: a profile of the target's whole test suite (2026-12-08)

**Setup.** The target's whole test suite once, in a detached worktree (the owner's yes), with the JDK's flight
recorder attached to every test JVM through a Gradle init script (no target file edited); samples folded per module
and by the first project frame. Private: `runs/test-profile.md`.

**Facts.**

- 2 741 tests in 21 modules, 1 failure (a timing flake in an assertion's bound); 913 s wall with a cold compile.
- The two largest modules: outside test cases 59 % and 89 % of their test task; container lifecycle 46 % and 71 %;
  55 and 44 database containers started, about 4–5 s per spec. Per spec: container start 1.2–1.3 s, init script
  0.2 s, migrations 2.1–2.6 s (the largest part), container stop 0.6 s.
- The migration library is 56 % and 76 % of those JVMs' own CPU samples, about 70 % of it one quadratic comparison
  (each of 426 change sets against each of 389 seeded history rows, a regular expression per comparison).
- Inside the slowest spec the JVM used about 5 % CPU; 93 of 98 native samples were database socket reads or writes:
  the in-test time is round trips, not computation. Not counted: the recorder drops socket reads under 10 ms.
- Project code is 29 % and 9 % of those JVMs' samples: an interceptor around every repository call, the job path,
  spreadsheet handling, a tree search recomputing lowercase strings per node.

**Conclusions.**

- The suite's slowness is setup, as the team measured, but the migrations dominate, not the container start: a shared
  container saves both; skipping migrations after the first context saves the quadratic validation too.
- The round-trip and per-row constants Q99 needs aren't in this profile: a second run needs the socket events'
  threshold at 0 (or a count of driver calls) to measure them.

## R090: the core-system API modules pinned (2026-12-08)

**Setup.** R089 plus the vendor API modules' packages pinned (Q90: each holds its system's API service on purpose; two
findings that emptied them, judged Agree before, withdrawn).

**Facts.** All 40 moves judged before; Agree kept 31 of 77 (R089: 33, the two withdrawn findings' moves now pinned),
Partly 9 of 39, Disagree dropped 32 of 32.

**Correction (the owner, same day).** The two moves are good: they isolate vendor code from the business logic; the owner's point was that the modules stay, each keeping a contract, not that the services stay. The pins are dropped; R089 remains the reference. What follows was the misreading.

**Conclusions (withdrawn).** The owner's design overrode two verdicts the agents agreed with: an agent judging from the code saw
an implementation in an API module; the owner meant the module as the system's API layer. A verdict is only as good
as the intent it can read; the pin carries it now.

## S019: the undo journal, expected against actual (2026-12-07)

**Expected** (the owner's MVCC idea, D138): M / about a quarter of a step: undoing a trial was half of edge counting.

**Actual:** M / none. Same deltas with and without; three alternating pairs of ten moves gave means of 114 s without
and 118 s with, within the machine's spread (90 to 141 s for the same build). Noting each change (a lookup and four
list slots, values boxed) costs about what counting the edge back cost. Withdrawn. The earlier caches (D133) paid
because they removed whole recomputations; this one only swapped one kind of per-edge work for another.

## R089 and three findings verified in worktrees (2026-12-07)

**Setup.** R089: R087 with the package its owner keeps general pinned (`pin = <package>.*`, now accepted). Agents
applied three findings in detached worktrees of the target (the owner's yes, Q89), built, tested and measured each
with `--metrics` before and after (`historyUntil` fixed, the read taken again).

**Facts.**

- R089: all 40 moves judged before; Agree kept 33 of 77 (the best so far), Partly 7 of 39, Disagree dropped 32 of 32.
- A payload moved to its one user module, a dead model deleted: 2 074 → 2 073 tests, 0 failures; classes dragged −15;
  the library credit the model gave (≈ −380) didn't happen (a convention library: D140).
- Auth and cron beans moved to the module of their only users: 2 089 tests, 0 failures; dragged −15, foreign entries
  −5; the library move dropped (two Grails applications use it; the read sees no Groovy).
- An API-module declaration replaced by the one client it was kept for: 1 768 tests, 0 failures (a network-bound
  test failed once on the unchanged base and passed alone); application libraries −24.2 MB summed (about 6 MB on each
  of four applications), dragged classes unchanged. The model had said 7.5 MB and 1 480 classes.
- On top of it, a vendor's update method split out of a shared service into the vendor's module, the client line
  deleted: 1 768 tests, 0 failures; application libraries −210 MB summed (about 53 MB per application), dragged
  −3 072, module dependencies −1. The model can't propose a method split; an assessing agent did (R079).

**Conclusions.**

- Verified effects: the two declaration findings remove 234 MB from four applications; the class moves alone remove
  little. The model's library figures were off both ways: a convention library credited, a client's weight missed
  because it was never stale.
- Declarations used through re-exports (D129) and convention libraries (D140) were the right corrections; a method
  split remains the agents' (plan Q35).

## R087–R088: convention libraries weigh nothing; labels from content amended (2026-12-07)

**Setup.** R087: R085 on the build with D140 (libraries nine in ten modules declare weigh nothing) and D139. R088:
R087 plus `vendor.fromContent` with D135 amended after R086's review. A second worktree check (moving auth and cron
beans to the module of their only users) in between.

**Facts.**

- R087: library megabytes at the start 95 959 → 88 382 (the convention libraries' weight gone); all 40 moves judged
  before; Agree kept 32 of 77 (R085: 28 of 74), Partly 7 of 39, Disagree dropped 31 of 32. The one Disagree kept: the
  package its owner's specs keep general (R085).
- R088: 10 classes relabelled (R086: 29); Agree kept 31 of 77, Partly 8, Disagree dropped 31 of 32: no move better.
- The worktree check: builds, 2 089 → 2 089 tests, 0 failures; classes dragged −15, foreign entries −5. A library
  move the finding proposed was dropped: two Grails applications use it, and the read sees no Groovy sources.

**Conclusions.**

- D140 helped the triage (four more agreed moves kept) by removing credit the build can't deliver.
- Labels from content, even amended, changed no recommendation on this build: kept off by default.
- Grails code is a blind spot of the read (plan).

## R085–R086 and a verified finding: team isn't vendor, labels from content (2026-12-07)

**Setup.** R085: R082-check (tie 300, window fixed) on the build with D136 (a misplaced class's commits all foreign)
and D137 (each move's Tests line; test fixtures read, so the read was taken again on sources moved since). R086: R085
plus `vendor.fromContent` (D135). An agent judged R085's 6 new moves and reviewed R086's 29 relabelled classes. An
agent applied a finding (a payload moved to its one user module, a dead model deleted) in a worktree, built, tested
and measured it.

**Facts.**

- R085: Disagree dropped 31 of 31 judged before, Agree kept 28 of 74; new moves Agree 4, Partly 1, Disagree 1. The
  Partly moved an interface below the module defining its parameter's typealias (bytecode shows no typealias); the
  Disagree moved a package its owner's specs keep general on purpose.
- Tests lines on 29 moves; right on four of six judged, the counts inflated by spec file facades, one own test missed
  for the same reason (folded since).
- R086: 29 classes relabelled, the same 40 moves as R085. Review: 11 right, 17 wrong, 1 debatable. Wrong: 16 customer
  configurations (a core registry's members) labelled with the one vendor they configure, and a vendor utility with
  one helper touching another vendor's fields made a bridge. D135 amended.
- The worktree check: builds, 2 074 → 2 073 tests (a deleted test), 0 failures; classes dragged onto applications
  −15; the model's library credit (about −380) did not happen: every module declares that library through a
  convention plugin. The first after-measurement saw nothing: the read cache was keyed by path only (D139, D140).
- D138's journal: ten moves of R085 gave the same deltas with and without it; 106 and 128 s with, 124 and 113 s
  without, while the worktree's tests ran: no difference measurable under that load.

**Conclusions.**

- D136 left no rejected move proposed; agreed moves kept fell (31 → 28) on sources that moved, so the two effects
  aren't apart. Unchecked.
- Labels from content need the class's family, not only its references: a registry's member is the core's whatever
  it configures.
- A finding verified in a worktree is the only measure of a library credit: the model counted a library leaving that
  no move can remove.

## R082-check, R083–R084: the caches checked, the tie calibrated, numbering measured (2026-12-07)

**Setup.** R082 with `historyUntil` at its start (D134) on the cached build: an identity check of D133. R083 and R084:
the same with `subtreeTieWeight` 150 and 600 (300 in R082). A ten-move profile of the current build (JDK flight
recorder) to measure what numbering atoms and groups could still save.

**Facts.**

- R082-check: the same 40 moves and costs as R082 to the last digit; 8 min 28 s, 9.7 s a step (R081: 41 s).
- Triage (Agree kept / Partly kept / Disagree dropped, of 74 / 38 / 31 judged): 150: 32 / 7 / 30; 300: 31 / 8 / 30;
  600: 25 / 9 / 31, and 7 new moves.
- The profile: edge counting is 51 % of the search; hash-map lookups and string comparisons inside it 37 %; the
  closures 21 %. A tweak skipping runtime-arc refreshes measured 121–128 s for ten moves against 110 s for the
  build without it: within the machine's run-to-run spread (the same build gave 99.5 s and 110 s at different times).

**Conclusions.**

- 150–300 is a plateau; 600 overshoots (six agreed moves lost). Unchecked: the seven new moves at 600.
- Numbering everything could save at most the 37 % the maps take: 1.6× at the very best, 1.2–1.4× realistically,
  for a large change (L). Not worth it at 10 s a step; a gain under the ±10 % spread can't be measured without
  repeated runs.

## S018: the package tie, expected against actual (2026-12-07)

**Expected** (plan Q67, from the Partly analysis): S / high: 4 of the 7 open Partly entries fixed.

**Actual:** S / high. Small: a pair set and a counter beside co-change's. High: R082 dropped 30 of 31 moves judged
Disagree before, against 23 of 27 in R080, and kept more agreed ones; but only after cutting the "one above" half the
analysis proposed, which R081's assessment showed pulling classes toward hub packages. The proposal's rule was right
for its four cases and wrong for the build's catch-all packages: an agent's proposal needs a run before its rule
holds.

## R081–R082: the package tie; a step three times faster (2026-12-07)

**Setup.** R081: R080 plus `subtreeTieWeight = 300` (D132, a guess: one misplaced class), a class referring to a
class of its own package or one above it. An agent judged its 14 new moves. R082: the tie narrowed after that
assessment (same package only, one pair per class pair, no subtype-to-supertype pair). The same R081 run repeated with
D133's caches, under the JDK's flight recorder.

**Facts.**

- R081: 128 split ties at the start (38 400). Agree 7, Partly 3, Disagree 4 on the new moves. Disagree dropped 26 of 27
  judged before (R080: 23 of 27), Agree kept 21 of 66 (R080: 28 of 65). The "above" half pulled classes toward
  catch-all parent packages (two Disagree), fought agreed moves through a framework's base package in the parent
  (+1 500 to +8 600), and a class split in two counted each use twice.
- R082: 29 split ties at the start (8 700). Disagree dropped 30 of 31; Agree kept 30 of 73, Partly 8 of 38; 39 of 40
  moves judged before; the new one Agree. The one Disagree kept is the neutrally named single-vendor package (plan Q71).
- Speed: R081 again with D133: the same 40 moves and costs to the last digit, 14 min 40 s instead of 30 min 13 s
  (15 s a step instead of 41 s). The profile then: edge counting 27 %, the missing-library count 20 % (cached since),
  closures 13 %, cluster candidates 8 %, cycle checks 6 %. R082 with the missing-library cache: 13 s a step, 10 min.

**Conclusions.**

- The same-package tie keeps tails with their package at no cost to agreed moves: R082 is the best triage so far (one
  Disagree left of 31). Unchecked: the weight; 300 was not varied.
- "One above" isn't a tie: a parent package is as often a hub or a framework as the home of a feature.
- The step time is now mostly hash lookups keyed by names: numbering atoms and groups is the next speed-up.

## R080: declarations used through re-exports; alternative implementations (2026-12-07)

**Setup.** R079's configuration, the model with D129 (a declaration used only through its module's `api` exports
holds while that use lasts) and D131; `describeLibraries = true` for the new *Alternative implementations* section
(D130, report only). 40 moves.

**Facts.**

- 22 declarations unused by code split into 17 stale and 5 used through re-exports.
- The first move is now the split part of the shared library's admin service (a vendor's update) leaving the library:
  −18 025, of it dragged −16 722 over four applications, against −13 692 for the same part in R079 (move 3, Agree).
  The greedy search takes it through the core application module first and on to the vendor's module at move 15.
- End cost 245 864 (R079: 246 652). Library megabytes at the end equal R079's (−1 034 libraryMB): the end layout keeps
  the same libraries off the same applications; D129 changed the order and the credit, not the result.
- Triage: 38 of 40 judged before; Disagree dropped 23 of 27 (the 4 kept are R079's single-class vendor tails, which
  D129 doesn't touch). The two new moves are R079's agreed move in two steps: Partly (the stop on the way), Agree.
- Alternative implementations (from a three-line catalogue): HTTP clients 5 alternatives (the framework's declarative
  client in 7 modules, OkHttp in 3 generated clients and 2 hand-written modules, the JDK's client in 4 modules, two
  Apache clients brought only by other libraries); JSON 2 (one used in 20 modules, the other in 3); the SDK's HTTP
  transports 2 (one used by one class, the other transitive). OkHttp's two major versions sit side by side (one brought
  by a chat-service client). 13 service-interface candidates before filtering framework hooks and one publisher's
  family, 2 after (JAX-RS body providers: not alternatives, kept out of the catalogue).
- Site summaries: good for libraries with their own site (OkHttp), generic for a framework's umbrella site, empty for
  some project sites; the POM's description is often enough.

**Conclusions.**

- D129 credits the right move earlier and with its real reach; the run's outcome is otherwise R079's.
- The alternatives section turns "which HTTP client do we use" into counts per module; the frozen generated clients
  carry most OkHttp uses, so consolidating there is a generator option, not a move.

## R079 assessed; the Partly verdicts; the replay's cycles (2026-12-07)

**Setup.** An agent with the target's context judged R079's 22 new moves (read-only on the target). A second agent
classified every Partly verdict so far (52 rows, 30 keys, plus 18 in keyless early reports: 48 entries) by what the
expert disagreed with. Then R079 replayed from its checkpoint with the blocked moves' witness (D131).

**Facts.**

- R079: Agree 12, Partly 5, Disagree 5 (counted from the verdict lines). Agreement over runs: R001 1/6/13 → R016
  13/6/1 → R079 12/5/5. Most agreed moves repeat filed findings; one finding grew by two packages written since.
- The disagreements: constants-only objects and an 8-line private holder moved alone for the vendor term (3);
  a vendor's package under a neutral name counted as core, so the crossing term pulled a planner out of the vendor's
  module (1); a hand-written client folded into its service module (1). The Partly ones: tests the move must carry (3),
  the team term pulling neutral code into its owners' vendor module (1), a move inside the sibling a better finding
  covers (1).
- D128 counted an API module's declaration as stale though the module used the client that API module re-exports:
  fixed as D129.
- Partly: 41 of 48 entries are closed by later changes; 7 open (5 problems), 4 of them a class leaving the classes of
  its own package subtree that use it. The Partly share fell from 30–40 % (R001–R040) to 11 % (R079). In 98 of 185
  assessed moves the vendor term paid ≥ 85 % of the delta: 36 Partly, 12 Disagree.
- 22 judged moves showed "blocked by a cycle". The witness: in the agreed service moves, each service referred to its
  own contract (`X^`), extracted after the move was judged and left behind. Replayed with its parts (D131), the moves
  showed their real state: two fought by a term (+41, +125); the cycles left are real (a helper package not moved yet).
- A look at the start with `--max-moves 0` had emptied R079's checkpoint: fixed (no moves, no save).

**Conclusions.**

- The vendor term on single-class tails is the main remaining source of disagreement; a package-subtree tie
  (plan Q67) is the cheapest fix the data supports. Unchecked: its weight (300, a guess) and that no agreed move drops.
- "Blocked" in the dropped table needs its witness to be read; without it the table misled the assessment into
  suspecting a bug where the replay, not the model, was stale.

## S017: declared closures, expected against actual (2026-12-07)

**Expected** (plan Q33): M / medium: a stub application's reach shrank by no move (R050).

**Actual:** S / high. Small: the arcs reuse D083's build-file reading and fit both closure traversals in a few lines
(the second traversal was the bug, R079). High: the library term had been crediting savings six times larger than the
build files allow, and pricing each stale line found a ready finding the declared-but-unused list had shown unpriced.

## R079: stale project declarations in the closures (2026-12-07)

**Setup.** R075's configuration (the library weight, `libraryMBWeight = 30`, a guess) plus `declaredDependencies = true`
(D128, Q86): a module's runtime declaration of another that none of its classes uses is a fixed arc of the
applications' closures. 40 moves. Then the same with no moves, for the new *Stale project declarations* section.

**Facts.**

- 22 stale declarations in the target. They add 27.7 MB of libraries to the start (832 of 95 593 libraryMB), 22 MB of it
  on the public API.
- The first two attempts drifted (the incremental cost against the cost from scratch at move 10, 256 772 vs 252 659):
  the from-scratch closure, a second traversal, lacked the arcs; the unit test passed without them, as in its case the
  arcs changed no total. Fixed, and the test made to depend on them.
- R075's first move (a three-line helper out of the common library, ~197 MB off the public API) is gone. The 40 moves
  save 34 MB of libraries in all (1 034 libraryMB), against R075's 214 MB (6 414); 24 MB of it on the sibling's
  private API.
- The section prices each declaration alone: the public API's declaration of the application library 22.1 MB and
  1 646 classes; the application library's declaration of a vendor's API module 7.5 MB and 1 480 classes on four
  applications. That one is not dead: the library uses one client the API module re-exports (`api`); declaring the
  client instead is the fix (a private finding, ready). The other 20: almost nothing alone.
- Triage: 18 of 40 moves judged before; all 22 moves judged Disagree before stayed out. The 22 new moves were not
  assessed in this run.

**Conclusions.**

- The code-only closures overpromised library savings sixfold here: a move's gain needed a build-file edit no move
  makes. With the arcs, a saving reported is one the build files as they are would see.
- The stale declarations' price belongs in the report, not the search: deleting a line is a change of its own (and
  cheap), and the section turns the declared-but-unused list (D083) into priced findings.
- A declaration "unused" by bytecode may carry another module through its `api`: the section says replace, not delete.

## R078: configuration keys (2026-12-07)

**Setup.** R058's configuration, no moves; the configuration keys section (D126), refined twice.

**Facts.**

- First pass: the declarative HTTP clients' service addresses showed as unread (12 keys): they are read through
  placeholders inside the client annotations, written with an escaped dollar in Kotlin. Two keys read into nullable
  parameters showed as undefined.
- After counting every placeholder and nullable parameters: three role ids in one module's development configuration
  are read by no Kotlin or Java code (the web framework's Groovy application may read them: not scanned).

**Conclusions.**

- The target's configuration is tidy; the section is cheap insurance, low value here, as the plan expected.

## R077: methods to move (2026-12-07)

**Setup.** R058's configuration, no moves; the move-method section (D125), refined three times in this run.

**Facts.**

- Feature Envy in its strict form (refers to its one caller more than to its own class): one method.
- Its looser companion (a method in another module than its one caller, not touching its own class) first listed the
  framework's repository query methods (abstract declarations whose generated bodies fold into the class); with
  interfaces, abstract classes and generated references left out: 51 methods, utilities of the shared libraries used
  by one class elsewhere (a MIME guess used by one upload controller, two name builders used by one quality check,
  concurrency helpers used once).

**Conclusions.**

- In this Kotlin code a method rarely envies its caller; it envies its parameters. The useful signal is the far-away
  function with one user: moving it removes a reason for a shared module to exist in its users' closures.

## R076: constants across files (2026-12-07)

**Setup.** R058's configuration, no moves; the constants section (D124).

**Facts.**

- 38 names declared with one value in several files: job parameter keys repeated in an event, a history entry and the
  job type (`"coreSystemCode"`, `"fileInfoId"` four times each), chat channel names in two notifier classes, the
  spreadsheet layout constants of two policy report files.
- 25 names with several values: each report's sheet and drop-down names (`Dropdowns` and five variants), a code length
  of 6 for two parsers and 10 for a third, data file paths under one name.
- Long strings under several names: a time zone, a vendor's broker domain code.

**Conclusions.**

- The repeated job parameter keys belong with the job parameter role interfaces (a private finding): one declaration.
- The per-report sheet names are the mirrored export/import stacks' layer (F8): a report declaration would hold them.

## R075: the library weight as a cost term (2026-12-07)

**Setup.** R058's configuration plus `cost.libraryMBWeight = 30` (L2, D122; a guess: a 48 MB library dropped from one
application weighs about 1 400, like 470 dragged classes); 15 moves. (A first start ran without the weight: a script
took the header comment naming the key for the key itself.)

**Facts.**

- At the start the term is 94 762 (about 3 160 MB over 11 applications and consumers, each library once per
  application); the applications carry 280 to 420 MB each by the model.
- The first move: a three-function authentication file from the common library to the domain module, delta −11 021,
  of it `libraryMB` −5 899 for the public API alone: its only reference to the common library was that file (the thin
  dependency section shows the same arc held by one call). Two more moves cut the term by 63 and 452.
- The other moves are the run's usual vendor moves (the vendor misplacement term still dominates).

**Conclusions.**

- The term finds the cheap, large wins: an application tied to a heavy shared library by one call.
- The model's closure follows class references; the build's declared but unused dependencies (F031) bring the same
  libraries at run time. The real saving needs both (a private finding); closures from declared dependencies too is
  plan Q33.

## R074: classpath clashes (2026-12-07)

**Setup.** R058's configuration, no moves; the clash scan over each deployable's runtime jars (D121).

**Facts.**

- The REST API's 1.x and 2.x jars side by side in six applications: 54 shared classes, all differing; its `javax` and
  `jakarta` generations share 137 classes, 13 differing.
- The two applications of the web framework: the servlet API against the embedded server's copy (83 classes, all
  differing), the persistence API's `javax` and `jakarta` groups (207 shared, 58 differing), the expression language,
  the transaction API, three logging bridges for one logging API.
- Equal copies: the web-services runtime held twice (1 358 classes), the XML binding runtime under two groups (548).

**Conclusions.**

- Differing copies are latent bugs (which class loads depends on the classpath's order): excluding the older API jar
  is a small pull request per pair; equal copies are only weight, a candidate for the library-weight proposals.

## S016: the SDK split's proof of concept, in the owner's fork (2026-12-07)

**Setup.** The packaging proof of concept (Q80) rebuilt from lists the standalone tool writes, in the approved
container (Q82); a pull request inside the owner's fork (Q79) with the analysis and the tools to reproduce it: the
analysis and slimming as two single-file Java programs reading class files' constant pools, the pom generator and a
measuring script.

**Facts.**

- The standalone analysis reproduces gda's numbers exactly (core 630 classes, 4.5 MB; async 2.9 MB; one user's
  11.0 MB and 3.9 MB; level B's 523 kept and 2 798 stubbed classes); its slim jar matches the build transform's to the
  byte (2 300 026).
- 67 jars, every class once: requests and marshallers 7.7 MB (the verifier's floor), core 4.6 MB, the largest family
  3.2 MB; the verify module's classpath 17.7 MB against 47.8, its eight calls linked and marshalled.

**Conclusions.**

- The tools stand without gda, so the proposal can be checked by the SDK's maintainers on any service jar.

## S015: slimming a generated client jar in a build, levels A to C, and a native runtime (2026-12-07)

**Setup.** A private finding's prototype in a detached worktree of the target (the owner's yes, Q83): a Gradle artifact
transform in its build logic, applied to every classpath, slimming the machine-learning SDK jar with lists gda writes
(`--keep-list`, `--stub-list`), and dropping other platforms' native libraries from the SDK's native runtime jar. The
modules' test suites and a throwaway smoke test (a real client against a closed port) on each level.

**Facts.**

- Level A (every class the client names kept, other operations' deep shapes dropped): 25.7 MB extracted of 47.8,
  7.8 MB jar of 15.3; 2 627 tests pass; the eight operations link and marshal.
- Level B (the unused operations' 2 798 named classes as empty stubs of the same name, flags and superclass, written
  from the constant pool without a library): 4.9 MB extracted, 2.3 MB jar; 1 997 tests pass; no unused operation
  compiles any more.
- Level C (no class for unused operations): the client fails to link, `NoClassDefFoundError` on another operation's
  request. The SDK fork's proof of concept met the same: a split needs every request and marshaller next to the
  client (a 7.7 MB jar), and reflection over the client needs every response too.
- The native runtime: 13 platforms' native libraries are 48.7 of its 49.5 MB; keeping the deploy platform's and the
  dev machines' leaves about 9.2 MB; 1 637 tests of the two modules using it pass.
- A base request class others extend had been taken for an operation (a family of its own): fixed; 397 operations in
  64 families.

**Conclusions.**

- The JVM verifier, not the code's needs, sets the floor: every operation's request, marshaller and (for reflection)
  response must exist; stubs satisfy it at a tenth of the size.
- A build can bring a 48 MB client to 4.9 MB for one application today, with compile-time protection; the upstream
  split would bring it to about 11 MB for every user without build tricks.

## R071–R072: external libraries per application (2026-12-07)

**Setup.** R058's configuration, no moves; the read with each deployable's runtime jars (D120). R072 fixed what R071
showed.

**Facts.**

- 8 deployables, 221 to 264 runtime libraries each, 334 to 396 MB extracted.
- R071: libraries no class refers to (a database driver, a logging backend, a web-services runtime, framework
  integrations) were proposed for removal, and a dependency shared by several unneeded libraries counted under each
  (one application "saved" 93 MB on a 0.8 MB integration).
- R072: code libraries an application doesn't need: 4.7 MB for the main service and its function packaging, 60 to
  155 MB for the others. The largest proposals: a 49.5 MB native library the cloud SDK's transfer client uses, needed by
  two controllers of the main service and carried by six applications; the machine-learning SDK (47.8 MB) in five
  (before the private finding's move); a chat SDK (13.4 MB) in two; the storage, key and secrets clients in the two
  API applications.
- Slimming: the machine-learning SDK's needed part 3.6 MB of 47.8 (its operations' closures); a spreadsheet schema jar
  0.5 of 15.3 MB; a scripting runtime 10.8 of 18.5 MB.

**Conclusions.**

- The convention plugin that gives every module the whole cloud SDK set is the root of most weight: libraries belong in
  the modules whose classes use them.
- Runtime-only libraries can't be judged from bytecode; they are listed to check, not proposed.
- The weight should become a cost term (L2), so the optimizer proposes the moves itself.

## R070: a library moved out of the common module, verified (2026-12-07)

**Setup.** A private finding verified in a detached worktree (the owner's yes): the cloud SDK's machine-learning
client, given to every module by a convention plugin and to every application by the common library, moved with its
one service class into a module of its own; a scheduler using it moved from a shared library to the application. Tests
before and after; runtime classpaths; `--metrics --baseline`.

**Facts.**

- Tests after: 1 995 in 8 modules, 0 failed (before, one date-dependent failure, unrelated).
- The SDK (47.8 MB extracted) left the runtime classpaths of four of six applications; the first step alone removed it
  from one: the shared library's scheduler kept dragging it into three.
- gda's metrics: modules +1, module arcs +6, classes dragged −10, suites per change +0.41.

**Conclusions.**

- The structure metrics miss the biggest effect: an external library's size on each application. A metric (and a
  term) for it is the gap (plan L1).
- Verifying found a step the finding lacked (the scheduler): runtime classpaths per application are worth checking
  for any dependency move.

## R068–R069: mirrored export and import classes (2026-12-06)

**Setup.** R058's configuration, no moves; F8 counting the library's wrappers toward mirrored pairs (R068), then
pairing export and import classes by name across the target (R069).

**Facts.**

- R068: with wrapper calls counted, 31 more classes work with the spreadsheet library; only one export/import pair
  reaches 20 calls on both sides.
- R069: 19 stems pair export and import classes by name, 120 classes; 11 stems have all four roles (API, controller,
  job parameters, service) on both sides.

**Conclusions.**

- The mirrored code is a stack per report, not a pair of services: the DSL candidate is a report declaration that
  drives both sides (a private finding), which the library's call counts alone didn't show.

## J001: splitting an SDK's service jar (2026-12-06)

**Setup.** `gda analyze jar` (D119) on a public cloud SDK's machine-learning service jar, version 2.44.10, the one the
target uses; the target's eight operations (found in its sources: list, describe and create for models, training jobs
and transform jobs) as `--uses`. The SDK's sources were cloned (shallow, sparse) to read its code generator's
options; nothing of it was built or run.

**Facts.**

- The jar: 8 073 classes, 47.8 MB extracted (the public issue reported 33 MB for an older version), 15.3 MB
  compressed; its `model` package 7 050 classes, 40.6 MB.
- 398 operations in 65 families. One operation's closure: median 0.1 MB, largest 6.2 MB.
- The core (the 13 client classes, 3.4 MB, shared shapes and infrastructure): 1 328 classes, 9.9 MB. The largest
  family jars: models 3.0 MB, clusters 2.7, inference 2.5, pipelines 1.8; a search family of 2 operations reaches
  6.3 MB.
- The target: the core and its three families, 2 118 classes, 14.7 MB; the lower bound, the client and its
  operations' closures, 430 classes, 5.8 MB.
- J002, two refinements: the asynchronous client and its paginators' publishers as a jar of their own (294
  classes, 2.9 MB); families reaching more shared bytes than their own (search and 8 small ones) depend on the
  owners' jars instead of making the shapes shared. The core falls from 9.9 MB to 4.5 MB (synchronous client 1.5 MB,
  shared shapes 2.5 MB, the rest 0.5 MB); the target's need from 14.7 MB to 11.0 MB; the lower bound from 5.8 to
  3.9 MB.
- The target gets the SDK through a convention plugin and its common library, so every application carries it;
  one class calls it (a private finding).
- The SDK's code generator has a `shareModelConfig` option, read in its sources: a second service (the only use,
  a streams client) generates its client into a sub-package and its models into the first service's model package,
  both in the first service's Maven module (its validator: "kept together in the same module"). It joins two
  services; it doesn't split one. It shows the generator already separates the model package from the client's;
  generating one model package into several modules is new work.
- Split packages: the SDK's jars declare an automatic module name, so one package across several jars breaks users
  on the module path (fine on the classpath). A constraint of any split that keeps packages.

**Conclusions.**

- A family split cuts the target's need by 77% (to 11.0 MB) with no class leaving its package; per-operation
  minimisation (3.9 MB) is the bound. Finer jars (by resource instead of family: the model family has 38
  operations, the target uses 3) would close most of the gap.
- The synchronous client (1.5 MB) names all 398 operations: below it, only splitting the client itself, a breaking
  change.
- Unchecked assumption: a family jar can be left off the classpath while the client names its classes in method
  signatures (the JVM loads lazily; whether linking the client needs them is to check on a real run).

## H001: does the history window matter? (2026-12-06)

**Question** (the user). Does 30, 90, 180 or 365 days of git history change which modules count as often changed?
And do commits and churn agree?

**Setup.** The private build's git history (about 2 000 commits in 90 days, anonymized): per module, the commits
touching its main sources and the lines added and removed, for each window; Spearman rank correlation of the
modules between windows and between metrics. A scratch script; the same numbers the `commits` and `churn` metrics
give.

**Facts.**

- Commits: module rankings correlate 0.96–1.00 between any two windows; the top four modules are the same in all.
- Churn against commits, same window: 0.94 at 30 days, 0.86–0.88 at 90 to 365. From 90 days on, churn ranks
  regenerated client modules first (a regeneration rewrites tens of thousands of lines no one edits by hand).
- The first run of this script found that `git log --format=@` is invalid (git takes a lone word for a named
  format); gda's commit metric had the same bug, unseen by its parser tests. Fixed (`tformat:@`) and covered by a test
  reading gda's own history through git.

**Conclusions.**

1. **The window hardly matters for commits**; 90 days is a safe default, 30 already tells the same story.
2. **Churn needs generated code excluded** before it means anything on long windows; commits are the sturdier metric.
3. **Parsers need one test against the real tool**, not only prepared text.

## R066–R067: the rest of the catalogue (2026-12-06)

**Setup.** R058's configuration, no moves, the F6 reader (D117); R067 fixed what R066 showed.

**Facts.**

- R066: data clumps were flooded by an enum constructor's synthetic parameters, a data class's `copy`, and each clump
  split into dozens of triples; duplicated methods by configuration DSL lambdas and inline functions' comparators,
  with `Object` as the common supertype; one message chain, safe calls breaking the rest.
- R067: data clumps: the job framework's three parameters (user context, job, parameters) in 76 controllers; a client
  id, a domain id and a data-source id together in 24 classes (32 methods); a domain-scoped triple with a user id in 16
  and 12. Message chains: 4, each in 2 or 3 classes. Duplicated methods outside lambdas: 1 (a JSON writer in four
  reference-data converters). Abstractions with one implementation: 35, 7 used by nothing but their implementation.

**Conclusions.**

- Data clumps are a real signal: the client, domain and data-source ids travel together, a scope object to be;
  the job framework's triple is a parameter object for its invocation.
- Message chains and duplicated named methods are rare in this Kotlin code; kept, cheap.
- Abstractions with one implementation need a reader: some are seams (a searcher, a log service), some leftovers.

## S014: F6 expected and actual (2026-12-06)

- F6 the rest of the catalogue: expected M / medium; actual M / medium: data clumps useful, chains and duplicates
  rare on this target, 35 single implementations to review.

## R062–R065: aliases, alike classes, DSL candidates, test setup, vendor trees (2026-12-06)

**Setup.** R058's configuration, no moves; each run added readers (D113–D116) and fixed what the previous one showed.

**Facts.**

- F9 (R062): 108 aliases, no value class. The client id alias is used 566 times and its names declared raw 33 times
  in 9 modules; 20 aliases have raw declarations. 9 new candidates; the time-zone id (45 raw declarations) comes
  only from job parameter fields. Pairs of aliases of one type in one signature: data-source id and domain id
  (UUIDs) in 107 signatures, client id and system code (strings) in 38. Duplicates: none in the target's own
  unfrozen sources.
- F9 d (R063, frozen projects and the sibling included): 18 duplicated aliases, all of one type each: two vendor id
  aliases declared three times (a domain module and two generated clients), 13 declared both by the target and by
  the sibling (client id, system code, user id, job ids, secret id, S3 key, spreadsheet row and column ids).
- F11 (R063): services and controllers grouped by their injected repositories; and the export-parameter group (22
  classes) showed no common supertype because two lacked it. R064, injected fields left out and supertypes counted
  by share: export parameters, 22 classes, the job parameters interface on 21, sharing a file id, a display name and
  a time-zone id it lacks; import parameters, 16, the same; spreadsheet column definitions, 15, the half-made DSL's
  base on 12; three count classes (in force, total) in three enrichers.
- F4 (R063): id-like fields declared by many classes with no interface: the system code by 63 classes, the client id
  by 55, a file id by 53. Classes reading only that getter are few (0 to 9): users read more than one field.
- F8 (R064): logging and the framework's AOP glue topped the libraries; left out (R065). The spreadsheet library: 20
  heavy users, 123 callers in 5 modules, 1 964 calls; wrappers exist (a utility file with 130 users, styles, formatting);
  idioms: freeze pane then auto-filter in 9 classes, fill colour in 8, row then cell then value in 5. No export/import
  pair among the heavy users (they go through the wrappers). An HTTP client: 5 classes repeating one response
  handling, the copied infrastructure of generated clients.
- F5 (R064): 62 runs repeated by four test classes or more; the most common build test entities with the test
  utility file's helpers and save them (one run 119 times in 6 classes), or set up a core system (9 classes).
- F12 (R065): one vendor has 535 classes in 9 modules, its functions (structure, opportunity, client, activity…) each
  split between the main application and the domain module; another, 176 classes in 10 modules.

**Conclusions.**

- Raw declarations beside an alias and duplicated aliases are the cheapest wins: the sibling's copies can go to the
  published shared module both repositories already use.
- The pairs of id aliases sharing a type are where value classes pay: a data-source id and a domain id swapped
  compile today.
- Job parameter classes repeat three fields the interface lacks: pull them up, as the owner said.
- The spreadsheet code has its wrappers already; the idioms say which steps a DSL would add (styles, freeze and
  filter, named ranges). The export/import pairs need the wrappers' calls counted too: a later refinement.
- Test helpers exist but the save step is repeated by hand: a fixture per entity that also saves.
- The vendor trees show the owner's idea is feasible by package: each function is a natural nested module.
- Readers of one field only are rare: a role interface's value is in the declarations (one type for the field),
  not in narrowing users.

## S013: F9, F11, F4, F8, F5, F12 expected and actual (2026-12-06)

- F9 aliases: expected M / high; actual M / high: 20 aliases with raw declarations, 18 duplicates, value-class pairs.
- F11 alike classes: expected M / medium-high; actual M / high: the owner's two examples found, once injected fields
  were left out.
- F4 role interfaces: expected M / high; actual S (with F11's read) / medium: the declarations found, few
  narrowing readers.
- F8 DSL candidates: expected L / high; actual M / medium: the spreadsheet library and its idioms found; mirrored
  pairs not yet (they go through wrappers).
- F5 test setup: expected M / medium-high; actual S (with F8's read) / medium: the repeated entity setup found.
- F12 vendor trees: expected M / medium; actual S / medium: by package, a first measure.

## R060–R061: repeated switches, middle men, classes to inline (2026-12-06)

**Setup.** R058's configuration, no moves, the read re-done with the F1–F3 readers (D110–D112), on a newer commit of
the target's working branch than R059. R060 had F1 alone, one table of copies; R061 split it and added F2 and F3.

**Facts.**

- F1: the target's code holds 706 switches over enums, most in generated API clients (frozen, left out). Of its own
  enums, 34 are switched over in two methods or more; the most, the system-of-record enum: 10 switches in 8 classes
  and 5 modules. The enrichment gate's list and the two switches of the enrichment service form one group of 26
  constants with no drift (the drifted copy had been fixed). Drift shows in 6 of the first 20 copy groups; one is a
  list of 7 secret kinds beside a switch over 6 of them in the same controller (checked in the sources: deliberate;
  the seventh kind has its own check method with its own URLs, and the switch serves only the shared check).
- F1, R060: one table of all copies put lists of field constants (configurations, parsers and sync services listing
  the same fields) and per-tenant feature lists above the switches: 165 groups.
- F2: 2 classes matched, both false: an extension-function file wrapping a framework's repository, and a small DSL
  facade forwarding to a domain class.
- F3: 18 small classes with one user, 4 across modules: a domain module's generator used by one service of a DAL, a
  main-code helper used only by a test library, a constants holder used by one class of another module.

**Conclusions.**

- Repeated switches are a strong signal here: the vendor switch is exactly the extension point the owner wants
  (Q34), and drift names possible bugs. Switches and lists must be shown apart: lists are mostly data.
- Middle men are rare in this target; library wrappers are deliberate. Kept, with library delegates left out.
- Classes to inline are few and small; the cross-module ones are worth a look, the rest are file facades of
  top-level functions. Kept as a report section, no cost term.
- The lists of field constants repeated by a configuration, a parser and a sync service are the mirrored code F8 is
  after: a first measure for it.

## S012: F1–F3 expected and actual (2026-12-06)

- F1 repeated switches: expected S / high; actual S (one reader, one section) / high: 34 enums switched over in
  several places, the vendor switch among them, drift found.
- F2 middle man: expected S / medium; actual S / low on this target: no true middle man.
- F3 inline class: expected S / medium; actual S / low-medium: 18 candidates, 4 across modules.

## R059: what string ids hold (2026-12-06)

**Setup.** R058's configuration, no moves (`--max-moves 0`), the read re-done with value flow (D109); three rounds,
each fixing what the previous one showed.

**Facts.**

- Round 1: 286 000 flow records, 175 000 of them numeric constants (default-argument masks); overloads merged one
  storage call's parameters (a key id appeared to receive a content type); captured lambda names apart (`$name`).
- Round 2 (descriptors, lambdas followed, numbers dropped): the most frequent origin of the two commonest ids was
  "an array element", 611 and 327 times: the dispatch methods of the classes the DI framework generates.
- Round 3 (generated classes skipped): the client id comes from the request context 806 times, from a client
  entity 41; a system code from domain and project getters; a time-zone id only from job parameter fields; a policy
  id from a UUID's text 7 times, from a vendor's failure record and from another vendor's configuration field; a
  policy number from spreadsheet rows and policy entities.

**Conclusions.**

- The section answers the owner's question for the policy id: one string name, a UUID's text for one vendor and a
  field of another's, so two concepts; the policy number is a third, human-readable one. Not to be merged.
- The time-zone id, always from the same job parameters, is a clean candidate for its own alias (F9 b).
- Generated classes must be left out of value flow, as they are of the cost; numeric constants carry no meaning.

## S011: the enrichment chain, first two pull requests, measured (2026-12-06)

**Setup.** An agent in the target's context applied the first two pull requests of the private enrichment finding
in a detached worktree (a contract in the core, the eleven handlers implementing it in place, the service a runner
over the injected list; then the gate reading the runner's file types), and measured before and after with R058's
configuration.

**Facts.**

- Every module's tests pass: 2 676 before, 2 683 after (the 7 new ones), 0 failures. Test time 377 s → 540 s, with
  untouched modules slower too, so the machine was busier; not attributed to the change.
- The runner's constructor went from 16 parameters to 4; the four copies of the handled-types list became one.
- Metrics: module arcs 151 → 151, suites per change unchanged; dragged into applications −60, adopted classes −12,
  vendor-misplaced −2, all from gda's own split model (the old service referred to every vendor handler, so it was
  split by vendor; the runner is one atom).
- Along the way: 11 problems found, five self-contained (a swallowed exception, an untested handler, an unordered
  "first" file, stale derived lists on re-upload, handlers reading files still importing).

**Conclusions.**

- Expected effort M, value high (the owner's target); measured: M, and the module gain comes only with the moves to
  the vendor modules (pull requests 3–5). Inside one module gda sees no gain: the removed dependencies are between
  classes, below its module metrics.
- Finding problems on the way paid: five findings from one refactoring.

## R058: contracts, fixed; guarded types (2026-12-06)

**Setup.** R057 after the contract fixes, with `guarded` naming the writing APIs (D107).

**Facts.**

- Start 192 378 (R056: 188 301), end 141 103 in 40 moves, 8 minutes. *Misplaced* 194 400 and *contract* 22 000, as
  without contracts.
- Contract parts still only ride along in whole-class moves. Split moves: the administration service's cohesion
  part leaves the shared library for the application (−10 128), then goes on to a vendor module (−412). No vendor
  part leaves with its contract kept in the core.
- The enrichment service's two vendor parts move with the whole package to the application, not to their vendors.
- Dead code grew from 285 to 391 candidates: the implementations whose core callers now call their contract were
  unreached. Fixed: reaching a contract reaches its implementation.
- *Guarded capabilities*: holders in 8 modules, the sibling's API module among them. One least-privilege candidate:
  a writing client holds the writing interface for a logout, a read member.

**Conclusions.**

- The enrichment service's refactoring (one method choosing a handler with a `when`) is below the model's grain:
  atoms are methods, and the vendor parts here are a few helper methods, not the branches of that `when`. Replacing
  a conditional with handlers stays an agent's finding (plan F1 reports the repeated switches).
- Contracts let a vendor part leave without a cycle, but no part pays its split and scope here. Kept off by default.

## R057: contracts extracted (2026-12-06)

**Setup.** R056 with `extractContracts = true` (M2, D106).

**Facts.**

- Start 312 370 against R056's 188 301; end 200 731 in 40 moves, 9 minutes. Of the start's terms, *misplaced* rose
  from 193 200 to 255 600 and *contract* from 22 000 to 78 000.
- One real split move: a cohesion part of an administration service leaves a shared library for the application.
- Contract parts ride along with their classes in whole-class moves, inverting nothing.
- 21 moves (20 to 40) each carry the bare contract part of an HTTP API interface from the API module to the domain
  module, each worth the same 1 366.

**Conclusions.**

- Two bugs, both fixed:
  - a contract part took its class's vendor label, so every contract counted as a vendor class misplaced in the core;
  - interfaces, enums, data classes and API modules' classes got contracts, and in an API module a contract part is
    not shaped as a contract, hence the *contract* term and the moves.
- A contract part is now the core's, and contract-shaped classes and API modules get none. Rerun as R058.

## R056: interfaces split by their clients (2026-12-06)

**Setup.** R055 with `splitInterfaces = true` (D104), and the read re-done for cache version 13, which keeps each
interface's declared methods for the *Depend on an interface* section (D105).

**Facts.**

- 20 interfaces split by their clients, beside 133 classes split by cohesion and 71 core classes split by vendor.
  Start 188 301, end 116 869 in 40 moves, 9 minutes.
- **No role interface and no single part moved.** Two moves carry a split class, and each takes all its parts at
  once, which is the whole class.
- *Depend on an interface*: 568 references could take an interface instead of a concrete class, and **no module
  dependency goes** when they all do. The most common: controllers using only a request context's client id.
- The enrichment package (a core service choosing one of eleven vendor enrichers) moves whole from a shared library
  to the application, and three of its enrichers then move on to their vendors' modules. An agent's design for the
  same service (a contract in the core, each enricher a handler in its vendor's module, a chain of responsibility)
  needs the dependency inverted, which no move here makes.

**Conclusions.**

- Here ISP splits find no client that would leave its module with a role, the same answer as R053 for cohesion. Kept as an option, off by
  default.
- Narrowing to interfaces is a local clean-up here, not a structural lever: the interfaces sit in the same module
  as their classes, so the dependency stays. Q66 (a narrowing move) drops in value for this target.
- Next: R057 with contracts extracted (M2), to see whether a vendor part leaves with its contract left in the core.

## R055: vendor splits of services only (2026-12-06)

**Setup.** R054 with interfaces, contract modules and generated members left out of vendor splits.

**Facts.**

- 71 core classes split by vendor. Start 188 348, 8 minutes. **No split move.** 34 of 40 judged before; Agree kept 26
  of 53, Disagree dropped 21 of 22.
- Why no split, reasoned (not measured move by move): a vendor's part moved to the vendor's module is still called
  by the core part left behind, so the core module would depend on the vendor's, which depends on the core: a cycle,
  forbidden. A split by vendor pays only with the dependency inverted: the core calls a contract in the core, the
  vendor part implements it (M2).

**Conclusions.**

- M1b needs M2 (an extracted contract the vendor part implements), which is also the owner's target and the shape of
  the chain they want for the enrichment stages. Next: M2.

## R054: core classes split by vendor (2026-12-06)

**Setup.** R053 plus `splitVendors` (M1b, D103).

**Facts.**

- 124 core classes split by vendor (on top of 133 by cohesion). Start 223 405 (R053: 168 311: the vendor parts sit
  misplaced in core modules at the start), 11 minutes.
- Three split moves, all of HTTP API interfaces in a contract module: one vendor's endpoints cut out, the
  framework's generated `Intercepted` members included; their scope read zero because their callers are outside
  the bytecode. Not the owner's target (a core service with vendor implementations).
- Agree kept 23 of 53 (R053: 28): the misplaced vendor parts pulled moves of their own. 12 moves new.

**Conclusions.**

- Interfaces, contract modules and generated members are out of vendor splits (fixed after the run); next run.

## R053: a split priced by its scope (2026-12-06)

**Setup.** R052 with companion plumbing out of the cohesion groups, groups of three methods or more, four parts a
class at most, and `splitScopeWeight` 30 (D102: callers and tests a split makes change); the read again (test
references at member level).

**Facts.**

- 133 classes split into 309 parts (R052: 306 into 2 369); start 168 311, 10.5 minutes.
- **No split move.** Cohesion splits classes into groups sharing no state; none was worth its price and scope.
- 35 of 40 judged before; Agree kept 28 of 53, Disagree dropped 21 of 22.
- The extension-points section (Q34, measured here) lists the core classes knowing several vendors: an enrichment
  service (five vendors), the import of canonical files, a core-system access controller, and configuration
  classes of the file DSL. The multi-vendor export is not a cohesion split: its methods share state.

**Conclusions.**

- For the owner's target, split a multi-vendor class by vendor (each vendor's methods a part labelled with it, the
  rest the core), not by cohesion: plan M1b, next.

## R052: classes split into method groups (2026-12-06)

**Setup.** R051 plus `splitClasses` (M1, D101) with `classSplitWeight` 600 (a guess: about six module dependencies).

**Facts.**

- 306 classes split into 2 369 parts (every group of two methods or more). The start cost rose to 243 097 (R051:
  166 622: the parts' own node costs), the search took 12 minutes (7 before), about 110 000 candidates a move.
- One split move, and a hollow one: a part holding only a companion object's plumbing members.
- The rest as R051 but for eight moves new to the triage file.

**Conclusions.**

- Companion plumbing is no behaviour; groups of three methods or more, four parts a class at most (fixed after the
  run). A split also needs its scope priced (D102, the user's ask), next run.

## R051: the repository a library's test uses pinned (2026-12-06)

**Setup.** R050 plus a pin on the repository a library's own test uses (R050's assessment), until a test dependency
against the main direction is priced (Q32).

**Facts.**

- 166 622 → 86 731; 38 of 40 judged before; Agree kept 31 of 53, Disagree dropped 21 of 22.
- The vendor's structure package now moves in one move, whole, to the vendor's module: the earlier finding as one
  pull request.
- A new move carries the multi-vendor export with one vendor's formatters to that vendor's module: the formatters
  belong there, the export (knowing several vendors) needs a split into a core export and vendor parts; the
  application, the earlier finding's target, is the next alternative (−1 124 against −2 139). No move can split a
  class: plan M1.
- The Disagree left: a helper moved for a stub application whose build file keeps the library anyway (Q33).

**Conclusions.**

- The model now proposes moves the assessments agree with; what remains wants new move kinds (a split) or a closure
  read from build files.

## R050 assessed: 32 Agree, 7 Partly, 1 Disagree of 40 (2026-12-06)

**Setup.** An agent judged R050's nine new moves.

**Facts.**

- The nine: 7 Agree, 1 Partly, 1 Disagree. The run: **32 / 7 / 1**, the best of the research (R044: 23 / 12 / 5;
  R041: 25 / 13 / 2; R016: 13 / 6 / 1 of 20; R001: 1 / 6 / 13).
- The vendor's structure package now goes to the vendor's module whole, with its result classes: an earlier finding
  produced in the right module, though split over two moves and seven small ones.
- Partly: a package move carried six extra classes, a multi-vendor export (whose home is an application, an earlier
  finding) and a repository a library's own test uses. **Gap 1:** tests' uses never forbid a move that leaves a
  test depending on a module that depends on its own module; they cost one dependency (+100) and no more.
- Disagree: a helper file into the domain module for a three-class stub application's sake (−5 133 of dragged
  classes and foreign entry points). The stub's build file declares the library anyway, so the move removes nothing
  from its classpath; and part of what it would "drop" is a filter a public service wants. **Gap 2:** an
  application's closure comes from its code's references, not its build file, and every foreign entry point it
  reaches counts as waste. The missing-library term priced the helper's move into the domain module (+221),
  rightly too small to decide it.

**Conclusions.**

- Configuration next: pin the repository the library's test uses. gda: price a test dependency against the main
  direction (Q32); an application's closure from its build file's dependencies too (Q33).

## R050: a price per missing library; every judged Disagree gone (2026-12-06)

**Setup.** R049 plus `missingLibraryWeight` 200 (D099, a guess: adding a dependency costs about two module
dependencies).

**Facts.**

- Start 166 622 (R049: 165 622: five libraries some module lacks at the start), 40 moves to 86 418.
- 31 of 40 judged before. Agree kept 25 of 46, Partly 6 of 29, **Disagree dropped 21 of 21**: no move an assessment
  judged wrong comes back. Nine moves new to the triage file.
- The agreement over the research: R001 1/6/13 → R014 9/5/6 → R016 13/6/1 → R031 24/11/5 → R041 25/13/2 → now no
  judged Disagree left.

**Conclusions.**

- Next: assess the nine new moves; the kept Agree count is bound by the 40-move budget, not by the model.

## R049: tests' uses are no runtime dependency (2026-12-06)

**Setup.** R048's configuration on gda keeping tests' uses out of what applications drag and reach (D098); the
report now breaks the vendor's module alternative down by term.

**Facts.**

- Before the fix, the breakdown showed why a vendor package went to a module a move created: the vendor's own module
  cost `dragged` +16 272 and `draggedBean` +3 240, because one test of a library used one of its classes, so every
  application depending on that library seemed to drag the vendor module in at runtime.
- R049: start 165 622 (R048: 185 508), 40 moves to 83 813. **No module is created at all**: the vendor package and
  its result classes go straight to the vendor's module (eight moves new to the triage file). Agree kept 25 of 46,
  Partly 6 of 29 (the chain into the created module is gone), **Disagree dropped 20 of 21**.
- The one Disagree left is the sibling's move into a module lacking four libraries (priced by size only; D099 next).

**Conclusions.**

- The longest-open disagreement (since R034) was a model gap, read off one breakdown line. Next: R050 with
  `missingLibraryWeight`; then assess the eight new moves.

## R047, R048: command-line commands as entry points; core data marked core (2026-12-06)

**Setup.** R047: R046 on gda taking the command-line framework's command annotation as a default entry point.
R048: R047 plus four classes of sync metadata marked core (`vendor.class.<class> = core`): the core's own record of
a vendor sync on each link, labelled vendor only by their package name (R043's assessment).

**Facts.**

- R047: all 40 judged before; Agree kept 25 of 46, Disagree dropped 18 of 21: the subcommands stay in their module.
- R048: 185 508 → 120 107; all 40 judged before; Agree kept 25 of 46, Partly 13 of 29, **Disagree dropped 19 of
  21**: the sync metadata stays.
- The two Disagree left: a chain into a module a move created (open since R034), and a move inside the sibling
  whose target the agent judged to lack libraries the library term doesn't see missing (possibly present
  transitively: unchecked).
- The run ended unwatched: the session dropped while it ran in the foreground, without a monitor. Runs go in the
  background with a monitor, as the cycle says.

**Conclusions.**

- Of the 21 judged Disagree moves still applicable, 19 no longer come back. Next: the created-module chain (a
  modularity or new-module price question), and checking the sibling's library classpath.

## R046: entities pinned by annotation (2026-12-06)

**Setup.** R045 plus `pinAnnotations` for the mapped-entity annotation (D097: 79 files in the target, 45 in the
sibling carry it), on gda finding a nested annotation's jar by its top-level class.

**Facts.**

- 186 708 → 120 774; all 40 judged before. Agree kept 24 of 46, Partly 12 of 29, **Disagree dropped 17 of 21**: the
  sibling's entity stays in its domain module.
- The command-line subcommands still move into a library: their framework's jar is now counted, but its index size
  is 2 (one top-level class holding the rest as nested ones), so the library term charges 0.1. By meaning the
  commands are entry points: the framework calls them, like controllers.

**Conclusions.**

- The command-line framework's command annotation joins the default entry-point annotations (the next run). Library
  sizes by top-level classes understate single-class frameworks: noted, not changed (it would recalibrate every
  library weight).

## R045: the copy follows its original (2026-12-06)

**Setup.** R044's configuration on gda freeing a copy's move only when it joins its original in an imported module
(and offering that move), counting annotation frameworks as needed libraries (D096, read cache version 11: both
repositories read again).

**Facts.**

- 186 708 → 120 771 in 40 moves; all 40 judged before. Agree kept 24 of 46, Partly 11 of 29, Disagree dropped 16 of
  21.
- The copy pair is a pair now: the original goes to the lighter published module (−298), the sibling's copy joins
  it there (−460); the module the assessment named.
- The command-line subcommands still move into a library (library term −30.5): the framework's annotation is a
  nested class (`Outer$Annotation`) and the jar index holds top-level classes. Fixed after the run.

**Conclusions.**

- Next run: the nested annotation fix and the entities pinned by annotation (D097), as one run since the first only
  removes a Disagree move.

## P3, S010: the second generated client; the survey finds both (2026-12-06)

**Setup.** P3: the same audit move as P2 on the target's second generated client, by an agent in the target's
context, in its own detached worktree (a pull request of its own). S010: the survey's new section on hand-edited
generated code (Q24, expected M / high) on the target's main checkout.

**Facts.**

- P3: 14 files changed (+97 / −189) plus 3 new; the build of the module and its 20 dependents passes; tests of the
  16 with tests 2 087 → 2 089 (two new), failures 0 → 0. No generated file imports the audit loggers any more. No
  code shared with the first client: the only modules both use lack the HTTP library (a small registry could move
  to a shared module once both are merged). Two writing methods were already broken before (a field the guard
  needs never set), unchanged. Behaviour differences to review: the same as P2, plus the call log now written
  before the change log.
- S010: the survey finds exactly the two clients: the first with 10 regenerations, 66 small commits editing 173
  generated files, the audit's three packages imported into 28, 27 and 21 generated files; the second with 3
  regenerations, 24 small commits, the same three packages in 9, 8 and 8 files. Two other generated modules show
  a few hand edits and no imports. The hand count for the private finding was 65 commits and 181 files (a
  different day's window and file set).

**Conclusions.**

- Q24 actual M / high: the survey surfaces the owner's idea on its own; the two clients it points at are the two the
  agents fixed. The structure metrics can't see this improvement; the survey's section can (rerun on the patched
  worktrees: the imports column empties).

## R044 assessed: 23 Agree, 12 Partly, 5 Disagree of 40 (2026-12-06)

**Setup.** An agent with both repositories' context judged R044's three new moves.

**Facts.**

- Publishing the copied class: Partly, the right class for the right reason (the copy tie, 300, its whole delta),
  the wrong home by 5.7 (the lighter published module is the better one, and the sibling's copy went there): the
  pair split across two published modules. Fixed in gda after this run (the copy follows its original).
- Two Disagree: command-line subcommands into a library lacking their framework (the library term didn't charge
  the missing framework: to check), and an entity of the sibling out of its domain module (against the sibling's
  convention, modularity alone).
- The copy pair's price: −758 in R044 against −98 847 in R043.
- `copyTieWeight` 300: right for one framework-free class; it decided the move by about one module dependency.

**Conclusions.**

- Not taken again: freezing the sibling (Q61). Its own conventions (where entities live) are for its own settings.
- Plan: the library term and a missing framework (Q30); the sibling's conventions (Q31).

## S009: the survey against the hand-made configuration (2026-12-06)

**Setup.** `gda analyze survey` on the private target, before and after three fixes the first try called for,
against the configuration the owner and I wrote by hand over 40 runs.

**Facts.**

- First try: nearly empty. The settings file lists projects in a multi-line `include(...)`, and the parser took
  `includeGroupByRegex(...)` for an include; every committer had no module.
- After the fix (expected M / high):
  - vendors: the four the configuration names that have modules of their own, plus three false words (`cli`,
    `rest`, `sdk`, now generic). The configuration's other four vendors have no module: a module-name word can't
    find them;
  - generated code: 4 modules, all in the hand-made `freeze` (7 there: the rest are test support and copies);
  - layers: 11, plausible; applications: one library taken for an application (the word anywhere), fixed to the
    plugin or its block;
  - teams: by module vectors, one team of everybody (all touch the large application). By package vectors weighted
    by rarity (TF-IDF) and average-linkage merging at 0.3: two of the three hand-made teams come out exactly; the
    third works mostly in the sibling repository and shows up as singletons;
  - committers: one person's no-reply address with a login unlike their name stays apart.
- 5 seconds on the target, the build not run.

**Conclusions.**

- Actual M / high: a draft good enough to confirm rather than write. A survey over several repositories (the
  sibling's committers) would complete the teams.

## R044: copy ties per copy; the sibling's whole read (2026-12-06)

**Setup.** R043 on gda pricing a copy tie per copy (D093, `copyTieWeight` 300, a guess: three module
dependencies), no tie to an original the sibling can't take (Q27), tied originals offered the modules the sibling
imports (Q28).

**Facts.**

- First try: start 258 328 (R043: 357 607), the copy closure gone. But the sibling still reached 1 190 unpublished
  classes of the target at the start (32 020 + 26 500). Nobody could tell why from the build files; a new report
  section (each other repository's application's reach, with the dependency and an edge behind it) showed it at
  once: the sibling's references fell to the target's copies of classes it has itself.
- Two causes, both in gda: only the sibling's projects and bytecode had been merged into the problem (its
  dependencies, libraries and test uses were not), and an inlined constant's user folded into its file's main
  class found no project, so its holder resolved to the target's copy. A temporary diagnostic on the real caches
  separated the two. Also fixed: a pin on a class named in two repositories didn't apply.
- Second try: start **186 753**, the sibling reaching nothing unpublished. A third fix after it: a copy leaving its
  repository was free anywhere; now only into a module that repository imports.
- Final: 186 753 → 120 816 in 40 moves. 37 of 40 judged before; Agree kept 23 of 46, Partly 11 of 28, Disagree
  dropped 16 of 19. The copy pair now costs what it should: publish the original (−298), replace the sibling's
  copy with it (−460), the tie (300) closed. The two end in different published modules: a cosmetic gap (the copy
  should follow the original).

**Conclusions.**

- R043's start cost was two-thirds artifacts: the contract default, the copy closure, the sibling's missing
  dependencies. The breakdown and the reach section turned each into a one-command diagnosis.
- Next: assess R044's three new moves; the copy following its original; the sibling's own conventions.

## P2: a finding implemented and measured in a worktree, by an agent in the target's context (2026-12-06)

**Setup.** The owner's idea, checked from the sources first: the audit woven into a generated HTTP client (its call
log, change guard and change log, threaded through every generated class) moves into the client's extension point
(an interceptor passed through the generator's own constructor parameter) and the hand-written writing layer. An
agent with the target's own conventions did it in a detached worktree of the target's main, with the skill's
measures before and after (phase 3 of the skill). Nothing committed; the change kept as a patch.

**Facts.**

- Build of the module and its dependents: passes. Tests (the module and its dependents, without the build cache):
  1 143 → 1 145 (two new: a change logged under its call's id; a write bypassing the guard refused before it leaves).
  Failures 0 → 1: a clock tie in an unrelated spec, passing alone.
- 48 files changed (+225 / −333) plus 3 new; no generated file imports the audit loggers any more (27 before).
- Structure metrics unchanged but for 6 classes more dragged into an application (the new hand-written classes).
- Left as follow-ups: the guard's model types still in generated models (the raw response body isn't returned to
  the hand-written layer); the same pattern in a second generated client; older hand edits of the generated code.
- Six behaviour differences to review, all written down: when the call duration starts, calls failing to parse now
  logged, a dropped log after shutdown, a refused write now retried, an unaudited client possible, the guarded body
  proven equal to the sent one for one entity type only.
- gda bug found by the agent: `test-times --out` wrote module paths unescaped (`:` separates keys in a properties
  file), so `--baseline` misread gda's own file; fixed.

**Conclusions.**

- The skill's phase 3 works end to end: an agent in the target's context, a worktree, tests and metrics before and
  after, a patch and a written review list. The structure metrics can't see this kind of improvement (regenerability
  of generated code): plan Q24 is the signal that would.

## R043 assessed: 24 Agree, 11 Partly, 5 Disagree of 40; the copy ties overprice (2026-12-06)

**Setup.** An agent with both repositories' context judged R043's 14 new moves, read-only on both.

**Facts.**

- The 14: 9 Agree, 1 Partly, 4 Disagree; the run 24 / 11 / 5 (R041: 25 / 13 / 2). Eight of the 14 are earlier moves
  under new keys (whole files changed the atoms); the new ones come from the sibling.
- The actionable pair is right: publish the copied class (the copy is byte-identical; the more neutral published
  module is the better home, and the model chose it by a margin of 0.2) and delete the sibling's copy, with the
  sibling's build changes it needs. Two earlier findings were refined.
- Wrong, all in how copies are priced:
  - a copy tie charges the sibling for the original's whole unpublished closure, once per application: the first
    two moves are −98 847 of the run's −166 788, the direction right, the size fictitious;
  - a tie to an original that can never be published (pinned, a framework annotation the sibling can't load) keeps
    the sibling reaching a whole library to the end, adding noise to unrelated moves;
  - another copy's tie drives two Disagree moves (contract-like classes into application modules), while the move
    that would resolve it, publishing the original, is never offered;
  - moving an identical copy is a cross-repository class move (it pays the repository price and leaves a
    duplicate), where it should read as deleting the copy;
  - the library term doesn't see what the sibling's modules lack (a move inside it wouldn't compile).
- `repositoryMoveWeight` 1000 decided nothing; too high for deleting a copy, likely too low for a real crossing.

**Conclusions.**

- Not taken: freezing the sibling (the agent's first advice); the user wants it analyzed, its moves being its
  team's pull requests (Q61).
- gda (plan Q27–Q29): no tie to an original the sibling can't take (pinned or forbidden); offer a tied original
  the modules the sibling imports; an identical copy leaving its repository reads as a deletion, not a move.

## R042, R043: whole files; the sibling repository read as a build (2026-12-06)

**Setup.** R042: R041 on gda moving a source file whole (Q22). R043: R042 plus the sibling repository (D087): its
main built in a detached worktree against the target's main published locally (Q59), read as a build and merged;
its copies comparison through the planned consumer dropped; `repositoryMoveWeight` 1000 (a guess); `packageDepth`
3 for the adopted-packages section (Q23).

**Facts.**

- R042: 30 of 40 moves judged before; Agree kept 16 of 37, Disagree dropped 14 of 15. Folding a file's classes
  changes the atoms, so many judged moves carry new keys: the kept counts fall without the moves changing.
- R043's first starts failed or misled, each fixed in gda before the next:
  - a starting cycle between the repositories: a sibling's copy using a constant only the sibling holds was
    credited to the target's original (the error now names the cycle);
  - no imports from a cached read (it keeps only jar ids);
  - the target's vendor rules applied to the sibling (no vendor modules there: its vendor classes pushed into new
    modules), and its dependencies on the target's published vendor modules counted as vendor crossings;
  - the `-api` contract default applied to the sibling's applications: **734 000 of a 1 070 000 start cost**, found
    at once by the new cost breakdown (the user's ask) where an investigation had stalled;
  - a stopped run's JVM kept writing into the same log, mixing two runs (stop the Java process, not only the
    shell).
- R043, clean: start 357 607 (the target alone: 264 996), 40 moves to 190 819. 26 of 40 judged before; Agree kept
  15 of 37, Disagree dropped 14 of 15.
- The first two moves reproduce the copy findings without the hand-kept list: publish the class the sibling copies
  (from an unpublished module into a published one), then replace the sibling's copy with it (+1000 for the
  repository move, −15 983 for what the sibling no longer reaches). One move rearranges the sibling's own modules.
- Repository metrics: 8 module dependencies between the repositories at the start, 10 after.
- Adopted packages (Q23) at the project's depth 3, vendor packages exempt: 46 packages, 283 classes in 7 modules,
  most of them a library living in an application's packages.

**Conclusions.**

- The sibling's real references replace the planned consumer's hand-kept list for what it uses today, and the copy
  findings come out of the model.
- Each of the target's conventions (vendor rules, the `-api` default) must be scoped to the target; another
  repository needs its own.
- The breakdown pays for itself: a start-cost jump now reads off the log.
- Next: assess R043's 14 new moves; then the sibling's own conventions, if it should be optimized at all (to the
  user it is read-only).

## R041 assessed: 25 Agree, 13 Partly, 2 Disagree of 40 (2026-12-06)

**Setup.** An agent judged R041's two new moves.

**Facts.**

- A vendor's client-structure package into its module: Agree, an earlier finding again (its key changed because
  the file facade now folds into its file, Q17).
- A three-field result class into the vendor's module: Disagree. It is declared in the file of the service that
  builds and reads it, and that service reads one of its `internal` fields: it doesn't compile apart. The flat
  misplaced price (300) outweighed 16 references from the module it leaves (about 45).
- The whole run: **25 / 13 / 2**, the best so far (R036: 23 / 13 / 4; R031: 24 / 11 / 5; R016: 13 / 6 / 1 of 20).

**Conclusions.**

- Q21's labels are right; moving a class by its label alone is not. gda: a source file moves whole (Q22).

## R041: packages named after a vendor (2026-12-06)

**Setup.** R039's configuration (40 moves) on gda labelling a class whose package segment starts with a vendor
keyword (Q21).

**Facts.**

- Start cost 309 973 (318 073 in R039: more classes now sit where their label says). The run gains 96 672 (R039:
  62 547).
- 38 of 40 judged before. **Agree kept 24 of 36, Disagree dropped 13 of 14**: the best so far at 40 moves. The one
  Disagree left is the same chain into a module a move created.
- The cycle that blocked five agreed moves is gone: three of them are now "done already" (other moves reached the
  same layout), the others are past the budget (deltas −42 to −279), one is fought by +13.
- The two new moves: a vendor's client-structure package (9 classes) into its module, and one result class of the
  vendor's policy parser.

**Conclusions.**

- Q21 (expected S / high): actual S / high. Packages named after a vendor were the vendor term's largest blind spot.
- Left: the chain into a created module (a modularity or new-module price question), then assessing the two new
  moves.

## R039, R040: the bridge class marked core; 60 moves (2026-12-06)

**Setup.** R039: R038 plus `vendor.class.<bridge> = core` for the class named after one vendor that enriches another
vendor's records (R036's assessment). R040: R039 with 60 moves instead of 40.

**Facts.**

- R039: 38 of 40 judged before; Agree kept 23 of 36, Partly 14 of 27, **Disagree dropped 13 of 14**. The one left
  is a chain into a module a move created.
- R040: 42 of 60 judged before, 18 new. Agree kept 24 of 36 (one more), Disagree dropped 11 of 14: two old Disagree
  moves come back past move 40, two small data classes pushed from a vendor module into a shared one.
- The vendor package three agreed moves wait for doesn't move whole even at 60: replayed, "a term fights it
  (delta +370)"; two of its classes move one by one instead (moves 43, 54). The five waiting moves stay blocked by
  the cycle *application → vendor module → application*.
- The two returning classes sit in a package named after the vendor (`<vendor>activity`), but their names have no
  vendor word, and a package segment counts only when it equals the keyword.

**Conclusions.**

- 40 moves is the useful budget here; past it the gains are small and the vendor term's blind spot shows.
- gda: a package segment starting with a vendor keyword labels its classes (Q21, next run).

## R038: runtime ties the bytecode hides (2026-12-06)

**Setup.** R037's configuration on gda folding a file facade into its file's class (Q17), tying an interface's users
to its only bean implementation (Q18), naming why a move is forbidden (Q19) and always listing the moved classes'
vendor modules among the alternatives (Q20). No configuration change.

**Facts.**

- The first try made Q18's ties edges: the starting layout broke the acyclic constraint (a runtime tie can run
  against the compile order). The second made them uses from the injecting module: the start cost went from
  318 919 to 1 504 447, because applications implementing a library's interface (inversion of control) came into
  every consumer's reach at the prohibitive price. The third ties only an implementation in a module the user's
  module depends on: start 318 373, the run as before.
- 38 of 40 moves judged before. Agree kept 23 of 36, Partly 13 of 27, **Disagree dropped 12 of 14**: the facade move
  is gone. The two left: a chain into a module a move created, and a bridge class labelled by its name.
- The dropped-moves table now says why: five agreed moves wait on the cycle *application → vendor module →
  application* (each needs a vendor package in the vendor module first), one on a three-module cycle, five on pins,
  one on a freeze.
- Alternatives list the vendor modules even when outbid by far: one move's vendor module costs +16 287, another's is
  forbidden by a cycle.

**Conclusions.**

- A runtime tie is a use, never an edge, and only along the compile dependencies; inversion of control is no tie.
- Next: the bridge class marked core (configuration), then more moves to let the waiting vendor package through.

## R037: companion-object constants (2026-12-06)

**Setup.** R036's configuration on gda reading constants imported or named through a companion object (Q16). Nothing
else changed.

**Facts.**

- 39 of 40 moves were judged before. Agree kept 23 of 36, Partly 13 of 27, Disagree dropped 11 of 14; the run's
  verdicts 23 / 13 / 3 and one new move.
- The move that didn't compile (a class whose companion constant another module imports) is gone: replayed, it is
  forbidden now, since the source tie makes the module graph cyclic.
- The three Disagree left: a chain into a module a move created, a bridge class labelled by its name, a file facade
  moved alone (Q17, next run).

**Conclusions.**

- Q16 does what the assessment asked, with no side effect on the other judged moves.

## R034–R036 assessed: 23 Agree, 13 Partly, 4 Disagree of R036's 40; the vendor module was outbid after all (2026-12-06)

**Setup.** An agent with the target's context judged the moves the triage file didn't know: 21 in R036, 16 in R035
and 15 in R034. A move another report shares (the same key) carries that verdict, so only R036's 21 and three plus
two older moves were judged afresh. It also replayed R036's first eight moves on the module graph rebuilt from the
read cache, to find the cycle the R036 entry below suspected.

**Facts.**

- R036's 21: 8 Agree, 9 Partly, 4 Disagree. The whole run: **23 / 13 / 4** of 40 (R031: 24 / 11 / 5). R035: 23 / 13
  / 4; R034: 23 / 12 / 5. Four new candidate pull requests; three agreed moves extend an earlier one.
- **No earlier move formed a cycle.** The replay reproduces the six modules R036-why names as forbidden at move 2.
  At move 9 the seven forbidden are every module the shared library reaches, plus one application. The vendor's
  module is not among them: it was allowed and cost more than the third alternative, which is all the report
  showed. Unchecked: the modularity term charges a large target per class (+1266 for a package into the vendor
  module at move 2), while a new module pays a flat 500 plus its arcs.
- The dropped-moves table labels three agreed moves "blocked by a pin or a frozen module". The replay shows a cycle:
  each needs a vendor package in the vendor's module first, and that package (still a gain) fell past the budget.
- Vendor homes work where offered: one vendor's parsers go straight to its module, another's move in one step, a
  third vendor's package gets its module with its neutral helper moved down first.
- The vendor term still drives every Partly verdict. A bridge class labelled by its name (one vendor's word,
  another vendor's records) moves the wrong way; a class without a vendor word in a vendor module counts as core.
- New blind spots, each a Disagree: a constant imported through a companion object (`Holder.Companion.CONST`), so
  the move doesn't compile; a Kotlin file facade holding only a typealias, moved alone; a bean injected by its
  interface in another module, lost at runtime there; a repository a library's test uses.

**Conclusions.**

- Configuration (one per run): pin the three classes behind the non-compiling and runtime-breaking moves; mark the
  bridge class core; then more moves (60) to see whether the dropped agreed moves come back.
- gda (plan Q16–Q20): read companion-object constant imports; move a facade with its file's classes; tie a bean to
  the modules injecting its interface; name cycles in the dropped-moves table; show the vendor module's own delta
  among the alternatives. Q15 (the move that formed a cycle) rests on a wrong premise; Q19 replaces it.
- The R036 entry below is wrong on the cycle: corrected there.

## R036: why a vendor package still goes to a new module (2026-12-06)

**Setup.** R036 = R035 on gda offering a vendor package its vendor's module even with unlabelled helpers among its
classes; then the same run to its ninth move with each move's alternative targets in the report (Q14, new).

**Facts.**

- Agree kept 15 of 28 (19 in R035), Partly 4 of 16, Disagree dropped 7 of 7; 21 moves new to the triage file.
  Offering more targets changed several routes.
- The vendor package still goes to a new module (−1573). Its alternatives: three other modules at +1112 to +2186,
  and **seven modules forbidden by a cycle or a freeze, its vendor's module among them**.
- The sources show no use of the package by the shared library it leaves, except a doc comment. The cycle most
  likely comes from an earlier move of the same run: a class that library uses was put into the vendor's module.

**Conclusions.**

- Q14 answers "why not there" directly: the expected target was forbidden, not outbid. **Corrected by the
  assessment above:** the vendor's module was not among the seven forbidden; it was outbid, and only the best three
  alternatives were shown.
- Greedy order matters: an earlier move closed the vendor's module to this package. Plan item: when a move's best
  target is forbidden by a cycle that earlier moves formed, say which move formed it (or try the move before them,
  M3).
- Offering vendor homes to packages with neutral helpers cost four agreed moves through changed routes; to be
  judged by the next assessment, not by the counts alone.

## R034, R035: R031's assessment applied; a vendor's class in another vendor's module (2026-12-06)

**Setup.** The private build. R034: R031 plus its assessment's configuration (two pins, `fixPattern` without review
fix-ups), on gda with vendor modules as move targets (Q10), enum names as inlined constants and a file's main class
credited (Q11), and the split terms line (Q13). R035: R034 plus `foreignVendorWeight` 300 (D086) and
`draggedBeanWeight` 20 (foreign beans only).

**Facts** (against the 51 judged moves of R016, R021, R031).

| Run | Agree kept | Partly kept | Disagree dropped | New moves |
| --- | --- | --- | --- | --- |
| R034 | 19 of 28 | 5 of 16 | 6 of 7 | 15 |
| R035 | 19 of 28 | 5 of 16 | **7 of 7** | — |

- The first R034 attempt crashed: a vendor module a move emptied was still offered as a target (fixed, with a test).
- Six dropped agreed moves are done already by moves carrying their constants (delta 0); three are past the budget.
- R034 still sends one vendor package to a new module: its vendor's module wasn't offered, because a few of its
  classes carry no vendor label (fixed after R035: the vendor of the labelled classes decides).
- R035: the chain that put core code and four vendors' classes into a fifth vendor's module is gone. Each vendor's
  enrichers move separately into their own vendor's module, the variant R031's assessment called defensible.
  Vendor misplacements end at 595 (690 before), module dependencies at 137.

**Conclusions.** The assessment's configuration and the four gda fixes removed every disagreed move while keeping
every agreed one the budget allows. The foreign-vendor price did what R031's assessment asked.

## R031 assessed: 24 Agree, 11 Partly, 5 Disagree of 40 (2026-12-06)

**Setup.** An agent with the target's context judged the 23 moves the triage file didn't know; the other 17 kept
their cached verdicts. R031: inlined constants from the sources, a new module at 500, co-change at 3, teams at 20,
40 moves.

**Facts.**

- The 23: 11 Agree, 8 Partly, 4 Disagree. The whole run: **24 / 11 / 5** of 40. Earlier: R016 13 / 6 / 1 of 20;
  R014 9 / 5 / 6; R001 1 / 6 / 13. Three new candidate pull requests.
- Inlined constants: right for the packages moved with their holders (five moves, two fixing earlier Partly
  verdicts). Wrong in two ways. An enum entry's `.name` folds to a string constant at compile time, so two moves
  that don't compile slipped through. And a file's holder imports are credited to every class in the file, which
  created false ties.
- The new-module price: right where a temporary module was emptied into the vendor's. Two problems:
  - a package move never offered the vendor's module as a target, so one package went to a new module where the
    vendor's module fit;
  - once that module existed, the price held five small classes in it, and refunding it for emptying a module paid
    for one wrong move.
- Co-change at 3 is no barrier any more, but too weak to keep one class with the feature it changes with.
- Team at 20 is aligned with ownership, except where a class's partners stay behind (as in R021).
- The vendor term is the largest gain in 19 of the 23 moves. Misplacement is all-or-nothing: a vendor's class
  costs the same in another vendor's module as in core, and a two-field data class as much as a large service.
  This allowed a chain that put core code and four vendors' classes into a fifth vendor's module.
- The report's Terms line folds the new-module, team and co-change costs into "dependencies"; the Fixes line counts
  review fix-ups ("Fix MR comments").

**Conclusions.**

- Configuration: pin the two classes behind the non-compiling and the feature-splitting moves; narrow
  `fixPattern` to leave review fix-ups out.
- gda (plan Q10–Q13): offer the package's vendor module to package moves; read enum `.name` uses and credit a
  constant use to the class that uses it; price a vendor's class in another vendor's module above one in core,
  and misplacement by size; split the report's dependency term.

## S008: pricing only foreign beans, expected and actual (2026-12-06)

**Expected:** M / medium (class-level reach per application); it should stop the bean price from fighting moves
of an application's own beans into its libraries (R032).

**Facts.** S in the end: references and entry points don't move, so each application's reach is computed once.
R033 = R032 (beans at 20) with the fix: Agree kept **13 of 17**, as with beans off (R031); R032 had 9. Module
dependencies stay at 137. One new move: a bean only the main application calls leaves a library every application
depends on, for that application.

**Conclusions.** As intended: the term now acts only where a bean lands in an application that never calls it.
Effort lower than expected; value medium, unassessed.

## R030–R032 and S007: replayed drops, report sections, the bean price (2026-12-06)

**Setup.** The private build; R030 = R029 (40 moves, a new module at 500). The triage file's 28 judged moves got
their move specs (15 from reruns, 13 rebuilt from the original reports). R031: R030 with every new report section.
R032: R031 plus `draggedBeanWeight` 20.

**Facts.**

- Replayed drops (R031): three agreed moves of one feature are still wanted (deltas −42 to −124), past the 40-move
  budget. Two partly agreed vendor moves are now fought (+952, +1637): the new-module price keeps their classes in
  a new module the run already made. Two disagreed moves are blocked by the configuration's pins (the assessment's
  fix). Two moves are done already by other moves carrying their constants (delta 0).
- Net result (R031): 25 (from, to) module pairs. The largest: 88 classes from the main application into the
  vendor's module, 25 vendor parsers out of a shared library.
- Declared against used project dependencies: 22 declared but unused (main code), 30 used but not declared
  (arriving through another module's `api`).
- Tables: 80 mapped tables; **26 reached from more than one module**.
- Cohesion: the first list was led by generated vendor classes and web controllers (independent actions by
  design); both are now left out.
- Package cycles: 14 within modules.
- R032 (beans at 20): Agree kept **9 of 17** (13 at 0). The term holds back the agreed vendor-sheet moves.
  Those services are beans, and moving them from the application into a library it depends on counts them as
  dragged, though they stay in the same application's context.

**Conclusions.**

- A3 works: of eleven drops, three are the budget, two are fought, two blocked by design, two done, two gone.
  Weighs a weight change without an assessment.
- The bean price is wrong as built. A bean hurts in an application that doesn't use it, not in one that does.
  Count beans the way foreign entry points are counted: by class-level reach from the application's own code
  (plan Q9). Left at 0.

| Item | Expected | Actual |
| --- | --- | --- |
| A3 replay dropped judged moves | S / high | S / high: eleven drops sorted into five reasons |
| A4 net result | S / high | S / high: 25 module pairs, the pull requests' scopes |
| B1 declared vs used dependencies | M / high | S (build files read directly) / medium–high: 52 rows, needs triage like moves |
| S1 tables | M / high | S (sources only) / high: 26 of 80 tables shared, the sibling-extraction question in one table |
| K1 cohesion | M / high | S / medium after filtering; unassessed |
| Q8 bean price | S / medium | S / **negative at 20**: it fought agreed moves; redesign (Q9) |

## S006: the price of a new module, expected and actual (2026-12-06)

**Expected:** effort **S** (a count of non-original modules); value **high** (R016's assessment: three moves created
single-user modules where an existing vendor module fit).

**Setup.** R029: R028 (40 moves) plus `newModuleWeight` 500 (guessed: a module must earn its build file, CI and
publishing).

**Facts.**

- Effort: S, one wrinkle: a move creates its target before moving into it, so only non-empty new modules count.
- New modules created: 4 in R028, 2 in R029. Modules after the moves: 33 in R028, 30 in R029. Module dependencies
  after the moves: 151 in R028, **137 in R029, as many as before**. Vendor misplacements: 599 in both.
- The vendor parsers end where R016's assessment wanted them: one vendor's straight into its module, the other's
  first into a new module (move 2, its gain then exceeding 500) and later, as a whole, into the vendor's module
  (move 30).
- Triage counts unchanged: Agree kept 13 of 17.

**Conclusions.** Effort and value as expected. The greedy path can pass through a temporary module: a finding
should state the net result (where classes end, not every step), so the report needs a net-moves section (plan A4).

## R023–R028: the co-change fix, tuning by the assessment, inlined constants, the move budget (2026-12-06)

**Setup.** The private build, one change per run against the previous one:

- R023: R021 with the co-change fix (D071 amended);
- R024: plus R021's assessment, two pins and one frozen library;
- R025: plus inlined constants from the sources (D075);
- R026: `coChangeWeight` 3 instead of 10;
- R027: plus `featureScatterWeight` 20 (D073);
- R028: R026 with 40 moves instead of 20.

**Facts** (triage counts against the 28 judged moves of R016 and R021).

| Run | Agree kept | Partly kept | Disagree dropped | New moves |
| --- | --- | --- | --- | --- |
| R023 | 9 of 17 | 8 of 8 | 1 of 3 | 1 |
| R024 | 9 of 17 | 7 of 8 | 2 of 3 | 3 |
| R025 | 9 of 17 | 4 of 8 | 2 of 3 | 6 |
| R026 | 9 of 17 | 4 of 8 | 2 of 3 | 6 |
| R027 | 9 of 17 | 3 of 8 | 2 of 3 | 7 |
| R028 (40 moves) | **13 of 17** | 4 of 8 | 2 of 3 | — |

- R024's pins and frozen library removed one more disagreed move, as the assessment predicted.
- R025 read 2709 uses of inlined constants. Three moves R016 judged *Partly* because they left constants behind
  are gone. Their packages now move together with their constant holders, under new keys.
- R026: co-change at 3 or 10 changes nothing in the counts any more, once the fix shares a file pair's commits.
- R027: 318 tasks; an average task touches **2.88 modules**. At weight 20 the term moved nothing towards tasks
  (2.88 → 2.99 after the moves).
- R028: with 40 moves, four of the eight "dropped" agreed moves come back after move 20.

**Conclusions.**

- **A dropped judged move is partly the budget, not the weights.** New moves (copies, upload classes, constants)
  take the first 20 places the agreed vendor moves held before. The triage file needs each move's spec, so a
  report can re-evaluate a dropped move on the final layout: still wanted (past the budget), or now unwanted
  (a term fights it).
- Inlined constants: the expected effect. Moves that didn't compile are replaced by whole moves.
- Feature scatter at 20 is too weak to act; as a metric, 2.88 modules per task is itself a finding about the build.

## S004: signals from commit messages and the bytecode, expected and actual (2026-12-06)

| Item | Expected | Actual effort | Actual value |
| --- | --- | --- | --- |
| G1 feature scatter (D073) | S / high | S (~120 lines with tests) | **low as a weight at 20** (R027 moved nothing towards tasks); medium as a metric: 2.88 modules per task |
| G2 fix density (D074) | S / medium | S | medium: 7 of R027's 20 moves carry fixed classes, one with 31 fix commits |
| G3 knowledge per module (D076) | S / medium | S | medium: 22 modules where one person made more than half of the commits in 180 days |
| K2 constructor dependencies (D077) | S / medium | S | medium: four classes inject 28–41 classes each, the split candidates |
| K4 package cycles (D080) | S / medium | S | not measured yet (the section reached the build after R028) |
| K5 runtime lookups (D079) | S / medium | S | low on this target: 5 bean lookups, no `Class.forName` |
| K6 copies inside the build (D077) | S / medium | S | medium: 22 files at the same path in several modules, 1 identical |

**Conclusions.** The S estimates held. Value was overestimated for the two weights tried on intuition (feature
scatter, and co-change before it): a signal that reads well as a metric doesn't necessarily steer moves. The report
sections are worth more than their weights so far.

## S005: inlined constants from the sources, expected and actual (2026-12-06)

**Expected:** S / high (moves leaving constants behind don't compile; R016 and R021 both had one).
**Actual:** S (~110 lines with a test); high. 2709 uses read on the real build; the three moves that left constants
behind are replaced by moves carrying them. Whether the new moves compile is for their assessment and a worktree
check (plan P1).

## R021 assessed: 4 Agree, 2 Partly, 2 Disagree on the 8 new moves (2026-12-06)

**Setup.** An agent with the target's context judged only the moves the triage file didn't know (8 of 20; the other
12 carried R016's verdicts). It was asked to judge the new terms' weights too.

**Facts.**

- 4 Agree (three moves of one feature's upload classes into their only application; a small holder into its
  vendor module), 2 Partly, 2 Disagree. Two new candidate pull requests.
- **Team weight (20): about right.** Neutral in five of the eight moves (between modules the same team leads);
  where it mattered it agreed with the vendor term and never decided a move alone.
- **Change-coupling weight (10): too strong**, for two reasons:
  - one package moves at a time, so a move pays for splitting sibling packages that would rejoin once the group
    moved;
  - **gda counted a file pair's joint commits once per class pair**: a file holding several classes multiplied
    them.
- One Disagree doesn't compile. A class holding constants *and* code moved away from users of its inlined
  constants. D060 pins only constants-only classes, and the bytecode doesn't show inlined uses.
- The other Disagree folds a cohesive data-access library into a widely used one, dragging its beans onto every
  application. It was driven by merging away arcs (at 3 per dragged class, beans are cheap).
- The triage harvest linked a verdict to a finding its reason only mentioned.

**Conclusions.**

- Fixed in gda: a file pair's commits are now shared among its class pairs; a verdict's finding is its explicit
  `Finding:` mark only.
- Configuration for the next run: pin the two classes the wrong moves carried, freeze the cohesive library.
- Queued in the plan: inlined constants read from the sources for classes that also hold code; a class's team
  counts shared among its file's classes (the same multiplication); beans dragged onto applications priced above
  plain classes.

## R021, R022: tuning the change-coupling weight on the triage counts (2026-12-06)

**Setup.** The private build, the sibling service as a consumer as it is today, teams, and change coupling (D071).
R021: `coChangeWeight` 10. R022: 2, everything else equal. Both compared with the 20 verdicts of R016 through the
triage file (D072).

**Facts.**

| | R021 (10) | R022 (2) |
| --- | --- | --- |
| Agree kept | 6 of 13 | 12 of 13 |
| Partly kept | 5 of 6 | 6 of 6 |
| Disagree dropped | 0 of 1 | 0 of 1 |
| Moves left to assess | 8 | 1 |
| `coChangeSplitShare` after the moves (47.5 % before) | 46.8 % | 52.0 % |
| `moduleArcs` (137 before) | 142 | 149 |
| `teamForeignShare` (36.1 % before) | 35.0 % | 31.7 % |
| `vendorMisplaced` (690 before) | 650 | 625 |

**Conclusions.**

- At 2 the term no longer holds back the moves judged right; at 10 it held back seven of them.
- Those agreed moves split pairs of classes that change together: hidden coupling rises (47.5 → 52.0 %) while vendor
  and team bounds improve. The two signals disagree here. Either the earlier assessment didn't weigh joint changes,
  or the joint changes follow from the classes sitting in the wrong module, and would stop once they move. An
  assessment of the moves with their co-change partners named decides it; until then 2 is the setting that doesn't
  overrule judged moves.
- The one disagreed move stays at both settings: no weight here fixes it (a model gap or a missing pin).

## S003: dropped recommendations as a signal, expected and actual (2026-12-06)

**Expected:** effort **S** (the triage keys exist; a set difference and a table); value **high** (the user: a
recommendation that disappears is a signal too; a weight that drops moves judged right is miscalibrated).

**Facts.** About 60 lines with a test. R021 against the 20 verdicts from R016: Agree kept 6 of 13, Partly kept 5
of 6, Disagree dropped 0 of 1. The seven dropped agreed moves are the package moves of three findings (an
application's vendor sheets into the vendor module), the ones change coupling held back (S001).

**Conclusions.** Effort as expected. Value as expected: one number pair (Agree kept, Disagree dropped) compares
weight settings without a new assessment. Next: R022 with `coChangeWeight` 2 instead of 10.

## S002: the triage file, expected and actual (2026-12-06)

**Expected:** effort **S** (a key per move, a file, a report line); value **high** (assessing agents reread the same
moves run after run: R014 and R016 shared most of theirs).

**Facts.** About 250 lines with tests (key and sources hash, the file, harvesting verdicts from a report, the report's
triage lines, a command). Seeding it: R016 rerun with keys gave the same 20 moves; its 20 verdicts transferred by
move header and recorded. The first harvest linked two verdicts to the wrong finding (the first finding id a
paragraph mentions); verdicts now end with an explicit `Finding:` mark. R021 rerun: **12 of 20 moves judged
already**, 8 left to assess.

**Conclusions.** Effort as expected (S). Value as expected (high): 60 % of an assessment saved on the first reuse,
more as runs differ by one setting. The moves that changed are exactly the ones to look at.

## S001: change coupling, expected and actual (2026-12-06)

**S entries** compare a plan item's estimate with what it turned out to be ([plan](../10-product/20-PLAN.md)).

**Expected** (written before the work): effort **S** (it reuses the git log already read; one term like team
ownership); value **high** (it finds coupling the references don't show, so it should change recommendations).

**Setup.** D071: commits touching each pair of main source files, commits over 20 files skipped, pairs under 2
dropped; `coChangeWeight` 10 per commit of a pair split between modules (guessed: a pair changed together 20 times in
180 days costs 200 split). R021: R020 (the private build, the sibling service as it is today) plus the weight.

**Facts.**

- Effort: about 200 lines with tests (history parser, model, incremental term, adapter, config, metric); every test
  passed on the first run.
- 2771 pairs of source files changed together at least twice in 180 days.
- **47.5 % of the joint commits of class pairs span two modules** (metric `coChangeSplitShare`).
- R021 against R020: 8 of 20 moves differ. The term holds back six package moves from an application into a vendor
  module that R016's assessment agreed with (those classes change together with the application's), and proposes
  instead a whole shared module folded into another (39 classes), two classes into an application, and five
  smaller moves.
- After R021's moves: `coChangeSplitShare` 47.5 → 46.8 %, `moduleArcs` 137 → 142, `vendorMisplaced` 690 → 650,
  `teamForeignShare` 36.1 → 35.0 %.

**Conclusions.**

- Effort: as expected (S).
- Value: **not yet known**. The term changes the recommendations a lot, but partly against moves an assessment
  agreed with. Either the coupling is real (the vendor classes shouldn't move away from the application until their
  joint changes stop), or weight 10 is too strong next to the structure terms. An agent assessment of R021 decides
  (plan Q1).
- Half of all joint changes crossing a module bound is itself a finding about the build: a metric worth tracking per
  pull request.

## R018–R020: a consumer kept to its published, loadable modules; its copies merged (2026-12-06)

**Setup.** The private build. A sibling service as a consumer (D065) limited to its five published modules
(D068, `consumerOutsideWeight` 20) and unable to load classes needing the target's framework version or its beans
(D069, `consumerForbiddenWeight` 50); an application on its classpath at 1 000 000 (D067); its source tree compared
for copies. R018: it takes the job framework with the whole job service (Q50 a). R019: only the job lifecycle
classes (Q50 b). R020: it takes only what it takes today, plus its identical copies, no planned extraction. R020
ran again with `ConsumerMoves` added.

**Facts.**

- Copies: 24 files at the target's paths, 4 identical, 3 diverged under names the consumer also gets from a target
  jar (a clash), the job entity 220 and the job type 466 differing lines.
- 835 classes in the build can't load in the consumer.
- R018 and R019 ended identical (cost 1 348 159 → 243 432). The consumer's reach, counted per module, falls from
  4449 classes to 3706 and from 713 it can't load to 481. The class-level closure of what it takes is the same in
  both, 2569 classes, 125 of which it can't load: the lifecycle classes reach the job service anyway (the job
  controller calls it).
- R020 without `ConsumerMoves`: nothing moved for the consumer. Its three identical copies outside published modules
  sit in two modules, one depending on the other; each alone gains little against what it loses.
- R020 with `ConsumerMoves`: move 1 carries the three copies together into a published module, −61 686; the consumer
  reaches 144 classes instead of 1377, and 1 it can't load instead of 298. That one is a framework annotation among
  the copies: publishing it would give the published module the framework.

**Conclusions.**

- Reach per module can't tell seed sets within one module apart; the class-level closure is the measure of the
  smallest library, so the report prints both.
- A framework-free library of the job framework would have to rewrite or abstract ~125 classes; with the framework
  upgraded first, the structural extraction is what the reach table shows.
- A consumer's scattered seeds need a joint move: greedy single moves miss it (`ConsumerMoves`, D068).
- The framework rule (D069) rightly flagged the annotation; the finding leaves it out.

## R017: team ownership and a planned extraction; R016 assessed (2026-12-06)

**R016 assessment.** An agent with the project's context judged R016's 20 moves: **13 Agree, 6 Partly, 1 Disagree**
(R014: 9 / 5 / 6, R006: 5 / 8 / 7, R001: 1 / 6 / 13). It filed ten more candidate pull requests in the private
findings log. Its main objections:

- Pinning constants-only classes (D060) now breaks compilation: three moves carry services into a vendor module
  but leave behind the `const val` holders they import. An inlined constant still needs its declaration at compile
  time. R014 moved those packages whole. The better rule: a constants-only class travels with its package or file.
- Three moves create new single-user modules where an existing vendor module fits; later moves then add arcs from
  that vendor module to the new ones. Most of the build-time value sits in these moves (classes with ~40 commits in
  six months inside libraries whose changes rerun 11–12 test suites).
- What the optimizer can't see: test fixtures extending a moved class, Kotlin `internal` members used across the
  new boundary, dependencies re-exported through a removed module's `api(...)`, and an `*-api` module that is a
  vendor client layer rather than a contract module (the contract price fights the owner's own plan there).

**Setup (R017).** R016 plus team ownership (D064: three teams, 180 days, `teamWeight` 20, guessed) and a planned
consumer (D065): a sibling service taking 89 classes (a job framework and a chat-tool core) as a library.

**Facts.**

- 2978 source files carry team counts. Cost 269 739 → 185 807 in 20 moves, 2 min 18 s.
- The consumer reached 4449 classes and 147 entry points before; 3764 and 32 after. The application it reached at
  first (382 classes, 115 entry points) left its reach in move 2.
- Move 2 carried 209 classes, the job controllers among them, from that application into a *vendor* library
  (−13 232: dependencies −19 528 against vendor bounds +4210). The consumer then reaches the vendor library and two
  generated vendor clients (~1900 classes). Later moves pull pieces back out (the chat tools to a new module, then
  the product-specific tools back to the application).
- An agent compared the sibling service read-only: it runs a newer major version of the framework (the target's
  framework-generated bean code doesn't load there, and the target still uses `javax` transactions and
  validation). Every jar it takes today is framework-free. It has its own job framework under the same class name
  and table name, with different columns, in its own database. The chat-tool registry gets its tools injected (no
  hard-coded list), but the job service (1000 lines) mixes vendor schedulers with the job lifecycle.

**Conclusions.**

- A seed class with a large fan-out (the job service) drags its whole neighbourhood: no move can fix that without
  splitting the class (methods as atoms, open). The report's reach table is then the list of what the split must
  cut, which is useful in itself.
- `draggedWeight` 3 per class is too weak to keep a consumer out of an application or a vendor library: the user
  wants an application on a consumer's classpath to cost beyond any gain (D067).
- The framework gap is the real constraint: a class needing the target's framework can't be loaded by the
  consumer at all. The consumer needs a price per dragged class that needs a library it can't take (open, Q48).

## R015, R016: unplaceable classes pinned, tests read, api modules kept to contracts (2026-12-06)

**Setup.** The private build (anonymized). R015: R014 plus unplaceable classes pinned (D060), one vendor arc per
module and vendor (D059), tests read as external uses (D058), api modules and a generated client frozen. R016: the
api modules unfrozen and kept to contracts by their own price (D061, `contractWeight` 2000), and a class's own unit
test moving with it.

**Facts.**

- R015: the largest move of R014 (a service class out of a heavily shared library into its only application,
  −10 830) disappeared: its unit test, read as a fixed user, made the library depend on the application.
- R016, with own unit tests moving with their class: that move came back first (−20 100). With the api modules
  unfrozen, no contract left an api module (R011–R014 moved up to 48 at once); instead three implementation classes
  left api modules for their vendor modules, one of them for exactly the non-contract price (−2 000).
- Steps took 5–7 s on 16 threads; a full read with test compilation took about two minutes once.

**Conclusions.**

1. **A dedicated signal stopped what no weight could**: api modules keep their contracts and shed implementations.
2. **Fixed users need care**: a unit test is part of its class; only other tests hold a class in place.
3. **Next**: an assessment of R016 against R014 (9/5/6).

## R014 assessed: Agree 9, Partly 5, Disagree 6 (R006: 5, 8, 7; R001: 1, 6, 13) (2026-12-06)

**Setup.** R014 (the private build, anonymized; see the R012–R014 entry) assessed by a subagent with the target's
sources, by the same standard as R001 and R006.

**Facts.**

- Agree 9, Partly 5, Disagree 6 of 20.
- Whole packages now move with the constants objects R006 left behind, so vendor packages moving to their vendor
  modules compile; a library one of them needs is charged once, the first time the vendor module needs it. Two moves
  took application-only code out of a heavily shared library; one of them also stopped two gateways from carrying a
  vendor's generated clients at runtime. No application or shared library was folded into another application.
- Wrong: two moves created modules nothing depends on, holding constants-only classes (inlined everywhere) and beans
  injected only by interface. Unfrozen api modules were hollowed again (contracts into the domain library, a
  generated client into an api module). The per-module vendor-arc price rewarded dropping one of several arcs to the
  same vendor. The dragged-classes term follows code references, while Gradle's `implementation` dependencies carry
  more at runtime. A vendor-neutral helper used by 15 callers was dragged into a vendor module with its package.

**Conclusions.**

1. **Agreement keeps rising with each piece of knowledge about the build**: 1 → 5 → 9 of 20.
2. **Fixed after this**: constants-only classes and directly unreferenced beans pinned (D060); one vendor arc per
   module and vendor (D059); api modules frozen again (Q29), generated clients frozen.
3. **Still missing**: declared Gradle dependencies (runtime transitivity, D038–D040), a module's purpose beyond
   vendor and application, and a split for a package holding both vendor-specific and neutral classes.

## R012–R014: wrapping, parallel search, dragged classes (2026-12-06)

**Setup.** The same private build as R001–R011 (anonymized). R012 added that the Lambda module wraps the service it
packages (D056) and ran on 16 threads (D057); R013 added a price per class an application drags in (D055); R014
fixed the wrapper so it always depends on what it wraps.

**Facts.**

- Speed: a step took 5–7 s on 16 threads, against 10–15 s on one; 20 moves in about 2 minutes. Not 16 times faster:
  candidate generation and the closure term run on one thread.
- R012: the move that cut the Lambda module's only code reference to its service (R011's largest) was gone. A move
  of one auth utility class from a shared library to the domain library removed about 30 module dependencies
  (−3 037): many modules seemed to depend on the shared library for that one class. The shared dump library now
  folded into another library instead of an application, for −700 in dependencies.
- R013: the Lambda move came back (−7 386): the wrapper's dependency on its service exists in the code through one
  class only, so moving that class looked like it freed the wrapper from dragging the service in. Fixed in R014: a
  wrapper's closure starts from what it wraps.
- R014: the largest moves were a service class from a shared library into the one application using it (−10 830),
  the auth utility (−5 168), and vendor packages moving to their vendor modules; the shared dump library still
  folded into another library, now at move 19 (−456).

**Conclusions.**

1. **A dependency that exists at runtime, not in the bytecode, needs declaring** (wraps): the optimizer only sees
   code references, so it will happily cut the one reference that stands for a whole packaging.
2. **The dragged-classes term and the wrapper fix changed what comes first**: moves that shrink what applications
   drag in (a service class out of a shared library) now lead.
3. **Next**: the agent's assessment of R014, against R001 (1/6/13) and R006 (5/8/7); tests read as external uses
   (D058) in the next run.

## R001–R011: eleven runs on a private multi-module build, anonymized (2026-12-06)

**Question.** Does the cost recommend moves that someone who knows the code would make?

**Setup.** A private Kotlin/Micronaut build of about 30 modules and 4 900 classes: several deployable services (a
service, its Lambda packaging, an admin service, two gateways, two legacy web apps, a CLI), shared libraries, API
modules (contracts only), and vendor-integration modules for several external systems (here VendorA to VendorH), two
of them large generated SDKs. Each run ran the optimizer at module depth for 20 moves; a subagent that read the
project's sources then judged every move Agree, Partly or Disagree, in R001 and again in R006.

**Facts.**

| Run | What changed | Outcome |
| --- | --- | --- |
| R001 | first run: one service and its closure; modularity default | Agree 1, Partly 6, Disagree 13 |
| R003, R004 | vendor keywords; dead-code pass | most cross-vendor references were converters between systems, intended; 137 unreachable classes, half of them constants-only file facades |
| R006 | whole build movable; generics and annotations read; vendor bounds priced; a price per module dependency; swaps instead of renames | Agree 5, Partly 8, Disagree 7 |
| R007 | libraries weighed by size | merging modules looked cheap (two modules needing the framework paid twice): small modules emptied |
| R008 | only libraries missing from a module's own classpath priced; entry points pinned; test support frozen | the merges gone |
| R009 | a price per core → vendor module dependency; packages and file facades moved whole | whole vendor packages moved out of the core |
| R010 | a price per dependency on an application, applications taken as modules holding an entry point | wrong: libraries holding a controller became leaves |
| R011 | applications from Gradle (application or war plugin); foreign entry points priced; API modules unfrozen | no contract moved into an application, but API modules merged with other libraries |

What the R001 assessment found missing, and how it was addressed: generic type arguments and annotations (read since
R006); users outside the analyzed closure (the whole build read, the rest frozen); classes frozen code needs
(pinned); a module's purpose: vendor, application, API (vendor labels, applications, still open for API modules);
libraries and annotation processors per module (D046); class-at-a-time moves (packages and file facades as units).
Still unseen: inlined constants, test code, change frequency.

Agent investigations of the target's history confirmed two of the owner's recollections: a shared library existed so
two services could reuse one dump/load layer (folding it into either service would make the other depend on it), and
the Lambda module packages the same service with a different runtime, so its depending on the whole service is
intended.

**Conclusions.**

1. **Knowledge about module roles, not a better search, raised agreement** from 1 to 5 of 20 moves.
2. **Every global term needs a check that it doesn't reward merging or emptying modules**: the library term did
   (R007), the dependency term still might.
3. **Roles detected by heuristics fail quietly** (R010): prefer what the build declares (Gradle plugins) over what
   the code suggests (a controller inside).
4. **Next**: a wrapper relation for packagings of one application (Q41); API modules detected reliably before they
   are priced (Q42); test bytecode as frozen users; the parallel search (Q40).

## E007 follow-up: the interface and node terms on the best setting; the new default (2026-12-06)

**Question** (Q20). Before modularity with γ 2 → 0.5 becomes the default: do the interface term and the node cost
hurt it? Both should stay on if they can (the user asked for the interface reward, D027).

**Setup.** `MergingExperiment.E007` with three more configurations on γ 2 → 0.5: λ 0.1, λ 1, node weight 1; then the
new default `StructureCost()` (D043: γ 2 → 0.5, λ 0.1, node weight 1, edge term off).

**Facts.** Exact packages / exact modules, out of 5:

| sibling, cross, spread | γ 2 → 0.5 | + λ 0.1 | + λ 1 | + node 1 | D043 (λ 0.1 and node 1) |
| --- | --- | --- | --- | --- | --- |
| 2, 1, 0 | 5 / 5 | 5 / 5 | 2 / 5 | 5 / 5 | 5 / 5 |
| 2, 1, 3 | 0 / 2 | 0 / 4 | 0 / 5 | 0 / 4 | 0 / 5 |
| 2, 3, 0 | 4 / 5 | 4 / 5 | 2 / 5 | 4 / 5 | 4 / 5 |
| 2, 3, 3 | 0 / 2 | 0 / 3 | 0 / 0 | 0 / 4 | 0 / 5 |
| 4, 1, 0 | 3 / 5 | 3 / 5 | 0 / 5 | 3 / 5 | 3 / 5 |
| 4, 1, 3 | 0 / 5 | 0 / 5 | 0 / 5 | 0 / 5 | 0 / 5 |
| 4, 3, 0 | 3 / 5 | 3 / 5 | 1 / 4 | 3 / 5 | 3 / 5 |
| 4, 3, 3 | 0 / 5 | 0 / 5 | 0 / 2 | 0 / 5 | 0 / 5 |

On the spread-3 shapes D043 ended with 5.0–5.8 of 9 packages, against 5.8–7.0 for γ 2 → 0.5 alone.

**Conclusions.**

1. **λ 0.1 and the node cost don't hurt on equal-sized packages and help modules on varied ones**; together (D043)
   they recover the planted modules in all 40 runs.
2. **λ 1 hurts**: it merges packages (sibling 4: 3.0 of 9) and loses modules on the densest varied shape.
3. **The price: more small packages merge** when sizes vary. A4 stays open.

## E007: planted modules, and a resolution per level (2026-12-06)

**Question** (Q19). With a generator whose modules are communities too, does modularity recover modules as well as
packages? Does a resolution γ > 1 (Reichardt–Bornholdt) keep small packages apart?

**Setup.** `PlantedPartition` gained `siblingEdges`: each package references each other package of its own module
that many times. New cost parameters: `resolution` (γ in `L − γ × Dout × Din / m`) and `resolutionBase`
(γ at level ℓ is `resolution × resolutionBase^(ℓ − 1)`). Modularity only (`edgeWeight = 0`, `λ = 0`,
`nodeWeight = 0`) unless stated. `MergingExperiment.E007`; shapes: sibling edges 2 or 4 × cross edges 1 or 3 ×
spread 0 or 3; 5 seeds. New metric: exact modules, the final module partition of the atoms against the planted one.

**Facts.** Exact packages / exact modules, out of 5:

| sibling, cross, spread | default (D042) | γ 1 | γ 1.5 | γ 2 | γ 1.5 → 0.75 | γ 2 → 1 | γ 2 → 0.5 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 2, 1, 0 | 0 / 5 | 5 / 0 | 4 / 0 | 5 / 0 | 5 / 5 | 5 / 0 | **5 / 5** |
| 2, 3, 0 | 0 / 2 | 1 / 0 | 4 / 0 | 4 / 0 | 4 / 4 | 4 / 0 | **4 / 5** |
| 4, 1, 0 | 0 / 0 | 0 / 5 | 3 / 0 | 3 / 0 | 3 / 5 | 3 / 5 | **3 / 5** |
| 4, 3, 0 | 0 / 0 | 0 / 4 | 3 / 0 | 2 / 0 | 3 / 5 | 3 / 5 | **3 / 5** |
| 2, 1, 3 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 2 |
| 2, 3, 3 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 2 |
| 4, 1, 3 | 0 / 1 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 2 | 0 / 0 | **0 / 5** |
| 4, 3, 3 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 3 | 0 / 0 | **0 / 5** |

(γ a → b: a at packages, b at modules.) With one γ for every level, the final number of modules equaled the number of
packages in every run except γ 1 on sibling 4, where packages merged into the 3 modules (3.0 packages, 3.0 modules).
With γ 1.5, λ 0.1 the results were close to γ 1.5. In the spread-3 shapes the final packages were 4.8–7.0 of 9; a
planted package was split in 1–2 of 5 runs in most spread-3 cells.

**Conclusions.**

1. **One resolution finds one partition.** With the same γ at every level, modularity lays the same partition at the
   package and the module level: either every package its own module or every module one package. Recovering a
   hierarchy needs a coarser scale higher up.
2. **A resolution falling with the level recovers the hierarchy.** γ 2 at packages and 0.5 at modules recovered the
   planted modules in every run of every equal-sized shape and of the denser varied-size shapes, and the packages in
   3–5 of 5 runs where packages are equal-sized. This is the first setting that recovers both levels.
3. **Varied package sizes are still lost at the package level** (0/5 everywhere with spread 3), though modules
   survive. The small packages merge; A4 stays open.
4. **E006's "every package its own module" was the single γ**, not only the generator: with module structure planted
   and one γ, the modules were still dissolved.

**Open.**

- Tune γ per level on more shapes; is `resolutionBase` 0.25 (γ 2 → 0.5) a general rule or this generator's?
- Package sizes: a size-aware null model, or accept that tiny packages merge.
- Real projects.
- Nested packages (`com.a` ⊃ `com.a.b`) as levels: deeper hierarchies and the search time they cost (Q21).

## E006: a cost relative to a null model (modularity) (2026-12-06)

**Question** (Q18). Does a term that rewards a group's inside edges beyond those expected by chance keep the planted
packages where the level-and-size cost merges them (E003)? The user's framing: a dense, closed class with few public
methods should be rewarded, like a module.

**Setup.** New cost term (`ExponentialCost.modularityWeight`, `modularityBase`): every group at level ℓ ≥ 1 earns
`weight(ℓ) × (L − Dout × Din / m)`, where `L` is the weight of all edges inside it, `Dout`, `Din` the summed out- and
in-weights of its atoms, `m` the total weight: Newman's directed modularity, unnormalized, at every level. The
interface term stays as it was. `MergingExperiment.E006`, all six shapes of E003, 5 seeds. Costs can be negative, so
the table compares end − planted instead of a ratio.

**Facts** (exact recoveries; final packages / modules):

| shape: cross edges, spread | default (D042) | modularity only | modularity, base 2 | modularity, λ 0.1 | modularity, λ 1 | default + modularity |
| --- | --- | --- | --- | --- | --- | --- |
| 1, 0 | 5/5; 9.0 / 3.0 | 4/5; 8.8 / 8.8 | 5/5; 9.0 / 9.0 | 4/5; 8.8 / 8.8 | 4/5; 8.8 / 5.0 | 5/5; 9.0 / 3.0 |
| 1, 3 | 0/5; 6.8 / 2.8 | 0/5; 7.0 / 7.0 | 0/5; 6.8 / 6.8 | 0/5; 7.0 / 6.4 | 0/5; 5.8 / 4.8 | 0/5; 6.8 / 2.4 |
| 3, 0 | 0/5; 6.6 / 1.8 | 3/5; 8.6 / 8.6 | 2/5; 8.4 / 8.4 | 3/5; 8.6 / 8.6 | 0/5; 7.4 / 4.8 | 0/5; 6.6 / 1.8 |
| 3, 3 | 0/5; 4.2 / 1.2 | 0/5; 6.2 / 6.2 | 0/5; 6.0 / 6.0 | 0/5; 5.8 / 5.8 | 0/5; 4.6 / 4.2 | 0/5; 4.6 / 1.6 |
| 5, 0 | 0/5; 4.0 / 1.2 | 4/5; 8.8 / 8.8 | 3/5; 8.6 / 8.6 | 3/5; 8.6 / 8.6 | 0/5; 6.6 / 4.4 | 0/5; 4.2 / 1.4 |
| 5, 3 | 0/5; 3.6 / 1.2 | 0/5; 6.0 / 6.0 | 0/5; 5.6 / 5.6 | 0/5; 5.8 / 5.8 | 0/5; 5.2 / 4.0 | 0/5; 3.6 / 1.2 |

End − planted was negative in every cell but two (0.00 for the default and default + modularity on shape 1, 0): the
optimizer's layout is cheaper than the planted one under every cost. Planted packages were split in 1 of 5 runs in
six cells, all with spread 3 and a modularity term.

**Conclusions.**

1. **Modularity keeps packages where the old cost merged them.** With 3 or 5 edges between packages (spread 0),
   modularity alone ends with 8.6–8.8 of 9 packages and recovers them exactly in 3–4 of 5 runs; the default ends with
   4.0–6.6 and never recovers. The main symptom of E003 is gone on equal-sized packages.
2. **Modularity puts every package in a module of its own.** In the generator, a module's packages talk to each
   other no more than to packages of other modules (a chain plus random edges), so grouping them earns nothing at the
   module level and the expected-edges term makes it cost. Read this way, the planted modules are arbitrary and the
   cost is right to dissolve them; the generator, not the cost, lacks module structure. Untested until a generator
   plants modules too.
3. **Varied package sizes stay unsolved.** With spread 3 no cost recovers the planted packages; modularity keeps more
   (5.8–7.0 of 9) than the default (3.6–6.8). Whether merging a package of 2 into a neighbor is wrong at all is A4.
4. **The interface term at λ = 1 works against modularity**: more merging, fewer modules. At λ = 0.1 it barely
   changes anything. Its scale relative to the modularity term is untuned.
5. **Adding modularity to the default changes almost nothing**: the edge term's scale dominates it.
6. **Base 2 (more weight on higher levels) is no better than base 1.**

**Open.**

- A hierarchical generator: packages dense inside, modules denser between their own packages than across. Only it
  can tell whether modularity also recovers modules (E007).
- Package sizes: does the null model need a resolution parameter (Reichardt–Bornholdt `γ`) so small groups survive?
- Scaling the interface term against the modularity term.

## E003, E004, E005: other shapes, joined size, why 1.2 degrades (2026-12-06)

**Question** (Q17). (a) Does E002's best setting survive other densities and package sizes? (b) Is the size of the
two groups joined below the LCA (`SizeMeasure.JOINED`) better than the LCA's own size? (c) Why does recovery degrade
at `sizeBase = 1.2`?

**Setup.** `MergingExperiment`, tests `E003`–`E005`, `./gradlew experiment`. The generator gained two knobs:
`crossEdges` (edges from each package to others: the first to the next package, the rest to random ones) and
`sizeSpread` (package sizes 5 ± spread, at least 2). Same base problem, 5 seeds, `λ = 1`, `nodeWeight = 1`.

**Facts.**

E003, LCA size; cells: exact recoveries, end / planted:

| cross edges, spread → levelBase, sizeBase | 2, 1.05 | 2, 1.1 | 3, 1.05 | 10, 1.05 |
| --- | --- | --- | --- | --- |
| 1, 0 (E002's shape) | **5/5**, 1.00 | **5/5**, 1.00 | 4/5, 1.00 | 0/5, 0.78 |
| 1, 3 | 0/5, 0.98 | 0/5, 0.96 | 0/5, 0.92 | 0/5, 0.72 |
| 3, 0 | 0/5, 0.76 | 0/5, 0.58 | 0/5, 0.51 | 0/5, 0.11 |
| 3, 3 | 0/5, 0.71 | 0/5, 0.55 | 0/5, 0.48 | 0/5, 0.10 |
| 5, 0 | 0/5, 0.65 | 0/5, 0.50 | 0/5, 0.40 | 0/5, 0.07 |
| 5, 3 | 0/5, 0.63 | 0/5, 0.52 | 0/5, 0.42 | 0/5, 0.07 |

With 3 or 5 cross edges the 9 planted packages end as 1.0–6.6 packages in 1–2 modules. A planted package was split
in 3 of the 120 runs (cross 3 or 5 with spread 3), never with spread 0.

E004, E002's shape; cells: final packages / modules, exact, end / planted:

| levelBase, sizeBase | LCA | JOINED |
| --- | --- | --- |
| 2, 1.02 | 8.8 / 3.0, 4/5, 1.00 | 1.0 / 1.0, 0/5, 0.84 |
| 2, 1.05 | 9.0 / 3.0, 5/5, 1.00 | 3.0 / 3.0, 0/5, 0.94 |
| 2, 1.1 | 9.0 / 3.0, 5/5, 1.00 | 6.0 / 6.0, 0/5, 0.77 |
| 2, 1.2 | 8.8 / 3.0, 4/5, 1.00 | 8.0 / 8.0, 2/5, 0.21 |
| 10, 1.05 | 5.2 / 2.2, 0/5, 0.78 | 4.0 / 4.0, 0/5, 0.90 |
| 10, 1.2 | 5.2 / 2.6, 0/5, 0.87 | 8.0 / 8.0, 2/5, 0.11 |

(levelBase 3 and 5 follow the same pattern.) With JOINED, the number of modules equals the number of packages
whenever `sizeBase ≥ 1.05`: every package ends in a module of its own.

E005, `sizeBase = 1.2`, `levelBase` 3 and 5, LCA: of the 10 runs, 6 recovered the planted layout. In every missed
run the first moves are package moves across modules with deltas of −0.9 M to −8.7 M, against −0.1 k to −10 k for
the later moves; two runs end at 1.00 of the planted cost with a different layout, two at 0.67–0.68 with 2 modules.

**Conclusions.**

1. **E002's success does not generalize.** As soon as packages vary in size or exchange 3 edges each (against 20
   inside), no setting recovers the planted layout, and the cost prefers merged layouts by a wide margin (end /
   planted down to 0.07). The cost, not the search, disagrees with the planted structure: the merged layouts are
   cheaper. D042's defaults rest on one shape only.
2. **The joined size trades one degenerate optimum for another.** By LCA size the cost merges; by joined size an
   edge between two tiny modules is cheap, so it splits every package into its own module. Neither is a fix by
   itself.
3. **The root dominates under the LCA size.** Every edge across modules pays `levelBase³ × sizeBase^45`; at 1.2 that
   is about 10⁵ per unit of weight, so the greedy search first moves whole packages to cut such edges, and can end
   in another local optimum, or in a merged layout that is genuinely cheaper. This supports the open question
   "top-level edges dominate" in 20-STRUCTURE-COST; it is a reading of the move logs, not an isolated test.
4. **The model has no notion of "more edges than expected".** A package with 20 inside edges and 3 outside ones is
   clearly a module to a human; this cost charges the outside edges by their level and has nothing that rewards the
   inside density relative to chance.

**Open.**

- A cost relative to a null model, as in Newman's modularity (inside edges against those expected by chance), has
  no trivial optimum in either direction. Untested.
- Whether A4 holds for small packages: merging a package of 2 into its neighbor may be what a person would do too.
- Real projects: everything above is synthetic.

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
4. **The optimizer only merges, never splits**, across all configurations: errors go one way. (E003 found 3
   splits in 120 runs on other shapes.)
5. **`λ` and `nodeWeight` barely matter** on this problem.

**Open.**

- One synthetic generator, one density (cliques of 5, one edge between neighbors), 5 seeds, greedy search. A real
  project may favor other values. A4 is a premise, not a fact.
- Why recovery degrades again at `sizeBase = 1.2` for `levelBase` 3 and 5: unexplored; the root's size factor
  (`s^45` on every edge across modules) is a candidate.
- The joined-size variant (size of the two groups below the LCA instead of the LCA) is untested.
- Led to D042 (Q16): the defaults became `levelBase = 2`, `sizeBase = 1.05`.
