#!/usr/bin/env python3
"""Find what a repository says about another one: the privacy scan before a commit or a publish.

gda's own repository is public, while the builds it analyzes are private. This script builds a list of the terms
that identify an analyzed repository (its people, modules, packages, classes, tables, tickets, paths), then scans
this repository for them: the working tree, the staged diff, or the whole history (every version of every file,
every commit message and author). An agent judges each hit Agree (a leak: fix it), Partly (a generic word used in
the target's sense: reword it) or Disagree (not a leak: record why), and records the verdict, so the next scan
shows only what is new.

Python 3.8+, standard library only. Run it from the repository to scan (default: the current directory).

    python scripts/privacy_scan.py terms <target-repo> --out <dir>/<name>.terms.tsv
    python scripts/privacy_scan.py scan --terms <dir>/<name>.terms.tsv [--decisions <dir>/decisions.tsv]
                                        [--staged | --history] [--out <dir>/scan.md]
    python scripts/privacy_scan.py decide <dir>/decisions.tsv --term T [--term T2] --verdict Disagree --reason "..."
                                        [--where GLOB]

Keep the terms, the decisions and the reports in a git-ignored folder (in gda: .claude/specs/60-research/runs/
privacy/): they name the target. The skill .claude/skills/privacy-scan/SKILL.md says how to judge the hits.

The git hooks also check every commit and push against one shared list of private words (Python 3.11+ for it):

    python scripts/privacy_scan.py words pre-commit | commit-msg <file> | pre-push <remote> | history

The list lives outside every repository, in ~/.config/private-words.toml (or the file PRIVATE_WORDS names):

    words = ['\\bmy-secret-project\\b', '@my-company\\.com']    # regular expressions, in any case

    [[allowed]]                         # a hit judged to be harmless
    match = "secret-project"            # the text that was found
    repository = "my-tool"              # only there, by the name on GitHub; without it everywhere
    path = "docs/history.md"            # the same for a file
    reason = "a public project of that name"

Turn the hooks on once per clone: git config core.hooksPath scripts/hooks
"""
import argparse
import collections
import datetime
import fnmatch
import os
import re
import subprocess
import sys

KINDS = {
    "project": "the repository's own name or its remote's owner: names the target outright",
    "domain": "an e-mail domain of its authors that is not a public mail service: names the company",
    "person": "an author or committer of the target: a real person, never to be published",
    "module": "a Gradle project path of the target: its structure, recognisable to its team",
    "package": "a package root of the target's sources: usually the company's reverse domain",
    "class": "a class or file name from the target's sources: recognisable, even when it looks generic",
    "table": "a database table of the target: its schema",
    "ticket": "the target's ticket prefix (as in commit subjects): names its tracker",
    "path": "a local path of the target's checkout: names the machine and the project",
    "vendor": "a vendor keyword of the run configuration: names the target's business partners",
}
PUBLIC_MAIL = {"gmail.com", "googlemail.com", "outlook.com", "hotmail.com", "yahoo.com", "icloud.com", "proton.me",
               "protonmail.com", "users.noreply.github.com", "github.com", "mail.ru", "yandex.ru", "live.com"}
BOTS = re.compile(r"dependabot|renovate|github-actions|\[bot\]|^GitHub$|noreply@github\.com", re.I)
SOURCE_ROOT = re.compile(r"(?:^|/)src/[^/]+/(?:kotlin|java|groovy|scala)/(.+)/[^/]+$")
SOURCE_FILE = re.compile(r"\.(kt|kts|java|groovy|scala|gsp)$")
TABLE = re.compile(r"""(?:tableName|@Table\s*\(\s*(?:name\s*=\s*)?|@MappedEntity\s*\(\s*(?:value\s*=\s*)?)\s*[:=]?\s*["']([A-Za-z][A-Za-z0-9_]{2,})["']""")
INCLUDE = re.compile(r"""["']:?([A-Za-z0-9_.-]+(?::[A-Za-z0-9_.-]+)*)["']""")
TICKET = re.compile(r"\b([A-Z][A-Z0-9]{1,9})-\d{1,6}\b")
WORD = re.compile(r"[A-Za-z0-9_][A-Za-z0-9_.@+:/-]*")
GENERIC = re.compile(r"^(?:[A-Z]?[a-z]+)$")  # one plain word: Address, client, line (judged in one pass)
STANDARD_PREFIXES = {"SHA", "CVE", "GHSA", "RFC", "ISO", "UTF", "JSR", "JEP", "JDK", "KT", "IDEA", "GRADLE", "HTTP",
                     "TLS", "AES", "RSA", "ES", "PEP", "OSV", "CWE", "UTC", "GMT"}


