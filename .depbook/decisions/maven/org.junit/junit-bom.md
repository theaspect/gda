+++
versions = ["[6.1.3, 6.2)"]
scope = "build"
status = "approved"
date = 2026-12-26
+++
The test dependencies' versions: `testImplementation(platform("org.junit:junit-bom:6.1.3"))` in build.gradle.kts
pins `junit-jupiter` and `junit-platform-launcher`, which are declared without versions. Same range as those two:
moves with them.
