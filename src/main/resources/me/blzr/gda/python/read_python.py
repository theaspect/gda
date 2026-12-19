"""gda's Python reader (D146): what each Python file declares and imports, as JSON on stdout.

Parses only (`ast.parse`): the project's code is never imported or run. Standard library only, so it runs on the
system Python (`python -I read_python.py <root>...`) and, unchanged, on GraalPy inside the JVM. The JSON is the
contract with gda's `PythonReader`; resolving imports to the project's modules happens there.

Each root is a directory whose subdirectories are top-level packages (a `src/` layout's `src`, or a tests folder).
Output: {"roots": [{"root": ..., "files": [file...]}]}, one file:

    path       the file's path under its root, with "/"
    module     its dotted name; a package's `__init__.py` is `pkg.__init__`
    package    whether it is an `__init__.py`
    error      a syntax error, when the file doesn't parse (nothing else is read then)
    imports    [{kind: "import"|"from"|"dynamic", module, level, names: [[name, alias]], alias, line, typeOnly, local}]
           ("dynamic": a module-level string naming a module, in a file importing modules by name, PY13)
    classes    [{name, bases: [dotted text], decorators: [dotted text], line}]
    functions  [{name, decorators: [dotted text], line}]
    names      top-level names bound by assignments
    main       whether it has `if __name__ == "__main__":`
    uses       {name: loads of that name}
    defUses    per top-level function or class ("" for module-level code): its loads of each name (PY16)
    defChains  per top-level function or class: its dotted attribute chains (PY16)
    chains     {dotted attribute chain: occurrences}, e.g. "store.blocks.Block"
"""
import ast
import json
import os
import re
import sys
import tokenize

SKIP_DIRS = {"__pycache__", ".venv", "venv", ".git", ".tox", ".mypy_cache", ".pytest_cache", "node_modules", "build", "dist"}


def dotted(node):
    """`a.b.c` for a Name or an Attribute chain on a Name; the text of anything else, or None."""
    parts = []
    while isinstance(node, ast.Attribute):
        parts.append(node.attr)
        node = node.value
    if isinstance(node, ast.Name):
        parts.append(node.id)
        return ".".join(reversed(parts))
    if isinstance(node, ast.Call):
        return dotted(node.func)
    if isinstance(node, ast.Subscript):  # Generic[T], list[X]
        return dotted(node.value)
    return None


def is_type_checking(test):
    name = dotted(test)
    return name in ("TYPE_CHECKING", "typing.TYPE_CHECKING")


def is_main_guard(test):
    return (isinstance(test, ast.Compare) and isinstance(test.left, ast.Name) and test.left.id == "__name__"
            and len(test.comparators) == 1 and isinstance(test.comparators[0], ast.Constant)
            and test.comparators[0].value == "__main__")


