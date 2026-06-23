# DEV-security-001: API key is shipped in the client binary

**Date:** 2026-06-23
**Spec:** 015-security-spec (§15.2 Behavioral Requirements, §15.3 Acceptance Checklist) + CLAUDE.md Cross-Cutting Requirements → Security
**Severity:** Major
**Timeline:** Future Consideration (accepted exception, owner sign-off)

## Spec Says

- §15.2: "Backend credentials — API keys, service tokens, and infrastructure secrets — must never be transmitted to or stored on the client app."
- §15.3 acceptance: "Inspecting any outgoing API request from the client shows only the user's session token — no API keys, service tokens, or infrastructure secrets are present."
- CLAUDE.md: "No credentials in client code."

## Implementation Does

The app holds an API key supplied at build time (Android `BuildConfig.API_KEY` sourced from `local.properties`; iOS `FoldioApiKey` from `Info.plist`) and attaches it as the `x-api-key` header on every outbound request, via the shared HTTP client's `defaultRequest` block in `HttpClientFactory.kt`. The matching server (`foldio-api`) rejects any request to a protected route that does not carry a valid key.

This means a backend credential is both stored in the client binary and transmitted on every request, which contradicts §15.2, fails the §15.3 acceptance check, and conflicts with the CLAUDE.md rule.

## Reason

The work was scoped to mirror the existing Tasky implementation, which ships the same key in `BuildConfig`. The owner has reviewed the conflict (raised by automated PR review on Foldio PR #358) and accepted it as a deliberate exception for now. The key is a coarse gate against casual, non-app traffic; the real user authentication remains the JWT session token, which is unaffected.

Known limitation, understood and accepted: a key embedded in an APK or IPA can be extracted from the binary, so it is not a strong secret and does not provide app attestation. It raises the bar for casual abuse only.

## Resolution Plan

Permanent for the current release as an accepted exception. If stronger app-to-backend trust is needed later, the intended replacement is platform attestation (Play Integrity on Android, App Attest on iOS) verified server-side, which removes the shared secret from the client entirely and brings the app back into line with §15.2 / §15.3. Until then this deviation stands as the record of the conflict and the decision.
