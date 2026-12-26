# Specifications

| File | What it holds | Read it when |
| --- | --- | --- |
| [10-product/10-REQUIREMENTS.md](10-product/10-REQUIREMENTS.md) | Capabilities R001–R019, their status, the milestone roadmap | planning a slice; deciding whether something is in scope |
| [10-product/20-PLAN.md](10-product/20-PLAN.md) | The plan: signals done and next (git, CI, build, bytecode, schema, runtime), recommendation quality, capabilities, practice checks, deferred | choosing what to build next; adding a signal |
| [20-technical/10-ARCHITECTURE.md](20-technical/10-ARCHITECTURE.md) | Packages, the data model, how extraction works through the Tooling API, known pitfalls | changing the extractor, the model or the CLI |
| [20-technical/20-STRUCTURE-COST.md](20-technical/20-STRUCTURE-COST.md) | The structure optimizer: its general model, the cost (edge and interface terms), the optimizer, testing, open questions | working on structure optimization (R020) |
| [30-testing/10-FIXTURES.md](30-testing/10-FIXTURES.md) | Fixture builds, the `dep-tree` layout and its expected graph | writing a test or a new fixture |
| [40-workflows/10-RESEARCH-CYCLE.md](40-workflows/10-RESEARCH-CYCLE.md) | One research cycle on a target: configure, run, assess with an agent, tune, register, conclude | before a run on a target |
| [40-workflows/20-NEW-COST-TERM.md](40-workflows/20-NEW-COST-TERM.md) | The checklist for a new cost term or input: model, weight, Layout, adapter, docs, wiring, logs | before adding a term or an input |
| [40-workflows/30-FINDINGS.md](40-workflows/30-FINDINGS.md) | How a finding is named, written, marked ready and verified in a worktree | before writing or verifying a finding |
| [50-decisions/10-DECISIONS.md](50-decisions/10-DECISIONS.md) | Decisions D001+, each with its rationale and the rejected alternative | before reversing or "simplifying" a choice |
| [50-decisions/20-QUESTIONS.md](50-decisions/20-QUESTIONS.md) | Every question asked of the user, the answer, and the decision it led to | before asking something that may have been asked already |
| [60-research/20-DISAGREEMENTS.md](60-research/20-DISAGREEMENTS.md) | The assessment agents' Disagree verdicts by the knowledge the model lacked, each with its fix and the run confirming it | before a contribution; when a new disagreement looks familiar |
| [60-research/30-APPROACHES.md](60-research/30-APPROACHES.md) | Decomposition approaches and graph algorithms against gda's model: what each would fix, and what to build | before choosing the next term, generator or search change |
| [60-research/10-JOURNAL.md](60-research/10-JOURNAL.md) | Research journal: experiments on the cost model, their facts and conclusions, unchecked assumptions | choosing cost parameters; before claiming the model does something |
