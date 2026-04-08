# ADR-002: Design System Uses Generic Role-Based Names

**Date:** 2026-04-08
**Status:** Accepted
**Specs:** N/A (developer tooling, but affects all UI features)

## Context

The design system skill was inherited from a "Chirp" chat app. All components used the `Chirp` prefix (ChirpButton, ChirpTextField, etc.) and included chat-specific examples (ChirpChatBubbleSent, TypingIndicator, ReadReceipt). Foldio is a file management app — no chat features.

## Decision

1. **Replace Chirp prefix with role-based generic names:** PrimaryButton, SecondaryButton, AppTextField, ConfirmationDialog, AppScaffold, etc.
2. **Delete chat-components.md** entirely (428 lines of irrelevant chat UI)
3. **Modernize text fields** to use `TextFieldState` pattern instead of `value`/`onValueChange`
4. **Genericize domain examples:** ChatDetailState → ItemDetailState, "Delete Chat" → "Delete Item"
5. **Add naming convention note:** "Adapt component names to your project's convention"

Applied across ALL 18 skills (not just design-system) — zero Chirp references remain.

## Alternatives Considered

- **Use `App` prefix everywhere:** Too generic, doesn't teach component roles
- **Use `Foldio` prefix:** Couples skill to this specific project, reduces reusability

## Consequences

- Components teach the pattern, not a specific app's naming
- Text fields follow modern Compose conventions (TextFieldState)
- Skills are reusable across projects
- Extended theme colors use semantic tokens (success, warning, info) instead of chat-specific (bubbleSent, bubbleReceived)
