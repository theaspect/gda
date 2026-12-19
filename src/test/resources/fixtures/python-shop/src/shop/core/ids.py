import uuid


def new_id() -> str:
    return uuid.uuid4().hex


def last_order_id() -> str:
    # Deferred: orders imports core at load time, so core reaches orders only from inside a function.
    from shop.orders import repo

    return repo.OrderRepo.__name__
