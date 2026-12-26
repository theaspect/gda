+++
versions = ["[9.9.4, 9.10)"]
scope = "build"
status = "approved"
date = 2026-12-26
+++
Connects to a target Gradle project and runs build actions in its daemon; taken from Gradle's repository only
(an `exclusiveContent` filter in build.gradle.kts).

Risk: analysing a project runs that project's build scripts. Only analyse projects you trust. Approved by the owner
2026-12-05 (moved from .claude/ALLOWLIST.md).

9.9.2 has GRADLE-2026-0014 (critical) and -0015 (high), fixed in 9.9.4: the range starts there (the owner, Q140, 2026-12-26)
