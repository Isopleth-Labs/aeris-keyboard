# Aeris Repository Branch Protection Governance & Policy

**Repository:** `amitkumar-bit/aeris-keyboard`  
**Current Visibility:** `PRIVATE`  
**Current Account Plan:** `GitHub Free`  
**Authority:** Technical & Release Engineering Policy  

---

## 1. Current State & Platform Protection Audit

On **GitHub Free**, branch protection rules and repository rulesets for **private repositories** are strictly unavailable from GitHub (HTTP 403: *"Upgrade to GitHub Pro or make this repository public to enable this feature"*).

```text
MAIN_BRANCH_PROTECTION          = OFF
MAIN_RULESET                    = UNAVAILABLE_ON_CURRENT_PLAN

DIRECT_PUSH_PROTECTION          = NOT_ENFORCED
FORCE_PUSH_PROTECTION           = NOT_ENFORCED_BY_GITHUB
BRANCH_DELETION_PROTECTION      = NOT_ENFORCED_BY_GITHUB

SQUASH_MERGE_ONLY               = ENABLED
CI_CHECK_AVAILABLE              = Build & Verify Core Engines

BRANCH_PROTECTION_BLOCKED_BY_PLAN = YES
```

> [!WARNING]
> **Architectural Invariant:** The repository merge strategy (`allow_squash_merge=true`, `allow_merge_commit=false`, `allow_rebase_merge=false`) enforces linear squash history on pull requests, but **it is NOT branch protection**. GitHub does not enforce direct push blocks or force-push rejection on `main` at the API/platform level under the Free plan.

---

## 2. Current Free-Plan Fallback Discipline

Until GitHub Pro is acquired or repository release policy changes:

1. **Zero Direct Pushes:** Never push directly to `main` during normal feature or fix development.
2. **Feature Branching:** All work must originate on dedicated topic/feature branches.
3. **Pull Request Workflow:** Open pull requests targeting `main`.
4. **CI Verification:** Require `Build & Verify Core Engines` to pass 100% green before manually merging any PR.
5. **Squash-Merge Only:** Merge exclusively via squash commits; keep commit messages descriptive and human-readable.
6. **No Force Pushes:** Never execute `git push --force` or `git push --force-with-lease` against `main`.
7. **Encrypted Disaster Recovery Backup:** Maintain encrypted off-platform disaster-recovery backups of repository history and authority artifacts.
8. **Manual Production Release:** Keep production deployment and store artifact publishing triggers strictly manual (`workflow_dispatch`).

---

## 3. Policy If GitHub Pro Becomes Available

When the GitHub account is upgraded to GitHub Pro, immediately configure branch protection on `main` with the following parameters:

| Setting | Configuration | Rationale |
| :--- | :--- | :--- |
| **Branch Pattern** | `main` | Primary release authority |
| **Require a pull request before merging** | **ON** | Prohibits direct pushes to main |
| **Required Approvals** | **0** | Solo maintainer repository |
| **Require status checks to pass before merging** | **ON** | Prevents broken builds from reaching main |
| **Required Status Check Name** | `Build & Verify Core Engines` | Exact registered CI check |
| **Require branches to be up to date before merging** | **ON** | Prevents stale baseline merges |
| **Require conversation resolution** | **ON** | Ensures all review items are addressed |
| **Require linear history** | **ON** | Prevents merge bubbles |
| **Allow force pushes** | **OFF** | Prevents rewriting history |
| **Allow deletions** | **OFF** | Prevents accidental deletion of main |
| **Do not allow bypassing the above settings** | **ON** | Enforces rules even on repository administrator |
| **Require signed commits** | **OFF** | Deferred until commit signing keys are configured |

---

## 4. Dependabot Governance & Triage Policy

Do **NOT** bulk-merge open Dependabot PRs. Every dependency update must be individually classified and vetted:

### Classification Categories
- `PATCH`: Non-breaking bug fix or patch release within current minor version.
- `MINOR`: Backward-compatible feature addition.
- `MAJOR`: Potential breaking change or architecture shift.
- `BUILD_TOOLCHAIN`: Android Gradle Plugin, Kotlin compiler, Gradle, or native build tools.
- `GITHUB_ACTION`: CI/CD workflow action update.

### Verification Matrix for Major & Build-Toolchain Updates
Before merging any `MAJOR` or `BUILD_TOOLCHAIN` dependency PR:
1. Run full CI test suite (`./gradlew test`).
2. Run release build assembly (`./gradlew assembleBaseAppRelease` / `:app:bundleBaseAppRelease`).
3. Run physical Android device smoke test.
4. Review upstream changelogs for breaking changes or runtime regressions.
5. Merge strictly one at a time via Squash Merge.
6. Close or supersede stale Dependabot PRs after manually pinning versions with commit SHAs where applicable.

### Current Open Dependabot Triage
| PR # | Dependency | Classification | Status / Action |
| :---: | :--- | :--- | :--- |
| **#19** | `agp: 8.8.0 -> 9.4.1` | `MAJOR`, `BUILD_TOOLCHAIN` | **HOLD**: Requires Gradle 9 / JDK compatibility audit |
| **#17** | `actions/checkout: 4.2.2 -> 7.0.1` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#12** | `actions/setup-java: 4.5.0 -> 6.0.1` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#18** | `action-gh-release: 2.0.8 -> 3.0.3` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#20** | `actions/upload-artifact: 4.4.3 -> 7.0.1` | `MAJOR`, `GITHUB_ACTION` | **SUPERSEDED**: Workflow pinned to immutable SHA |
| **#10** | `arrow: 18.1.0 -> 19.0.0` | `MAJOR` | **HOLD**: Audit parquet/IPC serialization impact |
| **#16** | `coroutines: 1.10.1 -> 1.11.0` | `MINOR` | Pending individual review & CI run |
| **#15** | `androidx.core:core-ktx: 1.15.0 -> 1.19.1` | `MINOR` | Pending individual review & CI run |
| **#14** | `androidx.test.ext:junit: 1.2.1 -> 1.3.0` | `MINOR` | Pending individual review & CI run |
| **#9** | `androidx.test.espresso:espresso-core: 3.6.1 -> 3.7.0` | `MINOR` | Pending individual review & CI run |
| **#8** | `androidx.test:runner: 1.6.2 -> 1.7.0` | `MINOR` | Pending individual review & CI run |
| **#13** | `org.json:json: 20240303 -> 20260814` | `MINOR` | Pending individual review & CI run |
| **#11** | `hadoop: 3.4.1 -> 3.5.0` | `MINOR` | Pending individual review & CI run |
| **#21** | `pytorch-jni: 2.7.1-0.36.0 -> 2.7.1-0.38.0` | `PATCH`, `BUILD_TOOLCHAIN` | Pending individual inference parity check |

---

## 5. Security Posture Declaration

```text
MAIN_BRANCH_PROTECTION_STATUS = BLOCKED_BY_CURRENT_GITHUB_PLAN
REPOSITORY_SECURITY_POSTURE   = PRIVATE_AND_SANITIZED_BUT_MAIN_NOT_PLATFORM_PROTECTED
NEXT_SECURITY_ACTION          = UPGRADE_TO_GITHUB_PRO_OR_KEEP_FREE_WITH_MANUAL_PR_DISCIPLINE
```
