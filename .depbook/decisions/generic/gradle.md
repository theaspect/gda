+++
versions = ["[9.9.2, 9.10)"]
scope = "build"
status = "approved"
date = 2026-12-26
+++
The distribution the wrapper downloads (`gradle/wrapper/gradle-wrapper.properties`), which runs every build;
pinned by `distributionSha256Sum` (a Gradle upgrade changes it too).

Why 9.9.2: the newest release at least two weeks old on 2026-12-05 (9.9.3 was 8 days old), fixing the advisories above.
Approved by the owner 2026-12-05 (moved from .claude/ALLOWLIST.md).
