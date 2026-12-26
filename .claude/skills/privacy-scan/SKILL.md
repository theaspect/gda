---
name: privacy-scan
description: Check that gda's repository says nothing about a project gda analyzed (its company, people, modules, packages, classes, tables, tickets, vendors, paths), in the staged diff, the working tree or the whole git history. Build the target's term list, scan, judge every hit Agree / Partly / Disagree, fix the leaks, record the verdicts with reasons. Use before every commit that touches specs, tests or docs after a run on a private target, before contributing a run back (gda skill, phase 4), and before publishing or pushing a branch.
---

# Privacy scan: nothing of the analyzed project in gda

gda is public; the builds it analyzes are not. Everything learned from a target stays in the git-ignored
`.claude/specs/60-research/runs/`, and what reaches gda's history is anonymized ("a service", "VendorA", "the
sibling repository"). Anonymizing by hand misses things: a test fixture named after the target's class, its ticket
prefix in a test, a module name in a commit message, a vendor's abbreviation in a comment. All of these happened
here, and the history had to be rewritten. This scan catches them before they are committed.

The script reads the target and writes only into the runs folder. It needs Python 3.8+ (standard library only) and
git.

## Files

All in `.claude/specs/60-research/runs/privacy/` (git-ignored: they name the target):

| File | What |
| --- | --- |
| `<target>.terms.tsv` | the terms: `term`, `kind`, `generic`, `why` (the kind's reason), `evidence` (where it came from) |
| `decisions.tsv` | the verdicts: `term`, `where` (a path glob, `*` for everywhere), `verdict`, `reason`, `date` |
| `tree.md`, `history.md`, … | a scan's report: the hits still to judge |

## 1. Build the terms

```bash
python scripts/privacy_scan.py terms <target> [<sibling> …] --config <run>.properties \
    --out .claude/specs/60-research/runs/privacy/<target>.terms.tsv
```

Rebuild it when the target changes (new people, modules, classes). It collects, from the target's git metadata and
tracked files:

| Kind | From | Why it identifies the target |
| --- | --- | --- |
| project | the checkout's folder, the remote's owner and name, a company domain's first part | names it outright |
| domain | authors' e-mail domains, except public mail services | names the company |
| person | authors' and committers' names, e-mails, e-mail names, name parts of 5+ letters | real people, never published |
| module | `include(...)` in `settings.gradle(.kts)` | its structure, recognisable to its team |
| package | the source roots' first two segments and the third | usually the company's reverse domain |
| class | source file names starting with a capital | recognisable, even when generic-looking |
| package, class, module (Python) | packages (folders holding an `__init__.py`), `class X` declarations, module names with an underscore (`order_repo`) | a Python project's structure (D147) |
| table | `@Table`, `@MappedEntity`, `tableName` in sources and migrations | its schema |
| ticket | a prefix in 10+ commit subjects (`ABC-123`), standard ones (CVE, RFC, SHA…) aside | names its tracker |
| path | the checkout's absolute path | the machine and the project |
| vendor | `vendor.<name>` keywords of the run configuration (`--config`) | its business partners |

Add a term the sources can't show (a customer's name the owner mentions, a product name) as a row by hand, kind
`project`, with the owner's words as the evidence.

## 2. Scan

```bash
P=.claude/specs/60-research/runs/privacy
python scripts/privacy_scan.py scan --terms $P/<target>.terms.tsv --decisions $P/decisions.tsv --staged      # a commit
python scripts/privacy_scan.py scan --terms $P/<target>.terms.tsv --decisions $P/decisions.tsv --out $P/tree.md
python scripts/privacy_scan.py scan --terms $P/<target>.terms.tsv --decisions $P/decisions.tsv --history --out $P/history.md
```

- `--staged`: only the lines the staged diff adds. Before every commit after a run on a private target; the
  pre-commit hook (`scripts/hooks/pre-commit`) runs it for every `*.terms.tsv` in the private folder, plus the short
  names (under three letters, which term lists skip) in its `hook.patterns`, one extended regex per line. Before
  both, every hook checks the shared list of private words and the commit's addresses (`privacy_scan.py words`,
  D192); `commit-msg` and `pre-push` check the message and every commit the remote lacks.
