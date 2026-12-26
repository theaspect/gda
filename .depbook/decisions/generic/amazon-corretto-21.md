+++
versions = ["[21.0.13, 22)"]
scope = "tool"
status = "approved"
date = 2026-12-26
+++
The JDK on this machine for gda (its toolchain and Gradle's daemon) and the user's `JAVA_HOME`, in
`~/.jdks/corretto-21.0.13.1.2` from the zip (no installer, no registry). Replaces Eclipse Temurin, which the owner
reported compromised (2026-12-26): a new JDK only from Amazon Corretto. `~/.gradle/gradle.properties` lists only the
Corretto JDKs for toolchains, with auto-detection and auto-download off. Approved by the owner 2026-12-26 (Q142).
CI installs the same archive by its SHA-256 (`scripts/ci/corretto.sh`; `CorrettoPinTest` keeps the pin inside this
range). Bump within 21 after each quarterly release, once it is two weeks old: the script, its checksums and the
machine together.
