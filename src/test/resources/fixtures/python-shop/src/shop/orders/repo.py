from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from shop.orders.order import Order


class OrderRepo:
    def save(self, order: "Order") -> None:
        pass
