from shop.web.format import LABELS, price


def receipt(order):
    return price(order.total.cents) + " " + LABELS["usd"]
