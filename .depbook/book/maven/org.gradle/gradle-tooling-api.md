+++
repository = "https://github.com/gradle/gradle"
registry = "https://repo.gradle.org/gradle/libs-releases"
feeds = []
publisher = "Gradle Inc."
license = "Apache-2.0"
reviewed = "9.9.2"
checked = 2026-12-26
+++
Gradle Inc., as Gradle. 9.9.2 published 2026-11-19, matching the wrapper. Not on Maven Central: from
`https://repo.gradle.org/gradle/libs-releases`. Pulls in only `slf4j-api` 2.0.17. OSV: none for either.

**Advisories since (2026-12-26):** OSV lists two against `org.gradle:gradle-core` 9.9.2, both fixed in 8.14.9 and
9.9.4 (changed 2026-12-13): GRADLE-2026-0014, critical, code injection in the Kotlin DSL plugin accessors (a dependency
publisher runs code in the build); GRADLE-2026-0015, high, the repository content filter `includeModule` matches by
regular expression, admitting unintended modules. 9.9.2 is affected.
