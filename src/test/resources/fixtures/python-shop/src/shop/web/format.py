"""A page and the price format it draws, which the orders use too: a file split by its users (PY16c)."""
CURRENCY = "$"


def price(cents):
    return _symbol() + str(cents / 100)


def _symbol():
    return CURRENCY


def page(cents):
    return "<p>" + price(cents) + "</p>"
