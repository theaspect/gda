# gda

A command-line analyzer for Gradle multi-module projects. Point it at a project and it extracts the resolved
dependency graph of every project and configuration, declared and transitive, through the Gradle Tooling API. It
changes no file of the analyzed project.

> **gda runs the analyzed project's build scripts** in a Gradle daemon, as any Gradle build does. Only analyze
> projects you trust.

## Status

| Command | Status |
| --- | --- |
| `gda analyze tree` | Each project's dependencies as one tree, every edge tagged with the configurations that hold it. |
| `gda analyze export` | Planned: JSON and Graphviz DOT. |
| `gda analyze recommend` | Planned: unused and undeclared dependencies, from bytecode analysis. |

## Requirements

JDK 21. The build downloads Gradle 9.9.2 through the wrapper, checked against its pinned SHA-256.

## Build and run

```bash
./gradlew test           # tests: run Gradle against the fixture builds in src/test/resources/fixtures
./gradlew installDist    # the runnable distribution in build/install/gda
build/install/gda/bin/gda analyze --project path/to/project tree
```

During development: `./gradlew run --args="analyze --project path/to/project tree"`.

## Usage

```
gda analyze [--project <dir>] [--configurations <a,b,...>] <tree|export|recommend>
```

- `--project`, `-p`: the root directory of the Gradle build to analyze (default: the current directory).
- `--configurations`: only these configurations, e.g. `compileClasspath,runtimeClasspath` (default: every resolvable
  one).
- `tree --color auto|always|never`: color the tree (default `auto`: an interactive terminal without `NO_COLOR`).

```
:app
+--- com.example:alpha:1.0  [compile, runtime, testCompile, testRuntime]
|    \--- com.example:beta:1.0  [compile, runtime, testCompile, testRuntime]
|         \--- com.example:gamma:1.0  [compile, runtime, testCompile, testRuntime]
\--- project :lib  [compile, runtime, testCompile, testRuntime]
     \--- com.example:gamma:1.0  [runtime, testRuntime]
```

`(*)` marks a subtree already printed above, `(cycle)` a dependency that leads back up the path.

## Documentation

Requirements, architecture and decisions: [.claude/specs](.claude/specs/CONTENTS.md).
