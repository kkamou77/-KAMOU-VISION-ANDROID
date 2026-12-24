# KAMOU VISION — Engineering Standards

**Version:** 1.0  
**Date:** 2026-12-24  
**Applies to:** Android client, Python/FastAPI backend, public API, data collection, CI/CD and future KAMOU VISION modules.

This document is the project's engineering baseline. It is intended to prevent recurring defects, preserve working behavior and make every release verifiable. It is a living standard: update it when official platform guidance or the project's verified needs change.

## 1. Engineering principles

1. **Understand before changing.** Read the affected code, callers, tests, data contracts and workflow before editing. Never replace working code with a demo or rewrite a subsystem without evidence that the change is needed.
2. **One source of truth.** Each business rule and each data contract has one authoritative implementation. Do not duplicate parsing, validation, caching or status rules in the Activity, Worker and backend.
3. **Separation of concerns.** UI renders state; repositories coordinate data sources; domain logic expresses business rules; platform adapters handle Android, network, storage and location.
4. **Fail safely and explain clearly.** Invalid, missing, stale or unverified information must never be silently promoted to a confirmed fact. Errors must preserve recoverable data and provide an actionable user message.
5. **Offline resilience.** Core reading and locally saved user work must remain available without a network connection. A network failure must not erase a valid local state.
6. **Traceability.** Important data and decisions retain provenance, timestamps, schema/version information and enough evidence to reproduce a result.
7. **Incremental change.** Small, reviewable commits; tests added with bug fixes; no unrelated formatting or broad rewrites.
8. **Evidence before claims.** A feature is complete only when its behavior is implemented and the relevant tests pass. An APK is installable only after the exact artifact is downloaded, inspected and installation/launch checks pass.

## 2. Architecture standard

### 2.1 Required boundaries

- **Presentation/UI:** screens, view rendering, navigation, accessibility and UI state. No direct HTTP, database or file operations inside reusable UI components.
- **Domain:** pure business rules and use cases where logic is reused or sufficiently complex. Keep it independent of Android framework classes.
- **Data:** repositories, data-source interfaces, network clients, local persistence, mapping and conflict resolution.
- **Platform/infrastructure:** WorkManager, GPS/permissions, notifications, file picker, secure storage and system integrations.

Repositories are the boundary through which presentation obtains application data. Network and local data sources must not be accessed independently by multiple screens.

### 2.2 Android migration rule

KAMOU VISION currently uses Kotlin Android Views and a single large Activity. Do **not** perform a risky wholesale rewrite to Jetpack Compose. Keep the existing UI working while extracting responsibilities in small steps:

1. Establish and test models and repository contracts.
2. Move screen state and asynchronous orchestration out of the Activity into lifecycle-aware state holders/ViewModels where appropriate.
3. Keep Android Context, Activity, Views and Resources out of ViewModels and domain logic.
4. Use lifecycle-aware observation and structured concurrency; cancel work when its owner is no longer active.
5. Extract screen rendering and navigation into focused components after their behavior is covered by tests.
6. Consider Compose only for a defined new screen or a separately approved migration, with a measured benefit and a tested coexistence plan.

Do not add architecture libraries or dependency-injection frameworks merely for fashion. Verify compatibility, maintenance status, dependency impact and migration cost first.

### 2.3 State and concurrency

- Model screen state explicitly (loading, content, empty, error/offline) instead of relying on scattered mutable flags.
- Prefer immutable state snapshots and unidirectional data flow.
- Use Kotlin coroutines/Flow for new asynchronous Kotlin code; use WorkManager for deferrable, constraint-based background work.
- Never perform network or disk I/O on the main thread.
- Avoid unmanaged raw threads for new work. Existing code is migrated only when behavior and cancellation are covered by tests.
- Make concurrent refreshes safe: prevent older responses from overwriting newer data and make repeated work idempotent where possible.

## 3. Data, API and offline-first rules

- For network-backed repositories, maintain both a local data source and a network data source. The local source is the read source of truth for the UI.
- Render cached content promptly; refresh in the background; show whether data is current, cached, stale or unavailable.
- Do not delete valid cached data because a request failed, timed out or returned malformed content.
- Validate API schema versions, required fields, unique identifiers, timestamps and HTTPS links at the boundary.
- Treat JSON null, missing fields, empty strings and literal "null" as distinct input cases and normalize deliberately.
- Use explicit time-zone-aware timestamps (ISO 8601); define deterministic behavior for missing/invalid dates.
- Preserve provenance: source name, source URL, publication date, collection date and review status.
- Never infer that an employer accepts applications from Senegal, recruits outside the EU, or supports a visa unless evidence specific to that claim exists.
- Keep migrations backward-compatible. Never change persisted formats without migration and regression tests.

## 4. Security and privacy baseline

Use OWASP MASVS as the mobile security control catalogue and review the relevant controls at each release.

- HTTPS only for application endpoints and external opportunity/source links; reject unsafe schemes and malformed URLs.
- No API keys, passwords, private signing material or personal secrets in source control, logs, APK resources or test fixtures.
- Keep access tokens out of plain SharedPreferences and logs. Use short-lived in-memory storage where appropriate or Android Keystore-backed protection when persistence is required.
- Request permissions only when the user invokes the related feature; explain the purpose and provide a manual alternative where possible.
- Collect the minimum personal data required. Keep profile and application data local unless a clearly disclosed feature requires transmission.
- Make backup/export, deletion and retention behavior explicit and testable.
- Sanitize external content before displaying it; do not execute downloaded content.
- Validate exported/imported files, size limits, schema and atomic writes before changing user data.
- Review exported components, cleartext traffic, WebView use, deep links and intent handling before release.

