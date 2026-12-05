# Fixtures

Tests run the real Tooling API against small Gradle builds in `src/test/resources/fixtures/`, never against a mock of
Gradle. A fixture is the oracle: its expected graph is known and written down here.

## Rules

- **Hermetic:** dependencies resolve from a local repository inside the fixture. The only download is the Gradle
  distribution itself (cached in `~/.gradle` after the first run).
- **Metadata only, no jars:** resolution reads metadata, not artifacts, so a module in the local repository is a single
  Gradle Module Metadata file (`<name>-<version>.module`) with `apiElements` and `runtimeElements` variants and no
  files. The repository accepts `gradleMetadata()` only, so a missing `.module` fails instead of falling back to a POM.
- **Own Gradle version:** each fixture has `gradle/wrapper/gradle-wrapper.properties`, pinned to the project's Gradle
  version with `distributionSha256Sum`. The Tooling API reads it without a wrapper jar, so tests don't call
  `useGradleVersion`.
- **No sources unless a test needs them:** resolution doesn't compile. S05's bytecode fixtures will need classes.
- **One Gradle run per test class** where possible: extract once into a shared `lazy` value. A run costs seconds.
- **Timeout:** 3 minutes per test class; the first run may download the distribution.
- **`useJUnitPlatform()` must stay in `build.gradle.kts`:** without it Gradle looks for JUnit 4 tests, finds none, and
  the build passes with 0 tests run. Check the count in `build/test-results/test/*.xml` (`tests="…"`) after changing
  the test setup.
- **Renderers are tested without Gradle:** build a `ProjectInfo` by hand and compare the text
  (`TreeRendererTest`). Only the extractor needs a fixture.

## dep-tree

```mermaid
flowchart LR
    app[":app"] --> alpha["alpha:1.0"] --> beta["beta:1.0"] --> gamma["gamma:1.0"]
    app --> lib[":lib"] --> gamma
```

| Covers | How |
| --- | --- |
| Full transitive depth | `:app` → alpha → beta → gamma: three levels below the declared dependency |
| Project edges | `:app` → `project(':lib')` → gamma |
| A component reached by two paths, recorded once | gamma, through beta and through `:lib` (in `runtimeClasspath`) |
| Configuration filter | `--configurations compileClasspath` returns only that configuration; an unknown name returns no graphs and no failures |
| Root name from Gradle | `rootProject.name = "dep-tree"` |
| Both script languages (R003) | `:app` has `build.gradle.kts` (Kotlin DSL), `:lib` has `build.gradle` (Groovy DSL) |

**Expected `:app` `runtimeClasspath`:** direct `[alpha, :lib]`; edges alpha → `[beta]`, beta → `[gamma]`,
gamma → `[]`, `:lib` → `[gamma]`; all = `{alpha, beta, gamma, :lib}`.

Tests: `src/test/kotlin/me/blzr/gda/extractor/DependencyExtractorTest.kt`.
