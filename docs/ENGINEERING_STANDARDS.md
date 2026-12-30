# KAMOU VISION — Engineering Standards

**Version:** 1.0  
**Date:** 2026-12-24  
**Scope:** Android client, Python/FastAPI backend, public API, data collection, CI/CD and future modules.

This is the project's engineering baseline. It exists to prevent recurring defects, preserve working behavior and make every delivery verifiable. Recheck official guidance whenever platform behavior, dependencies, security controls or release processes change.

## 1. Non-negotiable principles

1. Understand before changing: inspect affected code, callers, tests, data contracts and workflows.
2. Keep one source of truth for each business rule, parser, cache and status transition.
3. Separate UI, business rules, data access and platform integrations.
4. Fail safely: missing, invalid, stale or unverified information must not become a confirmed fact.
5. Preserve useful local data when a network request fails.
6. Keep provenance, timestamps, schema versions and audit information.
7. Make small, reviewable changes and add regression tests with bug fixes.
8. Claim completion only when implementation and relevant verification are evidenced.

## 2. Architecture

### Required boundaries

- **Presentation:** screens, rendering, navigation, accessibility and UI state. No direct network, database or file operations in reusable UI components.
- **Domain:** pure business rules and use cases when logic is reused or complex; no Android framework dependencies.
- **Data:** repositories, data sources, network clients, local persistence, mapping and conflict resolution.
- **Platform:** WorkManager, GPS/permissions, notifications, file picker, secure storage and Android system integrations.

Repositories are the entry point for application data. Screens and background workers must not maintain competing parsers or caches.

### Android migration rule

The current Android client uses Kotlin Views and a large Activity. Do not perform a wholesale Compose rewrite. Preserve the functioning app and extract responsibilities incrementally:

1. Keep models and repository contracts independent of the Activity.
2. Move screen state and asynchronous orchestration into lifecycle-aware state holders/ViewModels where appropriate.
3. Keep Activity, Context, Resources and Views out of ViewModels and domain logic.
4. Use structured concurrency and lifecycle-aware observation for new asynchronous Kotlin code.
5. Extract screen rendering/navigation into focused components after tests cover existing behavior.
6. Consider Compose only for a defined screen or an explicitly approved migration with a tested coexistence plan.

Do not add libraries or dependency-injection frameworks without checking compatibility, maintenance status, dependency impact and migration cost.

### State and concurrency

- Represent loading, content, empty, error and offline states explicitly.
- Prefer immutable state and unidirectional data flow.
- Use Kotlin coroutines/Flow for new asynchronous Kotlin code; WorkManager for deferrable, constraint-based background work.
- Never perform network or disk I/O on the main thread.
- Avoid unmanaged raw threads in new code; migrate existing code only with cancellation and behavior tests.
- Prevent older concurrent responses from overwriting newer data; make repeatable work idempotent where possible.

## 3. Data and offline-first behavior

- Every network-backed repository needs a local and a network data source.
- The local source is the UI read source of truth. Show cached content promptly, refresh in the background and indicate whether content is current, cached, stale or unavailable.
- A failed request or malformed response must not erase valid cached data.
- Validate schema versions, required fields, unique IDs, timestamps and HTTPS links at system boundaries.
- Test missing fields, JSON null, empty strings and literal "null" explicitly.
- Use timezone-aware ISO 8601 timestamps and deterministic behavior for missing/invalid dates.
- Preserve source name, source URL, publication date, collection date and review status.
- Never infer that an employer accepts candidates from Senegal, recruits outside the EU or supports a visa without evidence specific to that claim.
- Persisted-format changes require backward-compatible migrations and regression tests.

## 4. Security and privacy

Use the OWASP MASVS control groups as the mobile security baseline.

- HTTPS only for application endpoints and external opportunity/source links; reject unsafe schemes and malformed URLs.
- Never commit API keys, passwords, private signing material or personal secrets; never print them in logs.
- Keep tokens out of plain SharedPreferences and logs. Prefer short-lived in-memory use or Android Keystore-backed protection when persistence is required.
- Request permissions only when needed, explain their purpose and provide a manual alternative where possible.
- Minimize personal data. Keep profile and application data local unless a disclosed feature requires transmission.
- Define and test backup/export, deletion and retention behavior.
- Sanitize external content; never execute downloaded content.
- Validate imported files, size limits and schema before changing user data; write atomically.
- Review exported components, cleartext traffic, deep links, intents and WebView use before release.

