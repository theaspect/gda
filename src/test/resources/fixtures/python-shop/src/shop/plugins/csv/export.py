import csv
import io


def write(rows) -> str:
    out = io.StringIO()
    csv.writer(out).writerows([[r.key] for r in rows])
    return out.getvalue()
