"""Commands looked up by name (PY18): the table reaches the report's functions through getattr."""


def _run(name):
    def call(orders):
        from shop.orders import report
        return getattr(report, name)(orders)
    return call


COMMANDS = {"total": _run("total")}

# A command table by group and name; a job list elsewhere names its commands by their command line (PY22).
GROUPS = {"report": ("reports", {"total": _run("total")})}
