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
    defUses    per top-level function or class ("" for module-level code): its loads of each name (PY16); a
               module-level statement binding or changing a top-level name (`X = ...`, `X[k] = ...`, `X += ...`,
               `X.update(...)`) counts under that name, and the other names of a tuple target use the first (PY20)
    defChains  per top-level function or class: its dotted attribute chains (PY16)
    chains     {dotted attribute chain: occurrences}, e.g. "store.blocks.Block"; a lookup by name counts as the chain it
               names (PY18): `getattr(steps, "ocr")`, or a call `run("ocr")` of a function doing `getattr(steps, param)`
    stringPaths per top-level function or name: its tuples and lists of two strings or more, as "a/b" (PY22)
    defStatements per top-level function: its body's statements as [line, end line, [names it loads or imports]] (PY21);
               a dict returned or assigned whole, by its entries
    (in defUses and defChains, a key "@a/b" holds what a module-level dict's entry at keys a, b uses: a command table)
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
        self.dispatch = {}  # PY18: function name -> (its parameter's index, the dotted object it looks the parameter up on)
        self.shadow = False  # PY22: reading a table's entry again under its key path: per entry only, not file-wide
        self.string_paths = {}  # PY22: top-level function or name -> the string tuples it holds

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

    def _bound(self, target):
        """The top-level names a module-level target binds: `X`, `X, Y`, or `X[k]`/`X.a` of a name bound before."""
        if isinstance(target, ast.Name):
            return [target.id]
        if isinstance(target, (ast.Tuple, ast.List)):
            return [n for e in target.elts for n in self._bound(e)]
        if isinstance(target, ast.Starred):
            return self._bound(target.value)
        root = dotted(target.value) if isinstance(target, (ast.Subscript, ast.Attribute)) else None
        root = root.split(".")[0] if root else None
        return [root] if root in self.names else []

    def _owned(self, node, owners):
        """PY20: a module-level statement building top-level names counts under the first; the others use it."""
        if self.depth > 0 or self.top != "" or not owners:
            return self.generic_visit(node)
        self.top = owners[0]
        self.generic_visit(node)
        self.top = ""
        for other in owners[1:]:
            if other != owners[0]:
                own = self.def_uses.setdefault(other, {})
                own[owners[0]] = own.get(owners[0], 0) + 1

    def _names(self, targets):
        if self.depth == 0:
            for target in targets:
                for name in (self._bound(target) if isinstance(target, (ast.Name, ast.Tuple, ast.List)) else []):
                    if name not in self.names:
                        self.names.append(name)

    def visit_Assign(self, node):
        self._names(node.targets)
        if self.depth == 0 and self.top == "":
            self._entries(node.value, [])
        self._owned(node, [n for t in node.targets for n in self._bound(t)])

    def _entries(self, node, path):
        """PY22: a module-level dict's entries by key path (nested dicts, through tuples and lists), each read again
        under "@a/b" so a string tuple naming the path elsewhere reaches what the entry uses."""
        if isinstance(node, ast.Dict):
            for key, value in zip(node.keys, node.values):
                if not (isinstance(key, ast.Constant) and isinstance(key.value, str)):
                    continue
                inner = path + [key.value]
                if len(inner) >= 2:
                    top, self.top, self.shadow = self.top, "@" + "/".join(inner), True
                    self.visit(value)
                    self.top, self.shadow = top, False
                self._entries(value, inner)
        elif isinstance(node, (ast.Tuple, ast.List)):
            for element in node.elts:
                self._entries(element, path)

    def _strings(self, node):
        values = [e.value for e in node.elts if isinstance(e, ast.Constant) and isinstance(e.value, str)]
        if not self.shadow and len(values) >= 2 and len(values) == len(node.elts):
            self.string_paths.setdefault(self.top, set()).add("/".join(values))
        self.generic_visit(node)

    visit_Tuple = _strings
    visit_List = _strings

    def visit_AnnAssign(self, node):
        self._names([node.target])
        if self.depth == 0 and self.top == "" and node.value is not None:
            self._entries(node.value, [])
        self._owned(node, self._bound(node.target))

    def visit_AugAssign(self, node):
        self._owned(node, self._bound(node.target))

    def visit_Expr(self, node):
        call = node.value if isinstance(node.value, ast.Call) else None
        name = dotted(call.func) if call is not None and isinstance(call.func, ast.Attribute) else None
        root = name.split(".")[0] if name else None
        self._owned(node, [root] if root in self.names else [])

    def visit_Call(self, node):
        name = dotted(node.func)
        if self.dynamic is None and name and (name == "__import__" or name.split(".")[-1] == "import_module"):
            self.dynamic = node.lineno
        # PY18: a lookup by a literal name is the chain it names.
        if name == "getattr" and len(node.args) >= 2 and dotted(node.args[0]) and literal(node.args[1]):
            self._chain(dotted(node.args[0]) + "." + literal(node.args[1]))
        elif name in self.dispatch:
            index, target = self.dispatch[name]
            if index < len(node.args) and literal(node.args[index]):
                self._chain(target + "." + literal(node.args[index]))
        self.generic_visit(node)

    def _chain(self, chain):
        if not self.shadow:
            self.chains[chain] = self.chains.get(chain, 0) + 1
        own = self.def_chains.setdefault(self.top, {})
        own[chain] = own.get(chain, 0) + 1

    def visit_Name(self, node):
        if isinstance(node.ctx, ast.Load):
            if not self.shadow:
                self.uses[node.id] = self.uses.get(node.id, 0) + 1
            own = self.def_uses.setdefault(self.top, {})
            own[node.id] = own.get(node.id, 0) + 1

    def visit_Attribute(self, node):
        chain = dotted(node)
        if chain and isinstance(node.ctx, ast.Load):
            if not self.shadow:
                self.chains[chain] = self.chains.get(chain, 0) + 1
            own = self.def_chains.setdefault(self.top, {})
            own[chain] = own.get(chain, 0) + 1
        # The chain's inner parts are not chains of their own: only the root name counts as a use.
        inner = node.value
        while isinstance(inner, ast.Attribute):
            inner = inner.value
        self.visit(inner)


def statements(tree):
    """PY21: each top-level function's body statements, with the names each loads or binds by an import."""
    found = {}
    for function in tree.body:
        if not isinstance(function, (ast.FunctionDef, ast.AsyncFunctionDef)):
            continue
        rows = []
        for statement in function.body:
            # A dict returned or assigned whole counts by its entries: its keys may serve different callers (R122).
            value = statement.value if isinstance(statement, (ast.Return, ast.Assign, ast.AnnAssign)) else None
            if isinstance(value, ast.Dict) and value.keys and all(k is not None for k in value.keys):
                parts = [(k, v) for k, v in zip(value.keys, value.values)]
            else:
                parts = [(statement, statement)]
            for first, last in parts:
                names = set()
                for node in ast.walk(first) if first is last else list(ast.walk(first)) + list(ast.walk(last)):
                    if isinstance(node, ast.Name) and isinstance(node.ctx, ast.Load):
                        names.add(node.id)
                    elif isinstance(node, (ast.Import, ast.ImportFrom)):
                        names.update((a.asname or a.name).split(".")[0] for a in node.names)
                rows.append([first.lineno, getattr(last, "end_lineno", last.lineno), sorted(names)])
        found[function.name] = rows
    return found


def literal(node):
    """The text of a string constant that is an identifier, else None."""
    if isinstance(node, ast.Constant) and isinstance(node.value, str) and node.value.isidentifier():
        return node.value
    return None


def dispatchers(tree):
    """PY18: top-level functions looking one of their parameters up by name, `getattr(obj, param)` anywhere in their
    body (a closure's too): name -> (the parameter's index, the dotted object)."""
    found = {}
    for statement in tree.body:
        if not isinstance(statement, (ast.FunctionDef, ast.AsyncFunctionDef)):
            continue
        params = [a.arg for a in statement.args.posonlyargs + statement.args.args]
        for node in ast.walk(statement):
            if (isinstance(node, ast.Call) and dotted(node.func) == "getattr" and len(node.args) >= 2
                    and isinstance(node.args[1], ast.Name) and node.args[1].id in params and dotted(node.args[0])):
                found[statement.name] = (params.index(node.args[1].id), dotted(node.args[0]))
                break
    return found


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
    reader.dispatch = dispatchers(tree)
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
                 defChains=reader.def_chains, stringPaths={k: sorted(v) for k, v in reader.string_paths.items()},
                 defStatements=statements(tree))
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
