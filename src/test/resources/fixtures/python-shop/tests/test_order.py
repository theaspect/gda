from shop.core.money import Money
from shop.orders.order import Order


def test_total():
    assert Order(Money(5)).total == Money(5)