- default: every tracked file and path in the working tree.
- `--history`: every version of every file on every ref, every path ever, every commit message, every author and
  committer. Before the first push or publish, and after any history rewrite.

Exit code 0: nothing to judge. 1: hits to judge, or leaks decided before that are still there.

The scanned repository's own class names (its file names and `class`/`object`/`interface` declarations) don't
count: a class gda declares itself is gda's, even if the target has one of the same name.

## 3. Judge each term

The report lists the terms to judge, most specific first, then **plain words** (one dictionary word that is also a
target's name: `project`, `client`, `Address`) in a compact list. For each term, read its hits and decide:

| Verdict | When | Then |
| --- | --- | --- |
| **Agree** | a leak: the target's name used as the target's (a module path, a class, a person, a ticket, a vendor, its abbreviation) | fix it (step 4); record it, so a later scan reports it if it comes back |
| **Partly** | a generic word used in the target's sense, or next to the target's other names (a fixture class in a package shaped like the target's: `x.acmebilling.Info` for its `vendorbilling.Info`) | reword it to a textbook name (step 4); record it |
| **Disagree** | not a leak: the word in its common sense (`applied`, `project`), a public library's or framework's name (`io.kotest`, Grails's `BootStrap`), a maintainer named in a dependency's trust analysis, the repository owner's own name as the author | record it with the reason; later scans skip it |

Decide on the meaning, not the spelling: the same word can be both. A two-letter vendor keyword is Disagree inside an
unrelated word and Agree as `com.example.vendor.<those letters>`, the target's abbreviation for that vendor. When unsure, it is a leak: rewording costs a minute,
a leak can't be taken back once published.

Record every verdict, with a reason someone else can check:

```bash
python scripts/privacy_scan.py decide $P/decisions.tsv --term applied --verdict Disagree \
    --reason "The English verb (a change applied), not the vendor"
python scripts/privacy_scan.py decide $P/decisions.tsv --term <first name> --where .claude/ALLOWLIST.md --verdict Disagree \
    --reason "A library maintainer of that name in a dependency's trust analysis, not the target's person"
python scripts/privacy_scan.py decide $P/decisions.tsv --term project --term client --verdict Disagree \
    --reason "Plain English words in their common sense"
```

`--where` narrows a Disagree to a path glob (`author *` for commit authorship, `commit *` for messages): use it when
the word is fine in one place and would be a leak in another. Plain words are usually one `decide` with several
`--term`s, after reading each first hit.

## 4. Fix the leaks

- **The working tree**: replace the name with a textbook one: `com.example`, `Order`, `Invoice`, `:store`, `acme`
  for a vendor, `ABC-12` for a ticket, "a service", "the sibling repository" in prose. Never a shortened or altered
  form of the target's name (a fixture once shortened a target's crypto service's name). Run the tests the change touches.
- **A leak already committed**: rewriting history needs the owner's yes, every time. Before it: a backup bundle
  (`git bundle create <scratch>/before.bundle --all`) and a clean working tree. Rewrite only the paths that held the
  name (`scan --history` lists them, with each version's blob), the same replacements as the fix:
  `git filter-branch --tree-filter "python -I <script that edits only those paths>" -- --all`; commit messages with
  `--msg-filter`. Then `git update-ref -d refs/original/refs/heads/<branch>`, `git reflog expire --expire=now --all`,
  `git gc --prune=now`, and `scan --history` again until it is clean. A published history can't be taken back by a
  rewrite: forks and caches keep it. That is why `--history` runs before the first push.
- **A leak in a commit's author or e-mail**: the owner's own work address belongs in the target, not in gda. Commit
  to gda with a personal address or GitHub's no-reply one (`<id>+<user>@users.noreply.github.com`), set in the
  repository's `user.email`; rewrite earlier commits with `--env-filter`, with the owner's yes.

## 5. Report

Tell the owner, in a few lines: the mode scanned, the terms judged (Agree / Partly / Disagree counts), each leak and
where it was, what was fixed and how (tree, history rewrite), and what is left for them to decide. The scan's
report and the decisions stay in the runs folder; nothing of them is committed.
