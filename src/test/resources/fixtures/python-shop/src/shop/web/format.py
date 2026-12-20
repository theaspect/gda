"""A page and the price format it draws, which the orders use too: a file split by its users (PY16c)."""
CURRENCY = "$"


def _loaded():
    return {}


# Module-level code building the table the price reads: it goes with the table (PY20).
_extra = _loaded()
SYMBOLS = {"usd": CURRENCY}
SYMBOLS.update(_extra)


def price(cents):
    return _symbol() + str(cents / 100)


def _symbol():
    return SYMBOLS["usd"]


def page(cents):
    return "<p>" + price(cents) + "</p>"


# Left behind, this would read the part's private merge: it joins the part (PY20).
NAMES = dict(_extra)
# The receipt reads it together with the price: it joins the part too.
LABELS = {"usd": "dollar"}
