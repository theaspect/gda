+++
repository = "https://github.com/gradle/gradle"
registry = "https://gradle.org/releases"
feeds = ["https://github.com/gradle/gradle"]
publisher = "Gradle Inc."
license = "Apache-2.0"
reviewed = "9.9.2"
checked = 2026-12-26
+++
Gradle Inc. Since 2009, 19k stars, Apache-2.0. 9.9.2 built 2026-11-19. OSV: none. GitHub advisories: every one
published up to 2026-11-19 is fixed in 9.9.2, among them GHSA-gqrr-4j89-5267 (the client trusts a project-supplied daemon
registry), which matters to a tool that opens arbitrary target projects.

- Distribution SHA-256 (`gradle-9.9.2-bin.zip.sha256` from services.gradle.org):
  `971fcd7150ca4ba04852c0b2ca0d2d0ab9468e14b03473eab19528809914c76b`.
- Wrapper JAR SHA-256 (`gradle-9.9.2-wrapper.jar.sha256`):
  `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`.

**Advisories since (2026-12-26):** OSV lists two against `org.gradle:gradle-core` 9.9.2, both fixed in 8.14.9 and
9.9.4 (changed 2026-12-13): GRADLE-2026-0014, critical, code injection in the Kotlin DSL plugin accessors (a dependency
publisher runs code in the build); GRADLE-2026-0015, high, the repository content filter `includeModule` matches by
regular expression, admitting unintended modules. 9.9.2 is affected.
