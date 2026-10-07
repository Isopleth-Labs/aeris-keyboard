# Aeris Account & Repository Migration Manifest

**Execution Date:** 2026-10-07  
**Project:** Aeris Keyboard (`com.aeris.keyboard`)  
**Target Organization / Owner:** `amitkumar-bit`  
**Repository Name:** `aeris-keyboard`  
**Repository Visibility:** `PRIVATE` (Strict requirement — never public)  
**Migration Branch:** `migration/account-handoff-2026-10`  

---

## 1. Commit & Checksum Authorities
 
| Entity | Identifier / Verification |
|---|---|
| **Base HEAD SHA** | `f7bf532203c875c5fd5e14fcd9c50d09cc3ed359` |
| **Local Git Bundle Path** | `backups/aeris-full-history.bundle` (Verified complete history) |
| **Local Git Bundle SHA256** | Stored in external sidecar `aeris-full-history.bundle.sha256` |
| **Master Handoff Spec File** | `docs/agent/AERIS_PROJECT_MASTER_HANDOFF_SPEC.md` |
| **Master Handoff Spec SHA256** | `0F30AF2A883201CB63C442EAFE6F8FE10395212177FAE7A48C866F5B6BF07DC7` |
| **External Migration Receipt** | `AERIS_FINAL_MIGRATION_RECEIPT.txt` (External authority receipt) |

---

## 2. Security & Sanitization Audit

- **Secret Scanner**: Custom AST & regex scanner (`scripts/security_audit.py`).
- **Scan Coverage**: 10 Git history commits, 1,133 working tree files, all staged changes.
- **API Keys / Bearer Tokens / Cloud Credentials**: `0` found across history and working tree.
- **Keystores / Signing Material (`.jks`, `.keystore`, `.p12`)**: `0` found.
- **Local Machine Paths**: `local.properties` untracked from Git index; 3,810 build cache files untracked.
- **Raw Telemetry / Text Dumps**: `0` raw typing logs tracked. Ephemeral screen dumps excluded via `.gitignore`.
- **Classification Ledger**: [docs/security/SECURITY_AUDIT.md](file:///docs/security/SECURITY_AUDIT.md).

---

## 3. Build & Test Verification

- **JDK Baseline**: OpenJDK 17+ / Gradle 8.14.5 wrapper.
- **Engine Unit Tests**:
  - `:touch-engine:test`: **PASS** (100%)
  - `:gesture-engine:test`: **PASS** (100%)
  - `:layout-engine:test`: **PASS** (100%)
  - `:core-model:test`: **PASS** (100%)
  - `:ime:testBaseAppDebugUnitTest`: **PASS** (100%)
  - `EditorSpecificLayoutPrecedenceTest`: **PASS** (100%)

---

## 4. Unresolved Blockers & Licenses

- **Samanantar Dataset License**: License status remains unresolved. Sourced training plans and raw corpora remain `DISTRIBUTION_BLOCKED` and excluded from remote Git.
- **AERX Lexicon Authority**: Verified canonical baseline: `186,304` unique headwords, `13,696` deduplicated variant rows, `711,390` Roman keys.
- **Apple Ground-Truth Data**: Physical iPhone 120Hz/ProMotion hardware measurement remains unavailable without physical device access.

---

## 5. Unresolved Technical Risks & Current Direction

- **Rollover Contamination & Multi-Pointer Ordering**: Two-thumb rollover coordination and pointer index swapping are isolated in memory, but rapid rollover ordering during high-speed typing requires physical feel verification.
- **Contact Visual Feedback**: One-frame white flash visual feedback was rejected (`VISUAL_OFF` active).
- **Current Direction**: `F2.15R5` — Zero-Cost Contact Feedback + Tentative Semantic Response.
- **Next Exact Engineering Action**: Implement lightweight visual contact state without invalidating entire keyboard surface Canvas, and run tactile feel validation on Nothing Phone 3.
