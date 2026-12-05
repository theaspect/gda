// Fixture for the extractor tests: two projects resolving from a local repo of Gradle Module Metadata (.module)
// files. Resolution reads metadata only, so the repo needs no jars.
//
//   :app  -> com.example:alpha:1.0 -> beta:1.0 -> gamma:1.0
//   :app  -> project(':lib')
//   :lib  -> com.example:gamma:1.0
//
// :app's build script is Kotlin DSL, :lib's Groovy DSL, so one run covers both.
rootProject.name = "dep-tree"
include(":app", ":lib")

dependencyResolutionManagement {
    repositories {
        maven(url = rootDir.resolve("local-repo")) {
            metadataSources { gradleMetadata() }
        }
    }
}
