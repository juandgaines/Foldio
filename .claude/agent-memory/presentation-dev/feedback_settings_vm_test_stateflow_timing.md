---
name: settings-vm-test-stateflow-timing
description: SettingsViewModelTest has 3 pre-existing failures from reading vm.state.value immediately after a synchronous onAction (stateIn + StandardTestDispatcher hasn't propagated)
metadata:
  type: feedback
---

`SettingsViewModelTest` (commonTest, iOS-only runner) has 3 failures that are
PRE-EXISTING and unrelated to any device-storage / Unit 2 work:
`theme_select_writes_preference_and_closes_picker`,
`confirm_sign_out_calls_logout_and_emits_signed_out`,
`confirm_clear_cache_clears_and_refreshes_size`. Confirmed failing identically at
merge-base commit `5de7810a` (ran in a throwaway worktree).

**Why:** each reads `vm.state.value` immediately after a synchronous `onAction(...)`
with NO `advanceUntilIdle()` in between. But `vm.state` is a
`stateIn(WhileSubscribed)`-derived flow, separate from the internal `_state`
MutableStateFlow. Under `StandardTestDispatcher` the `stateIn` collector hasn't run
yet, so `vm.state.value` still shows the old value and the `assertTrue(...showDialog)`
fails. The action handler IS synchronous (`_state.update{}`), but the derived flow
lags one dispatch.

**How to apply:** Don't assume these failures are yours when touching this file —
verify against merge-base first. If asked to fix them, the minimal fix is an
`advanceUntilIdle()` (or `runCurrent()`) between the `onAction` and the assertion, OR
assert against the internal flow. Do NOT fold that fix into an unrelated feature PR —
it's a separate test-infra cleanup. See [[knative-backtick-paren-test-names]] for the
other gotcha in this same iOS-only test runner.
