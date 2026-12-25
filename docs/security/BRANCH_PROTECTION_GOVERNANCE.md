# Aeris Repository Branch Protection Governance & Policy

**Repository:** `Isopleth-Labs/aeris-keyboard` (formerly `amitkumar-bit/aeris-keyboard`)  
**Current Visibility:** `PRIVATE`  
**Current Account Plan:** `GitHub Free`  
**Authority:** Technical & Release Engineering Policy  

---

## 1. Current State & Platform Protection Audit

On **GitHub Free**, branch protection rules and repository rulesets for **private repositories** are strictly unavailable from GitHub (HTTP 403: *"Upgrade to GitHub Pro or make this repository public to enable this feature"*).

```ini
MAIN_BRANCH_PROTECTION_STATUS =
BLOCKED_BY_CURRENT_GITHUB_PLAN

SERVER_SIDE_DIRECT_PUSH_BLOCK =
NO

SERVER_SIDE_FORCE_PUSH_BLOCK =
NO

SERVER_SIDE_DELETE_BLOCK =
NO

PROCESS_POLICY_REQUIRES_PR =
YES

SQUASH_ONLY_MERGE =
YES

CI_REQUIRED_BY_PROCESS =
Build & Verify Core Engines

SECURITY_POSTURE =
PRIVATE_SANITIZED_WITH_PROCESS_CONTROLS_NOT_PLATFORM_ENFORCEMENT
```

> [!WARNING]
> **Architectural Invariant:** The repository merge strategy (`allow_squash_merge=true`, `allow_merge_commit=false`, `allow_rebase_merge=false`) enforces linear squash history on pull requests, but **it is NOT branch protection**. The merge strategy is purely a GitHub PR merge option; it does not block direct pushes to `main` or prevent force pushes at the server level.

---

## 2. Audit Trail & Direct Push Transparency

```ini
DIRECT_PUSH_TO_MAIN_OCCURRED = YES
DIRECT_PUSH_REASON = GOVERNANCE_BOOTSTRAP_BEFORE_PLATFORM_PROTECTION
FUTURE_DIRECT_PUSH_POLICY = PROHIBITED_BY_PROCESS
```

During the initial repository sanitization and governance bootstrap phase, direct commits were pushed to `main` to establish base manifests, `.gitattributes`, and initial governance documents. This empirical reality demonstrates exactly why **documentation alone is not platform enforcement**.

Moving forward, all operational changes must strictly obey the branch progression pipeline:

```text
feature/*
fix/*
docs/*
release/*
        ↓
Pull Request (PR)
        ↓
CI Green (Build & Verify Core Engines)
        ↓
Squash Merge
        ↓
main
```

---

## 3. Current Free-Plan Fallback Discipline

Until GitHub Pro is acquired or repository release policy changes:

1. **Zero Direct Pushes:** Never push directly to `main` during normal feature, fix, or documentation development.
2. **Feature Branching:** All work must originate on dedicated topic branches (`feature/*`, `fix/*`, `docs/*`, `release/*`).
3. **Pull Request Workflow:** Open pull requests targeting `main`.
4. **CI Verification:** Require `Build & Verify Core Engines` to pass 100% green before manually merging any PR.
5. **Squash-Merge Only:** Merge exclusively via squash commits; preserve human-readable squash titles and descriptions.
6. **No Force Pushes:** Never execute `git push --force` or `git push --force-with-lease` against `main`.
7. **Encrypted Disaster Recovery Backup:** Maintain encrypted off-platform disaster-recovery backups of repository history and authority artifacts.
8. **Manual Production Release:** Keep production deployment and store artifact publishing triggers strictly manual (`workflow_dispatch`).
9. **Documented Status:** Record `BRANCH_PROTECTION_BLOCKED_BY_PLAN = YES`.

---

## 4. Policy If GitHub Pro Becomes Available

When the GitHub account is upgraded to GitHub Pro, immediately convert these manual process controls into platform-enforced rules on `main`:

