import shop.core.money
from shop.orders import Order
from shop.plugins.csv import export


def serve() -> None:
    order = Order(shop.core.money.Money(100))
    export.write([order])
