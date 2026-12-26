+++
repository = "https://github.com/gradle/gradle"
registry = "https://gradle.org/releases"
feeds = ["https://github.com/gradle/gradle"]
publisher = "Gradle Inc."
license = "Apache-2.0"
reviewed = "9.9.4"
checked = 2026-12-26
+++
Gradle Inc. Since 2009, 19k stars, Apache-2.0. Releases and build times: https://services.gradle.org/versions/all.

**9.9.4** (built 2026-12-10, checked 2026-12-26): OSV none against `org.gradle:gradle-core` 9.9.4. It fixes
GRADLE-2026-0014 (critical: code injection in the Kotlin DSL plugin accessors, a dependency publisher runs code in the
build) and GRADLE-2026-0015 (high: the repository content filter `includeModule` matches by regular expression,
admitting unintended modules), both affecting 9.9.2 and fixed in 8.14.9 and 9.9.4.
- Distribution SHA-256 (`gradle-9.9.4-bin.zip.sha256` from services.gradle.org):
  `b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b`.
- Wrapper JAR SHA-256 (`gradle-9.9.4-wrapper.jar.sha256`), unchanged since 9.9.2:
  `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`.

Earlier: 9.9.2 (built 2026-11-19) fixed every gradle/gradle advisory published until then, among them
GHSA-gqrr-4j89-5267 (the client trusts a project-supplied daemon registry).
