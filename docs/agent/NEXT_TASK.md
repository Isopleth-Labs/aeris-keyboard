# Aeris Project Continuity — Next Executable Task

## 2026-12-27 | PR 31 delayed acknowledgement verification

Main through acd747f includes #13, #34 and #35. Check #36 before final verification. Recheck the dependency graph and live alerts after integration. If main advances, refresh #31 and retain both handoffs and DEC-030 through DEC-034. Re-run the 629 scoped cases and the A024 dispatch suite, including delayed acknowledgement of letters and Backspace and a retained AUTO span. Verify the recovery notice and no stale suggestion insertion. Require fresh review, CI, conversation resolution and independent approval before protected merge. Keep the issue backlog paused.

The earlier queue below is historical.

## 2026-12-23 | Protected PR queue

Check [PR #31](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31) first. Verify its latest head, review threads, CodeRabbit review, required Build & Verify Core Engines result and independent human approval under the active main rules. If it is still open, resolve findings and verify the exact revision on the physical A024 before merging through the protected PR. Never substitute an old approval or grant one on behalf of the owner.

For [review 6484691079](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#pullrequestreview-6484691079), verify a Roman choice after span removal, a short suffix with a complete independent snapshot, deferred edits on restart and a move onto a pre-existing separator before the position read. Include the ordering in which Done arrives before the selection callback. Do not interpret a skipped full review as approval.

For [review 6483811143](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#pullrequestreview-6483811143), check offset 300, capped reads of repeated words, a matching suffix after a caret move, snapshot-only readback, a same-connection restart and explicit tool retries. Keep Done blocked if no trustworthy confirmation exists. Record which Android APIs were simulated on A024. Respect the included CodeRabbit allowance and wait for an independent approval of the final push.

Verify [lost readback](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#discussion_r5024241252) in a separate dispatch-only editor. Drop the read after committing `घर ` and confirm Done fires once with that exact text. Check refusal, repeated words and no-suggestions fields. Verify explicit Hindi preview, Space, two Backspaces, punctuation, editor action, Roman selection and stale callbacks. Use only a synthetic editor. Confirm the original APK and settings are preserved. Keep the automatic bilingual policy separate.

~~~powershell
gh pr view 31 --json state,headRefOid,reviewDecision,mergeStateStatus,statusCheckRollup
adb devices -l
.\gradlew.bat :touch-engine:test :gesture-engine:test :layout-engine:test :core-model:test :prediction-engine:test :ime:testBaseAppDebugUnitTest :app:assembleBaseAppDebug --max-workers=1 --console=plain --no-daemon
~~~

Only after #31 is merged, process issues #3, #2, #4, #5, #6 and #7 one at a time. Require issue-specific acceptance evidence before closure. Preserve frozen weights, offline privacy and all existing work. New feature development remains paused.

The [previous task log at the base revision](https://github.com/Isopleth-Labs/aeris-keyboard/blob/65b99a84a8c7a870fc78318ad93e75678fcb830d/docs/agent/NEXT_TASK.md) is retained as historical context.

## 2026-12-27 | Complete protected security review

Check required CI, all four CodeQL languages, CodeRabbit and independent approval for the host dependency branch, PR #34 and test JSON PR #13. Preserve PR #31. Refresh the resolved graphs and Dependabot after integration. Track the Kotlin compiler upgrade separately with D8, R8 and Compose compatibility. Do not deploy a release for this review.