## 5. User experience and accessibility

- Preserve the approved KAMOU VISION identity: deep blue, white and gold; no green or bright yellow; strong contrast between backgrounds, icons and controls.
- Use consistent typography, spacing, icon scale, card hierarchy and navigation across screens.
- Support small Android phones, large font/display scaling, portrait/landscape where relevant, keyboard navigation and screen readers.
- Provide accessible labels and touch targets; do not communicate status by color alone.
- Every asynchronous action must show progress, success or a useful failure state. Never leave a button apparently dead.
- Empty states must explain what is missing and provide a next action. Avoid exposing server/debug diagnostics in user-facing screens.
- Keep critical actions visible and avoid duplicate menu entries or clipped bottom navigation.
- Test real content lengths in French and other supported languages, including long titles and missing optional fields.

## 6. Quality and test strategy

Every bug fix must add or update a regression test that fails before the fix when practical.

### Required test layers

1. **Unit tests:** parsing, normalization, validation, ranking, filters, dates, state transitions and business rules.
2. **Repository/data tests:** cache behavior, fallback rules, stale response handling, malformed payloads and offline behavior.
3. **API/backend tests:** schema, validation, authorization where applicable, error responses and data provenance.
4. **UI/instrumented tests:** navigation, primary journeys, permissions, accessibility labels, dialogs and persistence.
5. **Emulator smoke tests:** install, launch, core navigation, background worker and absence of crash/ANR.
6. **Release checks:** package ID, version code/name, minimum/target SDK, signing certificate, artifact integrity and upgrade compatibility.

### Regression cases to keep in the suite

- No network, slow network, timeout, server error and malformed response.
- Empty feed, duplicate IDs, missing/null fields, invalid URLs and unsupported schema.
- Older feed arriving after a newer feed.
- App process recreation, rotation and returning from background.
- Permission granted, denied, revoked and unavailable device service.
- Small screens, large text, long French strings and no-data states.
- Existing local favorites, profile and application tracking surviving updates.
- Data export/import interrupted, invalid or over size limit.

## 7. CI/CD and release gates

The Android pipeline must keep these checks visible and independent:

- Python/backend test suite.
- Android unit tests.
- Debug APK compilation.
- Public API contract validation.
- Emulator smoke test.
- Release signing check and signed release build only when the required signing secrets are correctly configured.

A successful debug build is not a signed production release. A successful emulator test is not proof of installation on a user's physical phone.

Before sharing an APK, verify the exact artifact downloaded from the successful workflow:
- file exists and ZIP/APK integrity check succeeds;
- application ID and version code/name match the intended release;
- signing certificate and debug/release status are identified;
- emulator install and launch test passes for that exact artifact;
- SHA-256 is recorded;
- artifact link and expiry are real and current.

Never reuse an old sandbox path or claim that an artifact was extracted, installed or tested without performing that exact operation.

## 8. Mandatory change workflow

For each development task:

1. Read the current branch, commit, working tree, open pull requests and CI status.
2. Read the relevant source, callers, tests, API contracts and design decisions.
3. Check current official documentation and security guidance when platform behavior, dependencies or security are involved.
4. Write down the expected behavior and failure cases before implementation.
5. Make the smallest coherent change on a dedicated branch; preserve the user's existing work.
6. Add regression tests alongside the change.
7. Run focused tests first, then the complete relevant suite and build.
8. Inspect the diff for unintended changes, secrets, debug output, accessibility regressions and compatibility risks.
9. Read back the committed files and verify the commit/PR and CI result.
10. Report exactly what changed, what passed, what remains unverified and the next concrete step.

Never force-push, reset, delete, merge, deploy, send external messages or change production data without explicit authorization.

## 9. Initial KAMOU VISION technical audit

Baseline inspected on 2026-12-24 at commit `f13bed7441cdb329cc3b8a45f0a983a2ea311e9e`:

- Android client is native Kotlin with Android Views; package ID is `com.kamouvision.app`.
- `OpportunityRepository` already centralizes opportunity parsing, cache and fallback behavior; retain and strengthen this boundary.
- `SyncWorker` and WorkManager already provide constrained background synchronization.
- Unit tests exist for API validation, local backup, Senegal coverage and opportunity parsing/filtering.
- `MainActivity.kt` remains a large concentration of screen construction, navigation and action logic. This is a verified maintainability risk and the primary candidate for incremental extraction.
- The Android CI workflow already runs backend tests, Android unit tests, debug compilation, API validation and an Android emulator smoke test.
- PR #40 is open as a draft and contains the proposed 0.68.0 fixes. It must not be merged automatically.
- Release signing secrets are not configured in the inspected workflow context; debug and release APKs must not be confused.

This audit is a point-in-time snapshot, not a claim that every feature or external data source is production-ready.

## 10. Official references

- [Android app architecture guide](https://developer.android.com/topic/architecture)
- [Android architecture recommendations](https://developer.android.com/topic/architecture/recommendations)
- [Android Views architecture recommendations](https://developer.android.com/topic/architecture/views/recommendations-views)
- [Android data layer](https://developer.android.com/topic/architecture/data-layer)
- [Android offline-first architecture](https://developer.android.com/topic/architecture/data-layer/offline-first)
- [Android testing fundamentals](https://developer.android.com/training/testing/fundamentals)
- [OWASP Mobile Application Security Verification Standard (MASVS)](https://mas.owasp.org/MASVS/)

Official documentation must be rechecked when a dependency, Android SDK target, security control or release process changes.
