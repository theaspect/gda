+++
versions = ["[9.10.1, 9.11)"]
scope = "build"
status = "approved"
date = 2026-12-26
+++
Exact stack frames (`Analyzer` with `SourceInterpreter`): where each call's arguments come from, value flow along
call chains (F10, Q75). Rejected: an own light interpreter over the core visitor (flow-insensitive, approximate).
Approved by the owner 2026-12-06, Q75 (moved from .claude/ALLOWLIST.md).