def git(repo, *args):
    return subprocess.run(["git", "-C", repo, *args], capture_output=True, check=True).stdout.decode("utf-8", "replace")


def write_tsv(path, rows, header):
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\t".join(header) + "\n")
        for r in rows:
            f.write("\t".join(str(c).replace("\t", " ").replace("\n", " ") for c in r) + "\n")


def read_tsv(path):
    if not path or not os.path.exists(path):
        return []
    with open(path, encoding="utf-8") as f:
        header = f.readline().rstrip("\n").split("\t")
        return [dict(zip(header, line.rstrip("\n").split("\t"))) for line in f if line.strip()]


# ---------------------------------------------------------------- terms

def collect_terms(repo):
    """{(term, kind): evidence} for one target repository, from its git metadata and tracked files only."""
    terms = {}

    def add(term, kind, evidence):
        term = term.strip()
        if len(term) >= 3 and (term, kind) not in terms:
            terms[(term, kind)] = evidence

    top = os.path.abspath(repo)
    add(os.path.basename(top), "project", "the checkout's folder name")
    add(top.replace("\\", "/"), "path", "the checkout's absolute path")
    for url in git(repo, "remote", "-v").split():
        m = re.search(r"[:/]([^/:]+)/([^/]+?)(?:\.git)?$", url)
        if m and ("://" in url or "@" in url):
            add(m.group(1), "project", f"the remote's owner ({url})")
            add(m.group(2), "project", f"the remote's repository name ({url})")

    people = collections.Counter()
    for line in git(repo, "log", "--all", "--format=%an%x01%ae%x01%cn%x01%ce").splitlines():
        for v in line.split("\x01"):
            if v and not BOTS.search(v):
                people[v] += 1
    for who, n in people.items():
        if "@" in who:
            local, dom = who.split("@", 1)
            add(who, "person", f"an author's e-mail, {n} commits")
            add(local.split("+")[-1], "person", f"an author's e-mail name, {n} commits")
            if dom.lower() not in PUBLIC_MAIL:
                add(dom, "domain", f"the domain of an author's e-mail ({who})")
                if len(dom.split(".")[0]) >= 5:
                    add(dom.split(".")[0], "project", f"the company part of the domain {dom}")
        else:
            add(who, "person", f"an author's name, {n} commits")
            for part in who.split():
                if len(part) >= 5:  # a surname or a rare first name; short first names would match everywhere
                    add(part, "person", f"part of the author name {who!r}")

    tickets = collections.Counter(TICKET.findall(git(repo, "log", "--all", "--format=%s")))
    for prefix, n in tickets.items():
        if n >= 10 and prefix not in STANDARD_PREFIXES:
            add(prefix + "-", "ticket", f"{n} commit subjects carry {prefix}-<number>")

    files = git(repo, "ls-files").splitlines()
    for f in files:
        name = os.path.basename(f)
        if name.startswith("settings.gradle"):
            text = open(os.path.join(repo, f), encoding="utf-8", errors="replace").read()
            for block in re.findall(r"include\s*\(?([^)\n]*(?:\n[^)]*)?)\)?", text):
                for m in INCLUDE.finditer(block):
                    path = m.group(1).lstrip(":")
                    add(path.split(":")[-1], "module", f"included in {f}")
        m = SOURCE_ROOT.search(f)
        if m:
            segs = m.group(1).split("/")
            if len(segs) >= 2:
                add(".".join(segs[:2]), "package", f"a source root, e.g. {f}")
            if len(segs) >= 3:
                add(segs[2], "package", f"a package segment under {'.'.join(segs[:2])}")
        if SOURCE_FILE.search(name):
            stem = SOURCE_FILE.sub("", name)
            if stem[:1].isupper():  # a class; lowercase stems are scripts and views (main.kts, index.gsp)
                add(stem, "class", f"a source file, e.g. {f}")
                if SOURCE_FILE.search(name) and (f.endswith((".kt", ".java", ".groovy"))):
                    try:
                        for t in TABLE.findall(open(os.path.join(repo, f), encoding="utf-8", errors="replace").read()):
                            add(t, "table", f"declared in {f}")
                    except OSError:
                        pass
        if f.endswith(".py") and "/third_party/" not in f"/{f}":
            # A Python project (D147): its packages (directories holding an __init__.py), its classes, and its module
            # names with an underscore (a one-word module name is a plain word: store, media).
            parts = f.split("/")
            if name == "__init__.py" and len(parts) >= 2:
                add(parts[-2], "package", f"a Python package, e.g. {f}")
            stem = name[:-3]
            if "_" in stem.strip("_") and not stem.startswith("test_"):
                add(stem, "module", f"a Python module, e.g. {f}")
            try:
                for cls in re.findall(r"(?m)^class\s+([A-Z][A-Za-z0-9_]*)", open(os.path.join(repo, f), encoding="utf-8", errors="replace").read()):
                    add(cls, "class", f"a Python class, e.g. {f}")
            except OSError:
                pass
        if f.endswith((".sql", ".yml", ".yaml", ".xml")) and ("changelog" in f or "migration" in f):
            try:
                for t in re.findall(r"tableName[\"']?\s*[:=]\s*[\"']?([A-Za-z][A-Za-z0-9_]{2,})",
                                    open(os.path.join(repo, f), encoding="utf-8", errors="replace").read()):
                    add(t, "table", f"a migration, e.g. {f}")
            except OSError:
                pass
    return terms


