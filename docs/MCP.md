# gda as an MCP server

`gda mcp` serves gda's runs and reports as [Model Context Protocol](https://modelcontextprotocol.io) tools, so an
agent starts a run, follows it and reads its report through tool calls instead of a shell and file parsing (D118).
Transport: stdio, JSON-RPC 2.0, one message per line. Replies go to stdout; logs to stderr. No dependency beyond gda's
own.

## Register it

Build the distribution first (`./gradlew installDist`), then register the server with Claude Code:

```bash
claude mcp add gda -- <gda>/build/install/gda/bin/gda.bat mcp --allow <gda>/.claude/specs/60-research/runs
```

On Linux or macOS use `build/install/gda/bin/gda`. `--allow` is required and repeatable.

## Launch options

Three ways to run it (Q78), from the least to the most shared:

| Option | How | Trade-off |
| --- | --- | --- |
| (a) Registered by each user | `claude mcp add gda -- <gda>/build/install/gda/bin/gda.bat mcp --allow <runs dir>` (above). Stored in the user's own Claude Code settings. | Nothing private in the repository; each user registers it once, with their own run directories. The default. |
| (b) In the project's `.mcp.json` | A `gda` entry with the same command, committed, so Claude Code offers it in this repository by itself. | Shared, but the `--allow` path names a private run directory in a public repository; only with a placeholder or an environment variable. |
| (c) Tools that run no build | Jar analysis (`gda analyze jar`) and the survey as tools too: they read bytecode, sources and git, never a target's build, so they need no `--allow` for a build. | Not built yet: the plan's next step for the server. |

The owner's choice is open; (a) works today.

## Safety

Analyzing a project runs its build scripts in a Gradle daemon. Every path a tool takes (a configuration, a report,
a baseline) must resolve, after `..` and links, under an `--allow` directory; anything else is refused with the
reason. Allow only the run directories of targets you trust.

## Tools

| Tool | Arguments | What it does |
| --- | --- | --- |
| `gda_run` | `config`, `maxMoves`?, `report`?, `metrics`?, `baseline`? | Starts `gda analyze optimize` as a child JVM (this JVM's java and class path), output to `<report or config>.log`; returns a run id at once. A run takes minutes. |
| `gda_status` | `run` | Running, or exited with its code; the report path once a `Report:` line appeared; the last 15 log lines. |
| `gda_stop` | `run` | Stops the run and its child processes (a stray JVM would keep writing into the same log and report). |
| `gda_report` | `report`, `section`? | Without `section`, the report's `## ` sections with their line counts; with it, that section (heading match case-insensitive, a prefix allowed). |
| `gda_assessments` | `report` | What `gda analyze assessments <report>` does: records the assessed report's verdicts in `assessments.tsv` next to it. |

Runs live as long as the server: restarting it forgets their ids (their logs and reports stay).
