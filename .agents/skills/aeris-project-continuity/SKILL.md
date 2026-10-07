---
name: aeris-project-continuity
description: Prevent project-state loss across session boundaries or conversation truncations by establishing repository ground truth as the sole authority.
---

# Aeris Project Continuity Skill

## Purpose & Prime Directive

Prevent project-state loss when long conversations are truncated, conversation prefixes are cleared, or a new agent session starts.

**Prime Directive:**
> **The repository — not the conversation transcript — is the sole authority for project state.**
> 1. If conversation history conflicts with repository continuity files (`docs/agent/*`), **repository continuity files win unconditionally**.
> 2. If a metric has multiple historical versions across old reports, **use only the currently designated canonical authority** identified in `docs/agent/CURRENT_STATE.md`.
> 3. Never trust ephemeral chat memory over committed disk state.
> 4. Do not alter product code while performing state recovery or continuity management.

---

## Required File Structure

All continuity state is grounded in four concise, markdown documents and automated helper scripts:

```text
docs/agent/
├── CURRENT_STATE.md           # Authoritative phase, gate statuses, hardware specs, active blockers
├── ARCHITECTURE_CONTRACTS.md  # Permanent system invariants and design hierarchy
├── DECISIONS.md               # Append-only material ADR ledger (concise, high-signal)
└── NEXT_TASK.md               # Immediate next action item and concrete unblock criteria

scripts/
├── load_aeris_context.ps1        # Automates Session Start state recovery
└── checkpoint_aeris_context.ps1  # Automates Session End checkpoint verification
```

---

## Session Start Protocol (Mandatory First Action)

Whenever starting a new session or encountering context truncation, the agent **MUST** execute the following sequence before proposing or executing code changes:

1. **Read All Four Continuity Documents**:
   - `docs/agent/CURRENT_STATE.md`
   - `docs/agent/ARCHITECTURE_CONTRACTS.md`
   - `docs/agent/DECISIONS.md`
   - `docs/agent/NEXT_TASK.md`
   *(Or run `powershell -ExecutionPolicy Bypass -File ./scripts/load_aeris_context.ps1`)*

2. **Inspect Git Working Tree Status**:
   - Run `git status -s` (or `git status`) to detect any modified, untracked, or unstaged work in progress.

3. **Inspect Latest 5 Commits**:
   - Run `git log -n 5 --oneline` to establish the exact commit lineage and base branch state.

4. **Inspect Latest Relevant Report**:
   - Check the newest report in `reports/` (e.g. `reports/keyboard_quality/` or phase-specific folder) to identify the latest verified empirical data.

5. **Synthesize & Print Continuity Summary**:
   - **Current Phase**: Name of active milestone, current execution step, and quality gate states.
   - **Frozen Components**: List permanently locked invariants (e.g. Editor Layout Precedence, Canvas renderer, Zero-Network boundary, Down-based touch ownership).
   - **Open Blockers**: External dependencies or required user approvals.
   - **Next Task**: Exact immediate objective loaded from `NEXT_TASK.md`.

6. **Emit Signal**:
   - Explicitly output:
   ```text
   STATE_RECOVERY_COMPLETE
   ```

---

## Session End Protocol (Mandatory Final Action)

Before concluding a session or handing off work to the user:

1. **Update `docs/agent/CURRENT_STATE.md`**:
   - Record updated milestone progress, changes in gate status (`PASS`, `FAIL_OPEN`, `PENDING_USER_CONFIRMATION`), and current blocker state.

2. **Append Material Decisions to `docs/agent/DECISIONS.md`**:
   - Record only material architectural or design choices (ADRs).
   - Format with date, decision code (`DEC-XXX`), brief context, resolution, and link to authoritative report.
   - **Never copy raw command histories, intermediate terminal outputs, or debug logs.**

3. **Replace `docs/agent/NEXT_TASK.md`**:
   - Completely replace the file with the fresh immediate next task, clear unblock conditions, and concrete verification commands.

4. **Record Authoritative Metrics Only**:
   - If tests or physical device benchmarks ran, record only canonical results (e.g. P95 latency, pass rates) into the appropriate reports and summarize in `CURRENT_STATE.md`.
   - Never dump full multi-page reports into context or continuity files. Keep docs concise.

5. **Inspect Working Tree & Checkpoint**:
   - Run `git status` to verify modified files.
   - Run `powershell -ExecutionPolicy Bypass -File ./scripts/checkpoint_aeris_context.ps1` to validate continuity docs.
   - Create a checkpoint commit when appropriate using semantic commit conventions.

---

## Invariant Guardrails & Anti-Patterns

| Anti-Pattern | Required Discipline |
| :--- | :--- |
| **Trusting chat claims of completed tasks** | Check `CURRENT_STATE.md` and `git status`. If it is not in the repo, it did not happen. |
| **Dumping full test/build logs into docs** | Record only single-line summaries: `EditorSpecificLayoutPrecedenceTest: 100% PASS (12/12)`. |
| **Bypassing frozen invariants** | Always re-check `ARCHITECTURE_CONTRACTS.md` before touching any layout, renderer, or touch code. |
| **Overwriting NEXT_TASK with vague steps** | Provide specific test suites, target device commands, or user verification criteria. |
| **Mutating product code during state recovery** | Recovery is strictly read-only. Never modify application sources during state loading. |