def cmd_terms(a):
    rows = []
    for repo in a.repos:
        for (term, kind), evidence in sorted(collect_terms(repo).items(), key=lambda kv: (kv[0][1], kv[0][0])):
            generic = "yes" if kind in ("class", "module", "package", "table") and GENERIC.match(term) else ""
            rows.append((term, kind, generic, KINDS[kind], f"{os.path.basename(os.path.abspath(repo))}: {evidence}"))
    for config in a.config or []:
        for line in open(config, encoding="utf-8"):
            m = re.match(r"\s*vendor\.([A-Za-z0-9_-]+)\s*=\s*(.+)", line)
            if not m or m.group(1) in ("allow", "class"):
                continue
            for kw in {m.group(1), *[k.strip() for k in m.group(2).split(",")]}:
                if len(kw) >= 2:
                    rows.append((kw, "vendor", "", KINDS["vendor"], f"{os.path.basename(config)}: vendor.{m.group(1)}"))
    write_tsv(a.out, rows, ["term", "kind", "generic", "why", "evidence"])
    counts = collections.Counter(r[1] for r in rows)
    print(f"{len(rows)} terms -> {a.out}: " + ", ".join(f"{k} {n}" for k, n in sorted(counts.items())))


# ---------------------------------------------------------------- scan

class Matcher:
    """Single-word terms through a token set (fast); multi-word ones and tickets by substring or pattern."""

    def __init__(self, rows, own_classes):
        self.exact, self.folded, self.phrases, self.tickets = {}, {}, [], []
        for r in rows:
            term, kind = r["term"], r["kind"]
            if kind == "class" and term in own_classes:
                continue  # a class of the scanned repository itself
            if kind == "ticket":
                self.tickets.append((re.compile(r"\b" + re.escape(term) + r"\d+\b"), r))
            elif kind == "path" or " " in term:
                self.phrases.append((term.lower(), r))
            elif kind == "class":
                self.exact.setdefault(term, r)
            else:
                self.folded.setdefault(term.lower(), r)

    def find(self, line):
        found = []
        low = line.lower()
        for tok in WORD.findall(line):
            parts = {tok, tok.strip(".:/-")}
            for sep in "@/:+":
                for p in list(parts):
                    parts.update(p.split(sep))
            for p in list(parts):
                bits = p.split(".")
                parts.update(bits)
                parts.update(".".join(bits[:i]) for i in range(2, len(bits)))
            for p in parts:
                if p in self.exact:
                    found.append(self.exact[p])
                r = self.folded.get(p.lower())
                if r:
                    found.append(r)
        found += [r for t, r in self.phrases if t in low]
        found += [r for p, r in self.tickets if p.search(line)]
        return list({r["term"]: r for r in found}.values())  # one hit per term and line, though two repos name it


