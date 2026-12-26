+++
versions = ["[5.2.1, 5.3)"]
scope = "build"
status = "approved"
date = 2026-12-26
+++
Command-line parsing (commands, subcommands, options).

Why `clikt-core`, not `clikt`: the full artifact adds Mordant 3.1.1 (terminal styling), which brings JNA native code;
`clikt-core` has the same command and option API with plain-text help. Approved by the owner 2026-12-05 (moved from
.claude/ALLOWLIST.md).
