# Wave 1 -- Authentication (Spec 001)

> **⚠️ Superseded (2026-05-11)** by **R1 + R2** in `replan-2026-05-07.md` (zero-knowledge auth via Argon2id-derived `authKey`, master-key vault, biometric unlock). Kept as historical record only.

**Goal:** Users can register, login, logout, reset password. Sessions persist across restarts. Token rotation works transparently.
**Blocks:** Wave 2+ (all API calls require auth tokens)
**Steps:** 5 code + 1 review
**API Endpoints:** `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `POST /auth/refresh`, `POST /auth/password-reset/request`, `POST /auth/password-reset/confirm`

---

## Step 1.1 -- Auth Domain & API Service

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `auth/domain/`, `auth/data/` (API only, no persistence yet)

**Deliverables:**
- Acceptance checklist AC-001-xxx
- `AuthRepository` interface (login, register, logout, resetPassword, refreshToken)
- `SessionManager` interface (currentToken, isLoggedIn, clearSession)
- `AuthApiService` -- Ktor calls to 6 auth endpoints
- DTOs: `LoginRequest/Response`, `RegisterRequest/Response`, `TokenRefreshRequest/Response`, `PasswordResetRequest`
- Mappers: DTO -> domain models

---

## Step 1.2 -- Token Storage & Interceptor

**Agents:** shared-dev (expect + interceptor), android-dev (actual), ios-dev (actual)
**Scope:** `auth/data/` token layer + platform actuals
**Depends on:** Step 1.1, Step 0.3 (CryptoProvider)

**Deliverables:**
- `expect class SecureTokenStorage` -- save/read/clear access + refresh tokens
- Android `actual`: Android Keystore (AES-256-CBC encrypt/decrypt tokens, store ciphertext + IV in DataStore Preferences)
- iOS `actual`: Keychain Services (kSecClassGenericPassword)
- `TokenInterceptor` -- Ktor plugin that attaches Bearer token, handles 401 with Mutex-serialized refresh
- `SessionManagerImpl` -- wires token storage + interceptor
- `AuthRepositoryImpl` -- wires API service + session manager

**Key Risk:** Token rotation race condition. Concurrent 401 responses must serialize through a single Mutex-guarded refresh. Wrong ordering triggers account lockout.

**Architecture note:** The `kmp-token-management` skill shows a DataStore-based `SessionStorage` with Ktor's native `Auth { bearer {} }` plugin. The plan uses `expect/actual SecureTokenStorage` with encrypted storage + a custom `TokenInterceptor`. The plan's approach is required by spec 015 (tokens encrypted at rest). Use CryptoProvider from step 0.3 to encrypt token JSON before writing to DataStore. Ktor's native Auth plugin can still be used for the bearer flow — the custom part is the encrypted persistence, not the HTTP interception.

---

## Step 1.3 -- Auth UI: Login & Register

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `auth/presentation/login/`, `auth/presentation/register/`
**Depends on:** Step 1.1 (AuthRepository), Step 0.7 (design system)
**Parallel with:** Step 1.2

**Deliverables:**
- Design cache: `docs/design-cache/auth-login-register.md` with Figma screenshots
- `LoginState`, `LoginAction`, `LoginEvent`, `LoginViewModel`, `LoginScreen`
- `RegisterState`, `RegisterAction`, `RegisterEvent`, `RegisterViewModel`, `RegisterScreen`
- Form validation (email format, password min length, confirm match)
- Error handling (invalid credentials, network error, account exists)

---

## Step 1.4 -- Auth UI: Onboarding & Password Reset

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `auth/presentation/onboarding/`, `auth/presentation/passwordreset/`
**Depends on:** Step 1.3

**Deliverables:**
- Design cache: `docs/design-cache/auth-onboarding-reset.md`
- `OnboardingScreen` -- shown once per device install (DataStore flag, NOT server `onboardingCompleted` field)
- `ForgotPasswordScreen` -- email input -> request sent confirmation
- `ResetPasswordScreen` -- new password + confirm (deep link from email)
- Auth navigation graph: Onboarding -> Login <-> Register, Login -> ForgotPassword

---

## Step 1.5 -- Auth DI & Integration

**Agents:** shared-dev, presentation-dev
**Scope:** `auth/di/`, root App.kt wiring
**Depends on:** Steps 1.1-1.4

**Deliverables:**
- `authModule` Koin module (AuthApiService, AuthRepository, SessionManager, SecureTokenStorage, ViewModels)
- Wire `authModule` into root `appModule`
- Root navigation: if not logged in -> AuthGraph, else -> HomeGraph
- `SESSION_REVOKED` handling (SSE prep -- just logout + navigate for now)

---

## Step 1.R -- Wave 1 Review

**Agents:** code-reviewer, acceptance-verifier

**Checklist:**
- [ ] Token rotation: Mutex serialization, no double-refresh, no credential logging
- [ ] Onboarding flag: device-local DataStore, NOT server `onboardingCompleted`
- [ ] Session persistence: survives app restart
- [ ] Session inactivity expiry handled (server-configured period, currently 30 days per API docs; client handles 401 at any time)
- [ ] Data isolation: 404 returned (never 403) for other users' resources
- [ ] AC-001-xxx full pass/fail mapping
