+++
versions = ["[9.9.2, 9.10)"]
scope = "build"
status = "approved"
date = 2026-12-26
+++
Connects to a target Gradle project and runs build actions in its daemon; taken from Gradle's repository only
(an `exclusiveContent` filter in build.gradle.kts).

Risk: analysing a project runs that project's build scripts. Only analyse projects you trust. Approved by the owner
2026-12-05 (moved from .claude/ALLOWLIST.md).
