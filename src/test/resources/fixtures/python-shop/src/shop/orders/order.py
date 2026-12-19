from shop.core.base import Entity
from shop.core.money import Money
from ..core import ids


class Order(Entity):
    def __init__(self, total: Money):
        self.key = ids.new_id()
        self.total = total
        self.tax = Money(0)
