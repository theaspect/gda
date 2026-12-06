# Allowlist: third-party tools, plugins and packages

Approved items for this project, each with a version range and a dated trust analysis. A version inside the range is
pre-approved; anything else goes through the global CLAUDE.md §New dependencies first. Inside a range, the version
actually picked still gets the age check (at least two weeks old) and an [OSV](https://osv.dev) query, for it and for
everything it resolves to.

| Item | Versions | Scope | Status |
| --- | --- | --- | --- |
| [Gradle](#gradle) (the wrapper's distribution) | `[9.9.2, 9.10)` | build | approved 2026-12-05 |
| [Kotlin JVM plugin](#kotlin-jvm-plugin) | `[2.5.0, 2.6)` | build | approved 2026-12-05, before the two-week rule allowed |
| [clikt-core](#clikt-core) | `[5.2.1, 5.3)` | build | approved 2026-12-05 |
| [Gradle Tooling API](#gradle-tooling-api) | `[9.9.2, 9.10)` | build | approved 2026-12-05 |
| [JUnit Jupiter](#junit-jupiter) (tests only) | `[6.1.3, 6.2)` | build | approved 2026-12-05 |
| [ASM](#asm) | `[9.10.1, 9.11)` | build | approved 2026-12-06 |
| [ASM analysis](#asm-analysis) (`asm-analysis`, `asm-tree`) | `[9.10.1, 9.11)` | build | approved 2026-12-06 (Q75) |
| [Temurin JDK image](#temurin-jdk-image) (Docker, for third-party builds) | `17.0.21_9-jdk-noble` by digest | tool | approved 2026-12-07 (Q82) |

## Gradle

The distribution the wrapper downloads (`gradle/wrapper/gradle-wrapper.properties`), which runs every build.

**Why 9.9.2:** the newest release at least two weeks old (9.9.3 was 8 days old). It fixes every gradle/gradle advisory
published up to 2026-11-19, among them GHSA-gqrr-4j89-5267 (the client trusts a project-supplied daemon registry),
which matters to a tool that opens arbitrary target projects.

**Trust analysis (2026-12-05):** Gradle Inc., https://github.com/gradle/gradle, https://gradle.org/releases. Since
2009, 19k stars, Apache-2.0. 9.9.2 was built 2026-11-19. OSV: none. GitHub advisories: all fixed in 9.9.2.
- Distribution SHA-256 (`gradle-9.9.2-bin.zip.sha256` from services.gradle.org):
  `971fcd7150ca4ba04852c0b2ca0d2d0ab9468e14b03473eab19528809914c76b`, pinned as `distributionSha256Sum`.
- Wrapper JAR SHA-256 (`gradle-9.9.2-wrapper.jar.sha256`):
  `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`.

## Kotlin JVM plugin

`org.jetbrains.kotlin:kotlin-gradle-plugin`, plugin id `org.jetbrains.kotlin.jvm`.

**Why 2.5.0, the newest release:** an exception to "never the newest", approved by the user. It was 3 days old
(published 2026-12-02). The newest release past two weeks was 2.4.21 (2026-10-08).

**Trust analysis (2026-12-05):** JetBrains, https://github.com/JetBrains/kotlin,
https://central.sonatype.com/artifact/org.jetbrains.kotlin/kotlin-gradle-plugin/2.5.0. Since 2012, 54k stars,
Apache-2.0. Brings `kotlin-stdlib` 2.5.0, which brings `org.jetbrains:annotations` 13.0 (compile-time annotations;
found in the distribution's `lib/`, 2026-12-05). OSV: none for any of the three.

## clikt-core

`com.github.ajalt.clikt:clikt-core`: command-line parsing (commands, subcommands, options).

**Why `clikt-core`, not `clikt`:** the full `clikt` artifact adds Mordant 3.1.1 (terminal styling), which brings JNA
native code. `clikt-core` has the same command and option API with plain-text help.

**Trust analysis (2026-12-05):** AJ Alt, https://github.com/ajalt/clikt,
https://central.sonatype.com/artifact/com.github.ajalt.clikt/clikt-core. Since 2018, 3k stars, Apache-2.0. 5.2.1
published 2026-11-18. Pulls in only `kotlin-stdlib` 2.4.21. OSV: none.

## Gradle Tooling API

`org.gradle:gradle-tooling-api`, from `https://repo.gradle.org/gradle/libs-releases` (not on Maven Central). Connects
to a target Gradle project and runs build actions in its daemon.

**Risk:** analysing a project runs that project's build scripts. Only analyse projects you trust.

**Trust analysis (2026-12-05):** Gradle Inc., as [Gradle](#gradle). 9.9.2 published 2026-11-19, matching the wrapper.
Pulls in only `slf4j-api` 2.0.17. OSV: none for either.

## JUnit Jupiter

`org.junit.jupiter:junit-jupiter` and `org.junit.platform:junit-platform-launcher`, test scope only.

**Trust analysis (2026-12-05):** JUnit team, https://github.com/junit-team/junit-framework,
https://central.sonatype.com/artifact/org.junit.jupiter/junit-jupiter/6.1.3. Since 2015, 7k stars, EPL-2.0. 6.1.3
published 2026-08-07. Pulls in `junit-jupiter-api`, `-params`, `-engine`, `junit-platform-commons` 6.1.3,
`opentest4j` 1.3.0, `apiguardian-api` 1.1.2, `jspecify` 1.0.0. OSV: none for any of them.

## ASM

`org.ow2.asm:asm`, bytecode reading for the structure optimizer's adapter (D004, R014): which class and member uses
which. **Rejected:** a hand-written class-file reader; the constant pool gives class-level edges in about 100 lines,
but member-level edges need instruction parsing.

**Trust analysis (2026-12-06):** OW2 consortium, https://gitlab.ow2.org/asm/asm, https://asm.ow2.io,
https://central.sonatype.com/artifact/org.ow2.asm/asm. Since 2002; maintainers Eric Bruneton, Eugene Kuleshov, Rémi
Forax (POM); no GitHub stars (hosted on OW2's GitLab). BSD-3-Clause. 9.10.1 published 2026-05-23, the newest release.
No transitive dependencies (the POM declares none). OSV: none for 9.10.1 or any version of `org.ow2.asm:asm`.
Downloads not measured; ASM is embedded in Gradle, Spring, Mockito, Kotlin and JaCoCo.

## ASM analysis

`org.ow2.asm:asm-analysis` and the `org.ow2.asm:asm-tree` it requires: exact stack frames (`Analyzer` with
`SourceInterpreter`), so the read knows where each call's arguments come from, value flow along call chains (F10,
Q75). **Rejected:** an own light interpreter over the core visitor (no dependency, but flow-insensitive, approximate).

**Trust analysis (2026-12-06):** OW2 consortium, the same project, maintainers and release as `asm` above:
https://gitlab.ow2.org/asm/asm, https://central.sonatype.com/artifact/org.ow2.asm/asm-analysis,
https://central.sonatype.com/artifact/org.ow2.asm/asm-tree. BSD-3-Clause. 9.10.1 published 2026-05-23 (6.5 months
old). `asm-analysis` requires `asm-tree` 9.10.1, which requires `asm` 9.10.1; nothing else. OSV (queried 2026-12-06):
none for any version of either. Downloads not published by Maven Central, not measured. Approved by the owner
2026-12-06 (Q75).

## Temurin JDK image

`eclipse-temurin` 17 JDK, the Docker Official Image, to build third-party code (the SDK fork's proof of concept, Q80)
in a container instead of on the host: only the repository is mounted, Maven's cache lives in a Docker volume, no
credentials or home directory are mounted. `./mvnw` inside downloads Apache Maven from Maven Central.
**Rejected:** building on the host (the build's plugins would see the host's credentials).

**Trust analysis (2026-12-07):** Eclipse Adoptium (Eclipse Foundation), a Docker Official Image:
https://github.com/adoptium/containers, https://hub.docker.com/_/eclipse-temurin. About 405 million pulls, 823 stars.
GPLv2 with the Classpath Exception. Tag `17.0.21_9-jdk-noble` pushed 2026-11-20 (17 days old), pinned by digest
`sha256:e7984fb69c35910b108a5070b30631c8d350142317b91a5f57313d753fd69987`. Advisories for the image not queried
(OS packages of Ubuntu noble; OSV covers the JDK's own). Approved by the owner 2026-12-07 (Q82).
