# Security audit — Osler

Status: **living document**. Companion to [`THREAT_MODEL.md`](THREAT_MODEL.md), which describes
what the app trusts; this file records what was wrong and how it was fixed.

## 1. Findings

| # | Finding | Risk | Fix |
|---|---|---|---|
| 1 | No threat model of trust boundaries / untrusted inputs | Unknown exposure of study data | [`THREAT_MODEL.md`](THREAT_MODEL.md) (§2–§4) |
| 2 | CI used floating action tags and broad token permissions | Supply-chain and data exposure through CI | Actions pinned to immutable SHAs; least-privilege token permissions; secret + dependency scans (commit `64daf45`) |
| 3 | Study data and settings could be lost on a crash mid-write | Data loss | All writes to DataStore now use `commit()` (commit `1362685`) |
| 4 | Merge restore overwrote device-local notes and highlights | Silent data loss | Merge unions answers, bookmarks and progress instead of overwriting (commit `dd844e2`) |
| 5 | Backups had no integrity check; a truncated file could restore garbage | Corruption / tampered restore | Versioned checksum (`fd8f58a`), pre-validation, and rollback on failure (commits `fd8f58a`, `987df7f`) |
| 6 | Unbounded zip entries could exhaust memory/disk (zip-bomb) | DoS | Extracted files are bounded by bytes actually read, not by the declared size (commit `ec6f6ef`) |
| 7 | Corrupt pack databases were replaced silently on install | Data loss / crash | Corrupt pack DBs are rejected before an install is replaced (commit `5fcedc1`) |
| 8 | Non-QBank packs ran `Questions`/`Subjects`/`Systems` queries and logged "no such table" as WARN | Log spam | Non-QBank packs skip those queries (PackCatalog); expected "no such table" is debug-only (PackRepository) |
| 9 | Gemini client had no model discovery, no offline/quota error mapping, and a fat prompt | Cost, confusing errors, prompt bloat | Models are fetched from Google with the key (Settings › AI → Model); token economy cut the prompt/context/history/answer caps; `UnknownHostException` maps to an offline message; quota errors (HTTP 429/403) are distinguishable (AiClient, AiChatScreen) |
| 10 | A dead key was stored without verification | Wasted quota / broken AI | Saving a key now runs a connection test first; a key that doesn't work is not stored (Settings › AI → Keys) |

## 2. Residual risks (unverified)

- Keystore-backed key storage could not be exercised in CI (needs a device/emulator).
- Google Gemini availability, model naming and rate limits are external and unverified.
- The dependency list has no committed lockfile; CI resolves the release runtime classpath
  with a temporary lock and scans with OSV-Scanner each build.

## 3. Dependency list (build-time supply chain)

Kotlin 2.0.21, AGP 8.7.3, Compose BOM 2025.01.00, core-ktx 1.15.0, activity-compose 1.9.3,
lifecycle 2.8.7, navigation-compose 2.8.5, datastore-preferences 1.1.1, coroutines 1.9.0,
kotlinx-serialization-json 1.7.3, coil-compose 2.7.0. Gradle wrapper 8.11.1.
Known issues: none recorded by OSV-Scanner at the time of the last scan.
