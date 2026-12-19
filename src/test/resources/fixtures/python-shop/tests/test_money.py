from shop.core.money import Money


def test_plus():
    assert Money(1).plus(Money(2)) == Money(3)