## 5. UX and accessibility

- Preserve the approved identity: deep blue, white and gold; no green or bright yellow; icons and controls must contrast with their backgrounds.
- Keep typography, spacing, icon scale, card hierarchy and navigation consistent.
- Support small phones, large font/display scaling, screen readers and relevant orientation/window changes.
- Use accessible labels and touch targets; do not communicate status by color alone.
- Every asynchronous action must show progress and a useful success/failure state.
- Empty states explain what is missing and provide a next action. Do not expose server/debug diagnostics in user-facing screens.
- Keep critical actions visible; avoid duplicate menu entries and clipped bottom navigation.
- Test long French strings, long titles and missing optional values.

## 6. Testing strategy

Every bug fix adds or updates a regression test that fails before the fix when practical.

1. **Unit:** parsing, normalization, validation, ranking, filters, dates and business rules.
2. **Repository/data:** cache, fallback, stale responses, malformed payloads and offline behavior.
3. **Backend/API:** schema, validation, authorization where relevant, errors and provenance.
4. **UI/instrumented:** navigation, primary journeys, permissions, accessibility labels and persistence.
5. **Emulator smoke:** install, launch, core navigation, background worker and no crash/ANR.
6. **Release:** package ID, version, SDK levels, signing certificate, artifact integrity and upgrade compatibility.

Regression scenarios must include: offline/slow/timeout/server errors; empty and malformed feeds; duplicate IDs; missing/null fields; invalid URLs and schema versions; stale concurrent responses; process recreation; permission granted/denied/revoked; small screens and large text; saved user data across updates; invalid/interrupted/oversized imports.

## 7. CI/CD and release gates

Keep the following checks independent and visible:
- Python/backend tests.
- Android unit tests.
- Debug APK compilation.
- Public API contract validation.
- Android emulator smoke test.
- Release signing check and signed release build only when all signing secrets are configured.

A debug APK is not a signed production release. An emulator pass is not proof of installation on a user's physical phone.

Before sharing an APK, verify the exact downloaded artifact: ZIP/APK integrity, application ID, version code/name, signing certificate and debug/release status, installation/launch on emulator, SHA-256 and current artifact URL/expiry. Never reuse an old sandbox path or claim an artifact was installed or inspected without doing so.

## 8. Mandatory development workflow

1. Inspect branch, commit, working tree, open PRs and CI.
2. Read relevant source, callers, tests, contracts and existing decisions.
3. Check current official documentation when platform, dependency or security behavior is involved.
4. Define expected behavior and failure cases.
5. Make the smallest coherent change on a dedicated branch; preserve existing work.
6. Add regression tests with the change.
7. Run focused tests, full relevant tests and build.
8. Inspect diff for unintended changes, secrets, debug output, accessibility and compatibility regressions.
9. Read back committed files and verify commit, PR and CI.
10. Report exactly what changed, what passed and what remains unverified.

No force-push, reset, deletion, merge, deployment, external contact or production-data change without explicit authorization.

## 9. Initial audit — 2026-12-24

Inspected baseline commit: `f13bed7441cdb329cc3b8a45f0a983a2ea311e9e`.

- Android is native Kotlin Views; application ID: `com.kamouvision.app`.
- `OpportunityRepository` centralizes parsing, cache and fallback and must remain the authoritative boundary.
- WorkManager provides constrained background synchronization.
- Unit tests cover API validation, local backup, Senegal coverage and opportunity parsing/filtering.
- `MainActivity.kt` is a large concentration of screen construction, navigation and actions; it is the primary incremental maintainability target.
- CI already runs backend tests, Android unit tests, debug compilation, API validation and emulator smoke tests.
- PR #40 is a draft and must not be merged automatically.
- Release signing secrets were not configured in the inspected workflow context; debug and release APKs must remain clearly distinguished.

This is a dated snapshot, not a claim that all features or external sources are production-ready.

## 10. Official references

- [Android app architecture](https://developer.android.com/topic/architecture)
- [Android architecture recommendations](https://developer.android.com/topic/architecture/recommendations)
- [Android Views architecture recommendations](https://developer.android.com/topic/architecture/views/recommendations-views)
- [Android data layer](https://developer.android.com/topic/architecture/data-layer)
- [Android offline-first](https://developer.android.com/topic/architecture/data-layer/offline-first)
- [Android testing fundamentals](https://developer.android.com/training/testing/fundamentals)
- [OWASP MASVS](https://mas.owasp.org/MASVS/)