class Reader(ast.NodeVisitor):
    def __init__(self):
        self.imports, self.classes, self.functions, self.names = [], [], [], []
        self.main = False
        self.uses, self.chains = {}, {}
        self.top = ""  # the top-level function or class being read; "" at module level (PY16)
        self.def_uses, self.def_chains = {}, {}
        self.type_only = 0
        self.depth = 0  # inside a function or class body: imports there are local
        self.dynamic = None  # the line of a call importing a module by name (importlib.import_module, __import__)

    def visit_If(self, node):
        if is_main_guard(node.test):
            self.main = True
        if is_type_checking(node.test):
            self.type_only += 1
            for child in node.body:
                self.visit(child)
            self.type_only -= 1
            for child in node.orelse:
                self.visit(child)
            return
        self.generic_visit(node)

    def _import(self, kind, node, module=None, level=0, names=(), alias=None):
        self.imports.append({"kind": kind, "module": module, "level": level, "names": [list(n) for n in names],
                             "alias": alias, "line": node.lineno, "typeOnly": self.type_only > 0,
                             "local": self.depth > 0})

    def visit_Import(self, node):
        for a in node.names:
            self._import("import", node, module=a.name, alias=a.asname)

    def visit_ImportFrom(self, node):
        self._import("from", node, module=node.module, level=node.level or 0,
                     names=[(a.name, a.asname) for a in node.names])

    def _decorators(self, node):
        return [d for d in (dotted(x) for x in node.decorator_list) if d]

    def visit_ClassDef(self, node):
        top = self.top
        if self.depth == 0:
            self.top = node.name
            self.classes.append({"name": node.name, "bases": [b for b in (dotted(x) for x in node.bases) if b],
                                 "decorators": self._decorators(node), "line": node.lineno})
        self.depth += 1
        self.generic_visit(node)
        self.depth -= 1
        self.top = top

    def _function(self, node):
        top = self.top
        if self.depth == 0:
            self.top = node.name
            self.functions.append({"name": node.name, "decorators": self._decorators(node), "line": node.lineno})
        self.depth += 1
        self.generic_visit(node)
        self.depth -= 1
        self.top = top

    visit_FunctionDef = _function
    visit_AsyncFunctionDef = _function

    def visit_Assign(self, node):
        if self.depth == 0:
            for target in node.targets:
                if isinstance(target, ast.Name):
                    self.names.append(target.id)
        self.generic_visit(node)

    def visit_AnnAssign(self, node):
        if self.depth == 0 and isinstance(node.target, ast.Name):
            self.names.append(node.target.id)
        self.generic_visit(node)

    def visit_Call(self, node):
        name = dotted(node.func)
        if self.dynamic is None and name and (name == "__import__" or name.split(".")[-1] == "import_module"):
            self.dynamic = node.lineno
        self.generic_visit(node)

    def visit_Name(self, node):
        if isinstance(node.ctx, ast.Load):
            self.uses[node.id] = self.uses.get(node.id, 0) + 1
            own = self.def_uses.setdefault(self.top, {})
            own[node.id] = own.get(node.id, 0) + 1

    def visit_Attribute(self, node):
        chain = dotted(node)
        if chain and isinstance(node.ctx, ast.Load):
            self.chains[chain] = self.chains.get(chain, 0) + 1
            own = self.def_chains.setdefault(self.top, {})
            own[chain] = own.get(chain, 0) + 1
        # The chain's inner parts are not chains of their own: only the root name counts as a use.
        inner = node.value
        while isinstance(inner, ast.Attribute):
            inner = inner.value
        self.visit(inner)


MODULE_NAME = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)*$")


def module_strings(tree):
    """The string constants assigned at module level, alone or in a list, tuple or set, that look like module names."""
    found = []
    for statement in tree.body:
        value = statement.value if isinstance(statement, (ast.Assign, ast.AnnAssign)) else None
        items = value.elts if isinstance(value, (ast.List, ast.Tuple, ast.Set)) else [value]
        for item in items:
            if isinstance(item, ast.Constant) and isinstance(item.value, str) and MODULE_NAME.match(item.value):
                found.append(item.value)
    return found


def read_file(root, path):
    rel = os.path.relpath(path, root).replace(os.sep, "/")
    parts = rel[:-3].split("/")
    package = parts[-1] == "__init__"
    entry = {"path": rel, "module": ".".join(parts), "package": package}
    try:
        with tokenize.open(path) as f:
            source = f.read()
        tree = ast.parse(source, filename=rel)
    except (SyntaxError, UnicodeDecodeError, ValueError) as e:
        entry["error"] = f"{type(e).__name__}: {e}"
        return entry
    reader = Reader()
    reader.visit(tree)
    if reader.dynamic is not None:
        # PY13: a file importing modules by name; its module-level strings that look like module names are the
        # candidates (absolute, or relative to its package: `f"{__name__}.{name}"`); the reader keeps those
        # naming the project's modules, as deferred imports.
        for name in module_strings(tree):
            reader.imports.append({"kind": "dynamic", "module": name, "level": 0, "names": [], "alias": None,
                                   "line": reader.dynamic, "typeOnly": False, "local": True})
    entry.update(imports=reader.imports, classes=reader.classes, functions=reader.functions, names=reader.names,
                 main=reader.main, uses=reader.uses, chains=reader.chains, defUses=reader.def_uses,
                 defChains=reader.def_chains)
    return entry


def read_root(root):
    files = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = sorted(d for d in dirnames if d not in SKIP_DIRS and not d.startswith("."))
        for name in sorted(filenames):
            if name.endswith(".py"):
                files.append(read_file(root, os.path.join(dirpath, name)))
    return {"root": os.path.abspath(root).replace(os.sep, "/"), "files": files}


def main(argv):
    if len(argv) < 2:
        print("usage: read_python.py <root> [<root>...]", file=sys.stderr)
        return 2
    json.dump({"roots": [read_root(r) for r in argv[1:]], "python": sys.version.split()[0]}, sys.stdout)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
