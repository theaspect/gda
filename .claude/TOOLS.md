# Tools

Which tool answers which question. Missing one when it would clearly help? Say so once and carry on with the next
best tool: never install without asking (CLAUDE.md §Dependencies).

| Question | Tool | Not for |
| --- | --- | --- |
| Where does X live / how does Y work? (location unknown) | jbcontext | exhaustive lists: it ranks, it can miss |
| Every occurrence of a name or literal | Grep tool (ripgrep, built in) | multi-line call shapes |
| Who really calls / overrides this symbol; safe refactor | idea MCP | — |
| Does the extractor work end to end? | `./gradlew test`; `./gradlew run --args="analyze -p <fixture> tree"` | untrusted projects (CLAUDE.md §Safety) |
| What does Gradle itself resolve for a fixture? | `./gradlew -p src/test/resources/fixtures/<name> :app:dependencies` | — |
| Which public API does a library jar really have? | `javap -cp <jar from ~/.gradle/caches> <class>` | guessing from memory or from docs of another version |
| Known advisories for a package version | OSV: `POST https://api.osv.dev/v1/querybatch` | Dependabot's alerts alone |
| Release dates and versions of a Maven package | `maven-metadata.xml` and the POM's `Last-Modified` on repo1.maven.org (repo.gradle.org for the Tooling API) | search.maven.org: its index lags by months |

## OSV: advisories for a version

```bash
curl -s -X POST https://api.osv.dev/v1/querybatch -d '{"queries":[
  {"package":{"ecosystem":"Maven","name":"org.gradle:gradle-tooling-api"},"version":"9.9.4"}]}'
```

`{}` per query means no known advisories. For a hit, read it (`GET https://api.osv.dev/v1/vulns/<id>`) and recommend
raising, excluding or accepting it.

## javap: a library's real API

Clikt 5's API differs from older docs (extension functions, no `Context.obj`). Read the jar Gradle resolved:

```bash
J=$(find ~/.gradle/caches/modules-2/files-2.1/com.github.ajalt.clikt/clikt-core-jvm -name '*.jar' | grep -v sources | head -1)
javap -cp "$J" com.github.ajalt.clikt.core.Context
```

## Windows and Git Bash

- **Multi-line edits.** Write a Python script to the scratchpad with the Write tool and run it with `python -I`.
  Python inside a bash heredoc turns `\n` and `\t` into real newlines and tabs, and `perl -pi` mangles `\u`.
  Check escapes afterwards (`od -c`), or make small fixes with the Edit tool.
- **`installDist` while a run is going.** Windows locks the jars of a running run: wait for it to end.
- **Stopping a run.** Stop its Java process, not only the shell: a stray JVM keeps writing into the same log and
  report, and two runs mix (R043). Read the start-cost breakdown in the log before investigating a cost jump.
- **Git output formats.** `git log --format=@` is invalid; use `--format=tformat:…`. An email holds `@`, so mark
  commits with `%x01`. msys rewrites `refs/...:path` arguments; use a hash.
- **Test results.** Read `build/test-results/test/*.xml` for counts and failure messages; `./gradlew test -q` prints
  little.
