+++
repository = "https://github.com/JetBrains/kotlin"
registry = "https://central.sonatype.com/artifact/org.jetbrains.kotlin/kotlin-build-tools-impl"
feeds = []
publisher = "JetBrains"
license = "Apache-2.0"
reviewed = "2.5.0"
checked = 2026-12-26
+++
The Kotlin Gradle plugin runs the compiler through it (configuration kotlinBuildToolsApiClasspath); a second copy at 2.4.0, pinned `strictly` by the plugin, comes in for its ABI validation (kotlinAbiValidationCompatClasspath) with `-api`, `-cri-impl`, `kotlin-compiler-embeddable`, `-runner`, `-daemon-*`, `kotlin-script-runtime` and `kotlin-stdlib` 2.4.0. JetBrains, the Kotlin repository (since 2012, 54k stars, Apache-2.0), released with the compiler and the
plugin: 2.5.0 published 2026-12-02, 24 days ago. Pulls in `kotlin-build-tools-api`, `-cri-impl`, `kotlin-tooling-core`, `kotlin-compiler-embeddable`, `kotlin-compiler-runner`, `typescript-export-standalone-embeddable`, `kotlin-stdlib`, all 2.5.0. OSV, 2026-12-26: none for it, for what it pulls in,
or for the 2.4.0 set. Its files' SHA-256 are in gradle/verification-metadata.xml, each checked against the repository's
own SHA-1 (D194).
