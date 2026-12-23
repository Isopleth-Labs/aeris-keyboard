# Aeris Project Continuity — Next Executable Task

## 2026-12-23 | Protected PR queue

Check [PR #31](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31) first. Verify its latest head, review threads, CodeRabbit review, required Build & Verify Core Engines result and independent human approval under the active main rules. If it is still open, resolve findings and verify the exact revision on the physical A024 before merging through the protected PR. Never substitute an old approval or grant one on behalf of the owner.

Verify [lost readback](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#discussion_r5024241252) in a separate dispatch-only editor. Drop the read after committing `घर ` and confirm Done fires once with that exact text. Check refusal, repeated words and no-suggestions fields. Verify explicit Hindi preview, Space, two Backspaces, punctuation, editor action, Roman selection and stale callbacks. Use only a synthetic editor. Confirm the original APK and settings are preserved. Keep the automatic bilingual policy separate.

~~~powershell
gh pr view 31 --json state,headRefOid,reviewDecision,mergeStateStatus,statusCheckRollup
adb devices -l
.\gradlew.bat :touch-engine:test :gesture-engine:test :layout-engine:test :core-model:test :prediction-engine:test :ime:testBaseAppDebugUnitTest :app:assembleBaseAppDebug --max-workers=1 --console=plain --no-daemon
~~~

Only after #31 is merged, process issues #3, #2, #4, #5, #6 and #7 one at a time. Require issue-specific acceptance evidence before closure. Preserve frozen weights, offline privacy and all existing work. New feature development remains paused.

The [previous task log at the base revision](https://github.com/Isopleth-Labs/aeris-keyboard/blob/65b99a84a8c7a870fc78318ad93e75678fcb830d/docs/agent/NEXT_TASK.md) is retained as historical context.
