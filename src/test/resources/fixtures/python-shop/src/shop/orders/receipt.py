from shop.web.format import price


def receipt(order):
    return price(order.total.cents)
