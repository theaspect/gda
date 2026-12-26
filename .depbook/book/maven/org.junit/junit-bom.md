+++
repository = "https://github.com/junit-team/junit-framework"
registry = "https://central.sonatype.com/artifact/org.junit/junit-bom"
feeds = []
publisher = "JUnit team"
license = "EPL-2.0"
reviewed = "6.1.3"
checked = 2026-12-26
+++
JUnit team, the same project and release as `junit-jupiter` (https://github.com/junit-team/junit-framework, since 2015,
7k stars, EPL-2.0). 6.1.3 published 2026-08-07 (Maven Central's Last-Modified; its `.sha1` matches the POM).

The BOM itself (`junit-bom-6.1.3.pom`, read 2026-12-26): `packaging pom`, no parent, no code. Only a
`dependencyManagement` of 16 JUnit artifacts, all 6.1.3: `junit-jupiter`, `-api`, `-engine`, `-params`,
`-migrationsupport`, `junit-platform-commons`, `-console`, `-engine`, `-launcher`, `-reporting`, `-suite`, `-suite-api`,
`-suite-engine`, `-testkit`, `junit-start`, `junit-vintage-engine`. It pulls nothing in: it only fixes the versions of
what a build declares. License EPL-2.0 in the POM.

JUnit publishes its advisories against the modules (`junit-platform-reporting` among them), not the BOM: ask OSV about
the modules the build uses (`advisories --used`).
