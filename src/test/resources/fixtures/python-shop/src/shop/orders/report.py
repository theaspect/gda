"""Two unrelated halves: totals of orders, and labels (a file split candidate, PY16)."""
from shop.core.money import Money

RATE = 2
SUFFIX = "!"


def total(orders):
    return sum((o.amount for o in orders), Money(0))


def doubled(orders):
    return total(orders) * RATE


def label(name):
    return _upper(name) + SUFFIX


def _upper(text):
    return text.upper()


# A table of the file's functions, filled at import: module-level code using them (PY16).
ACTIONS = {"total": total, "label": label}
