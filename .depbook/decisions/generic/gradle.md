+++
versions = ["[9.9.4, 9.10)"]
scope = "build"
status = "approved"
date = 2026-12-26
+++
The distribution the wrapper downloads (`gradle/wrapper/gradle-wrapper.properties`), which runs every build;
pinned by `distributionSha256Sum` (a Gradle upgrade changes it too).

In use: 9.9.4 (2026-12-26), for GRADLE-2026-0014 and -0015; first taken as 9.9.2 on 2026-12-05, then the newest release
at least two weeks old.
Approved by the owner 2026-12-05 (moved from .claude/ALLOWLIST.md).

9.9.2 has GRADLE-2026-0014 (critical) and -0015 (high), fixed in 9.9.4: the range starts there (the owner, Q140, 2026-12-26)
