"""Plugins loaded by name: a dynamic import over a list of module names (PY13)."""
import importlib

NAMES = ["csv.export"]


def load():
    for name in NAMES:
        importlib.import_module(f"{__name__}.{name}")
