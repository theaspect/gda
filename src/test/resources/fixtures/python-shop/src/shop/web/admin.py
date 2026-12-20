"""The same import in two functions (R124): the uses count once each, not once per import."""


def show():
    from shop.web import format
    return format.page(1)


def label():
    from shop.web import format
    return format.price(2)
