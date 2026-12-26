# Allowlist: moved to depbook

Since 2026-12-26 this project's approved dependencies, their decisions and trust analyses live in depbook:
`.depbook/decisions/` (what was approved, the range, why) and `.depbook/book/` (the facts: publisher, license,
advisories, what each pulls in). Query them with the [depbook skill](skills/depbook/SKILL.md):

```bash
python .claude/skills/depbook/depbook.py list
python .claude/skills/depbook/depbook.py check maven:org.ow2.asm:asm@9.10.1
```

The analyses as they were written here: `git log -p -- .claude/ALLOWLIST.md`.
