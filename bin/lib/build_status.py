"""Encode metatron-remote status rows without interpreting the terminal output."""
import json
import sys


def runners(fields):
    result = {}
    for size in fields:
        host, kind, line, *pairs = (next(fields) for _ in range(int(size)))
        status = result.setdefault(host, {})
        row = dict(zip(pairs[::2], pairs[1::2]))
        for key in ("cores", "building", "memory", "percent", "pressure", "max", "exit", "finished", "ok", "failed"):
            if key in row:
                row[key] = int(row[key])
        if "load" in row:
            row["load"] = float(row["load"])
        key = kind
        if kind in ("build", "mvn", "recent"):
            key += str(1 + sum(r["kind"] == kind for r in status.values()))
        status[key] = dict(row, kind=kind, host=host, line=line)
    return result


if __name__ == "__main__":
    # Each record starts with a field count. Labels may contain tabs or newlines.
    parts = sys.stdin.buffer.read().decode(errors="replace").split("\0")
    if parts.pop() or not parts:
        raise SystemExit("metatron-remote: incomplete status")
    print(json.dumps(runners(iter(parts)), allow_nan=False))