def sources(repo, mode):
    """(where, text) pairs: where is a path, 'commit <sha>' or 'author <sha>'."""
    if mode == "staged":
        diff = git(repo, "diff", "--cached", "-U0", "--no-color")
        path = None
        for line in diff.splitlines():
            if line.startswith("+++ "):
                path = line[6:] if line.startswith("+++ b/") else None
            elif line.startswith("+") and path:
                yield path, line[1:]
        return
    if mode == "tree":
        for f in git(repo, "ls-files").splitlines():
            yield "path " + f, f
            try:
                data = open(os.path.join(repo, f), "rb").read()
            except OSError:
                continue
            if b"\0" not in data[:8000]:
                for line in data.decode("utf-8", "replace").splitlines():
                    yield f, line
        return
    # history: every blob of every ref, every message and author, every path ever
    objs = git(repo, "rev-list", "--all", "--objects").splitlines()
    paths = {}
    for line in objs:
        sha, _, path = line.partition(" ")
        if path:
            paths.setdefault(sha, path)
    for path in sorted(set(paths.values())):
        yield "path " + path, path
    proc = subprocess.Popen(["git", "-C", repo, "cat-file", "--batch"], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    for sha, path in paths.items():
        proc.stdin.write((sha + "\n").encode())
        proc.stdin.flush()
        header = proc.stdout.readline().split()
        if len(header) < 3:
            continue
        kind, size = header[1].decode(), int(header[2])
        data = proc.stdout.read(size)
        proc.stdout.read(1)
        if kind != "blob" or b"\0" in data[:8000]:
            continue
        for line in data.decode("utf-8", "replace").splitlines():
            yield f"{path} (blob {sha[:10]})", line
    proc.stdin.close()
    proc.wait()
    log = git(repo, "log", "--all", "--format=%x02%H%x01%an <%ae>%x01%cn <%ce>%x01%B")
    for entry in log.split("\x02")[1:]:
        sha, author, committer, body = entry.split("\x01", 3)
        yield f"author {sha[:10]}", author + " " + committer
        for line in body.splitlines():
            yield f"commit {sha[:10]}", line


DECLARATION = re.compile(r"\b(?:class|interface|object|enum|record|typealias)\s+([A-Z][A-Za-z0-9_]*)")


def own_classes(repo):
    """Class names the scanned repository declares itself: a hit on one of them is its own code, not the target's."""
    names = set()
    for f in git(repo, "ls-files").splitlines():
        if not SOURCE_FILE.search(f):
            continue
        names.add(SOURCE_FILE.sub("", os.path.basename(f)))
        try:
            names.update(DECLARATION.findall(open(os.path.join(repo, f), encoding="utf-8", errors="replace").read()))
        except OSError:
            pass
    return names


def decided(decisions, term, where):
    for d in decisions:
        if d["term"].lower() == term.lower() and fnmatch.fnmatch(where, d.get("where") or "*"):
            return d
    return None


def cmd_scan(a):
    rows = [r for f in a.terms for r in read_tsv(f)]
    decisions = read_tsv(a.decisions)
    mode = "staged" if a.staged else "history" if a.history else "tree"
    own = own_classes(a.repo)
    matcher = Matcher(rows, own)
    hits = collections.defaultdict(list)  # term -> [(where, line)]
    meta = {}
    for where, line in sources(a.repo, mode):
        for r in matcher.find(line):
            key = r["term"]
            meta[key] = r
            if len(hits[key]) < 2000:
                hits[key].append((where, line.strip()[:200]))

    new, persisting, accepted = [], [], 0
    for term, hs in hits.items():
        open_hits = []
        for where, line in hs:
            d = decided(decisions, term, where.split(" (blob")[0])
            if d and d["verdict"] == "Disagree":
                accepted += 1
            elif d:
                persisting.append((term, where, line, d))
            else:
                open_hits.append((where, line))
        if open_hits:
            new.append((term, open_hits))

    def order(item):
        r = meta[item[0]]
        return (r.get("generic") == "yes", r["kind"] == "class", -len(item[1]), item[0].lower())

    new.sort(key=order)
    out = [f"# Privacy scan: {mode} of {os.path.abspath(a.repo)}", "",
           f"{datetime.date.today()}. Terms: {len(rows)} from {', '.join(a.terms)}. "
           f"To judge: {len(new)} terms; decided Agree/Partly but still present: {len(persisting)} hits; "
           f"accepted (Disagree): {accepted} hits.", ""]
    if persisting:
        out += ["## Still present after an Agree or Partly verdict (fix incomplete)", ""]
        for term, where, line, d in persisting[:200]:
            out.append(f"- `{term}` ({d['verdict']}, {d.get('date', '')}): {where}: `{line}`")
        out.append("")
    out += ["## To judge", "",
            "Each term: Agree (a leak: fix it), Partly (a generic word in the target's sense: reword it) or "
            "Disagree (not a leak: `decide` it with the reason). Generic one-word class names come last.", ""]
    generic = [(t, hs) for t, hs in new if meta[t].get("generic") == "yes"]
    for term, hs in new:
        r = meta[term]
        if r.get("generic") == "yes":
            continue
        flag = ""
        files = collections.Counter(w.split(" (blob")[0] for w, _ in hs)
        out.append(f"### `{term}` · {r['kind']}{flag} · {len(hs)} hits in {len(files)} places")
        out.append(f"Why it is a term: {r['why']} ({r['evidence']}).")
        for where, line in hs[:5]:
            out.append(f"- {where}: `{line}`")
        if len(hs) > 5:
            out.append(f"- … and {len(hs) - 5} more in " + ", ".join(list(files)[:6]))
        out.append("")
    if generic:
        out += ["## Plain words (judge in one pass)", "",
                "One plain word each, also a name in the target. Usually Disagree (the word in its common sense), "
                "but read the first hit: a word used in the target's sense, or next to its other names, is Partly.", ""]
        for term, hs in generic:
            r = meta[term]
            out.append(f"- `{term}` ({r['kind']}, {len(hs)} hits): {hs[0][0]}: `{hs[0][1][:100]}`")
        out.append("")
    text = "\n".join(out) + "\n"
    if a.out:
        os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
        open(a.out, "w", encoding="utf-8", newline="\n").write(text)
        print(f"{mode}: {len(new)} terms to judge, {len(persisting)} hits still present, {accepted} accepted -> {a.out}")
    else:
        sys.stdout.write(text)
    return 1 if new or persisting else 0


def cmd_decide(a):
    rows = read_tsv(a.file)
    for term in a.term:
        rows.append({"term": term, "where": a.where, "verdict": a.verdict, "reason": a.reason,
                     "date": str(datetime.date.today())})
    write_tsv(a.file, [[r.get(k, "") for k in ("term", "where", "verdict", "reason", "date")] for r in rows],
              ["term", "where", "verdict", "reason", "date"])
    print(f"recorded {a.verdict} for {len(a.term)} term(s) at {a.where} in {a.file}")


# --- The shared list of private words (the git hooks) ---------------------------------------------------------------

WORDS = os.environ.get("PRIVATE_WORDS") or os.path.join(os.path.expanduser("~"), ".config", "private-words.toml")
NOREPLY = "@users.noreply.github.com"
NL = "\n"


def run_git(*args):
    return subprocess.run(["git", "-c", "core.quotePath=off", *args], capture_output=True, check=True).stdout.decode(
        "utf-8", errors="replace")


def added_lines(diff):
    """The names of the changed files, and the lines added to them, as (where, text)."""
    path, in_header = "", False
    for line in diff.split(NL):
        if line.startswith("diff --git "):
            path, in_header = "", True
        elif in_header and line.startswith("+++ ") and line != "+++ /dev/null":
            path = line[4:].rstrip("\t")
            yield path, path
        elif in_header and line.startswith("rename to "):
            yield line[10:], line[10:]
        elif in_header and line.startswith("Binary files "):
            print(f"Not checked, it is binary: {line}", file=sys.stderr)
            yield "a binary file", line
        elif line.startswith("@@ "):
            in_header = False
        elif not in_header and line.startswith("+"):
            yield path, line[1:]


def checked_address(email):
    if not email.endswith(NOREPLY) and email != "noreply@github.com":  # the latter: made on GitHub's pages
        sys.exit(f"Stopped: the commit would publish {email}. Set git config user.email to your GitHub {NOREPLY} address")
    return "the address", email


def staged_lines():
    for who in ("GIT_AUTHOR_IDENT", "GIT_COMMITTER_IDENT"):
        yield checked_address(run_git("var", who).split("<")[1].split(">")[0])
    yield from added_lines(run_git("diff", "--cached", "--no-color", "--no-ext-diff", "--no-prefix", "--unified=0"))


def message_lines(path):
    with open(path, encoding="utf-8", errors="replace") as f:
        for line in f.read().split(NL):
            if line.startswith("# ------------------------ >8"):  # git commit -v: what follows is the diff
                return
            if not line.startswith("#"):
                yield "the message", line


def commit_lines(*which):
    for commit in run_git("rev-list", *which).split():
        for email in run_git("show", "--no-patch", "--format=%ae%n%ce", commit).split():
            yield checked_address(email)
        for line in run_git("show", "--no-patch", "--format=%an%n%cn%n%B", commit).split(NL):
            yield f"the message of {commit[:8]}", line
        yield from added_lines(run_git("show", "--format=", "--no-color", "--no-ext-diff", "--no-prefix", "--unified=0",
                                       "-m", commit))


def pushed_lines(remote):
    """Every commit the remote lacks: a rebase or --no-verify skipped the other hooks for some of them."""
    for update in sys.stdin.read().splitlines():
        name, ours = update.split()[2], update.split()[1]
        yield "the branch or tag", name
        if set(ours) == {"0"}:  # it is being deleted
            continue
        yield from commit_lines(ours, "--not", f"--remotes={remote}")


def repository_name():
    try:
        address = run_git("remote", "get-url", "origin").strip()
    except subprocess.CalledProcessError:
        address = run_git("rev-parse", "--show-toplevel").strip()
    return address.rstrip("/").removesuffix(".git").split("/")[-1]


def word_hits(lines, known):
    words = [re.compile(word, re.IGNORECASE) for word in known["words"]]
    allowed = known.get("allowed", [])
    if any(not each.get("reason") for each in allowed):
        sys.exit(f"Stopped: something allowed in {WORDS} has no reason")
    ours = repository_name()
    judged = {(each["match"].lower(), each.get("path")) for each in allowed if each.get("repository", ours) == ours}
    return [f"{where}: {found[0]!r} in: {text.strip()[:120]}" for where, text in lines for word in words
            for found in word.finditer(text) if not {(found[0].lower(), None), (found[0].lower(), where)} & judged]


def cmd_words(a):
    try:
        import tomllib
        with open(WORDS, encoding="utf-8") as f:
            known = tomllib.loads(f.read())
    except (OSError, ValueError, ImportError) as error:  # whoever turned the hooks on wants them to check
        sys.exit(f"Stopped: no list of private words ({error}). See scripts/privacy_scan.py for its format")
    if not known.get("words"):
        sys.exit(f"Stopped: {WORDS} has no words")
    if a.hook == "commit-msg":
        lines = message_lines(a.args[0])
    elif a.hook == "pre-push":
        lines = pushed_lines(a.args[0])
    elif a.hook == "pre-commit":
        lines = staged_lines()
    else:
        lines = commit_lines("--all")
    found = word_hits(lines, known)
    if found:
        sys.exit(NL.join(["Stopped, this looks private:", *("  " + f for f in found), f"Fix it, or judge it harmless in {WORDS}"]))
    return 0


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    t = sub.add_parser("terms", help="build the term list of one or more target repositories")
    t.add_argument("repos", nargs="+")
    t.add_argument("--out", required=True)
    t.add_argument("--config", action="append", help="a gda run configuration: its vendor.<name> keywords (repeatable)")
    s = sub.add_parser("scan", help="scan this repository for the terms")
    s.add_argument("--terms", nargs="+", required=True)
    s.add_argument("--decisions")
    s.add_argument("--repo", default=".")
    g = s.add_mutually_exclusive_group()
    g.add_argument("--staged", action="store_true", help="only lines the staged diff adds")
    g.add_argument("--history", action="store_true", help="every version of every file, messages and authors")
    s.add_argument("--out")
    d = sub.add_parser("decide", help="record a verdict on a term")
    d.add_argument("file")
    d.add_argument("--term", required=True, action="append", help="repeat for several terms")
    d.add_argument("--verdict", required=True, choices=["Agree", "Partly", "Disagree"])
    d.add_argument("--reason", required=True)
    d.add_argument("--where", default="*", help="a path glob the verdict covers (default: everywhere)")
    w = sub.add_parser("words", help="check against the shared list of private words (the git hooks)")
    w.add_argument("hook", choices=["pre-commit", "commit-msg", "pre-push", "history"])
    w.add_argument("args", nargs="*")
    a = p.parse_args()
    if hasattr(sys.stderr, "reconfigure"):
        sys.stderr.reconfigure(encoding="utf-8")
    return {"terms": cmd_terms, "scan": cmd_scan, "decide": cmd_decide, "words": cmd_words}[a.cmd](a) or 0


if __name__ == "__main__":
    sys.exit(main())