| Setting | Configuration | Rationale |
| :--- | :--- | :--- |
| **Branch Pattern** | `main` | Primary release authority |
| **Require a pull request before merging** | **ON** | Platform-level block against direct pushes |
| **Required Approvals** | **0** | Solo maintainer repository |
| **Require status checks before merging** | **ON** | Platform-level block against broken builds |
| **Required Status Check Name** | `Build & Verify Core Engines` | Exact registered CI check |
| **Require branches to be up to date before merging** | **ON** | Prevents stale baseline merges |
| **Require conversation resolution** | **ON** | Ensures all review items are addressed |
| **Require linear history** | **ON** | Enforces clean linear history |
| **Allow force pushes** | **OFF** | Platform-level block against history rewriting |
| **Allow deletions** | **OFF** | Platform-level block against branch deletion |
| **Do not allow bypassing the above settings** | **ON** | Enforces rules even on repository administrator |
| **Require signed commits** | **OFF** | Deferred until commit signing keys are configured |

---

## 5. Dependabot Governance & Triage Policy

Do **NOT** bulk-merge open Dependabot PRs. Every dependency update must be individually classified and vetted:

### Classification Categories
- `PATCH`: Non-breaking bug fix or patch release within current minor version.
- `MINOR`: Backward-compatible feature addition.
- `MAJOR`: Potential breaking change or architecture shift.
- `DATE_VERSION`: Versioned by release date (e.g., `YYYYMMDD`); semantic guarantees do not apply.
- `VENDOR_BUILD_REVISION`: Native engine or vendor build revision (e.g., PyTorch / DJL JNI).
- `BUILD_TOOLCHAIN`: Android Gradle Plugin, Kotlin compiler, Gradle, or native build tools.
- `GITHUB_ACTION`: CI/CD workflow action update.

### Verification Authority for Major & Build-Toolchain Updates
Before merging any `MAJOR` or `BUILD_TOOLCHAIN` dependency PR:

```text
REQUIRED_VALIDATION =
GitHub Actions: Build & Verify Core Engines

PLUS:
assembleBaseAppRelease
device smoke test
upstream changelog review
```

### Current Open Dependabot Triage
| PR # | Dependency | Classification | Policy / Action |
| :---: | :--- | :--- | :--- |
| **#19** | `agp: 8.8.0 -> 9.4.1` | `MAJOR`, `BUILD_TOOLCHAIN` | **HOLD**: Requires Gradle 9 / JDK compatibility audit |
| **#17** | `actions/checkout: 4.2.2 -> 7.0.1` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#12** | `actions/setup-java: 4.5.0 -> 6.0.1` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#18** | `action-gh-release: 2.0.8 -> 3.0.3` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#20** | `actions/upload-artifact: 4.4.3 -> 7.0.1` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#10** | `arrow: 18.1.0 -> 19.0.0` | `MAJOR` | **HOLD**: Audit parquet/IPC serialization impact |
| **#16** | `coroutines: 1.10.1 -> 1.11.0` | `MINOR` | Vetted individually with CI run |
| **#15** | `androidx.core:core-ktx: 1.15.0 -> 1.19.1` | `MINOR` | Vetted individually with CI run |
| **#14** | `androidx.test.ext:junit: 1.2.1 -> 1.3.0` | `MINOR` | Vetted individually with CI run |
| **#9** | `androidx.test.espresso:espresso-core: 3.6.1 -> 3.7.0` | `MINOR` | Vetted individually with CI run |
| **#8** | `androidx.test:runner: 1.6.2 -> 1.7.0` | `MINOR` | Vetted individually with CI run |
| **#13** | `org.json: 20240303 -> 20260814` | `DATE_VERSION` | `REVIEW_CHANGELOG_AND_COMPATIBILITY` |
| **#11** | `hadoop: 3.4.1 -> 3.5.0` | `MINOR` | Vetted individually with CI run |
| **#21** | `pytorch-jni: 2.7.1-0.36.0 -> 2.7.1-0.38.0` | `VENDOR_BUILD_REVISION` | `INFERENCE_SMOKE_TEST + ABI_COMPATIBILITY_CHECK` |

---

## 6. Authoritative Security Posture

```ini
MAIN_BRANCH_PROTECTION_STATUS =
BLOCKED_BY_CURRENT_GITHUB_PLAN

REPOSITORY_SECURITY_POSTURE =
PRIVATE_SANITIZED_WITH_PROCESS_CONTROLS_NOT_PLATFORM_ENFORCEMENT

NEXT_SECURITY_ACTION =
UPGRADE_TO_GITHUB_PRO_OR_KEEP_FREE_WITH_MANUAL_PR_DISCIPLINE
```
