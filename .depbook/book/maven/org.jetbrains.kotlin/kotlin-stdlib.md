+++
repository = "https://github.com/JetBrains/kotlin"
registry = "https://central.sonatype.com/artifact/org.jetbrains.kotlin/kotlin-stdlib"
feeds = []
publisher = "JetBrains"
license = "Apache-2.0"
reviewed = "2.5.0"
checked = 2026-12-26
+++
JetBrains, the Kotlin repository (since 2012, 54k stars, Apache-2.0), released with the compiler and the Gradle plugin:
2.5.0 published 2026-12-02. Pulls in `org.jetbrains:annotations` 13.0 (compile-time annotations, in the distribution's
`lib/`); its POM's `kotlin-stdlib-common`, `-jdk7` and `-jdk8` entries are constraints, not dependencies (empty
since 1.8). OSV, 2026-12-26: none for either. Its jar's SHA-1 matches Maven Central's (gradle/verification-metadata.xml,
checked against the repositories' own `.sha1` files, 2026-12-26).
