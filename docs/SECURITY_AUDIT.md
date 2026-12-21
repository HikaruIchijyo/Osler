# Security audit — Osler

Status: **living document**. Companion to [`THREAT_MODEL.md`](THREAT_MODEL.md), which describes
what the app trusts; this file records what was wrong and how it was fixed.

## 1. Findings

| # | Finding | Severity | Location | Risk | Fix |
|---|---|---|---|---|---|
| 1 | No threat model of trust boundaries / untrusted inputs | Info | `docs/THREAT_MODEL.md` | Unknown exposure of study data | [`THREAT_MODEL.md`](THREAT_MODEL.md) (§2–§4) |
| 2 | CI used floating action tags and broad token permissions | High | `.github/workflows/` | Supply-chain and data exposure through CI | Pinned SHAs, least-privilege permissions, secret+dependency scans (`64daf45`) |
| 3 | Study data and settings could be lost on a crash mid-write | High | stores | Data loss | Critical writes use `commit()` (`1362685`) |
| 4 | Merge restore overwrote device-local notes and highlights | High | `StudyBackup`/stores | Silent data loss | Merge unions instead of overwriting (`dd844e2`) |
| 5 | Backups had no integrity check; truncated file could restore garbage | High | `StudyBackup` | Corruption / tampered restore | Versioned checksum + pre-validation + rollback (`fd8f58a`, `987df7f`) |
| 6 | Unbounded zip entries could exhaust memory/disk (zip-bomb) | High | `PackStore.importZip` | DoS | Bound bytes actually read, not declared size (`ec6f6ef`) |
| 7 | Corrupt pack DBs were replaced silently on install | High | `PackStore` | Data loss / crash | Reject corrupt DB before replacing install (`5fcedc1`) |
| 8 | Non-QBank packs ran QBank-only queries and logged "no such table" as WARN | Low | `PackCatalog`/`PackRepository` | Log spam | Skip QBank-only queries; demote expected missing table to debug |
| 9 | Gemini client had no model discovery, offline/quota mapping, or prompt budget | Medium | `AiClient`/AI screens | Cost/confusing errors/prompt bloat | Model fetch, token caps, offline/quota error mapping |
| 10 | A dead key was stored without verification | Medium | `SettingsScreen`/`AiClient` | Wasted quota / broken AI | Verify key against models endpoint before saving |
| 11 | Zip import accepted NUL/absolute/drive-letter entry names; no compression-ratio cap; manifest read unbounded | High | `app/src/main/java/com/osler/app/data/PackStore.kt` | Path confusion / zip-bomb / OOM | Reject unsafe names, cap ratio (200x) and manifest (2 MB) |
| 12 | Staged DB validation opened read-write and skipped integrity check; trusted WAL/SHM sidecars | High | `PackStore.validateStagedPack` | Corrupt/malicious DB could be accepted | Delete sidecars, open read-only, `PRAGMA quick_check(1)` |
| 13 | Abandoned import temp dirs not cleaned on startup | Low | `PackStore` | Disk fill / stale temp data | Cleanup stale `.incoming-*` / `.backup-tmp-*` on scan |
| 14 | SQL table/column identifiers interpolated from untrusted pack DB schema | Medium | `app/src/main/java/com/osler/app/data/PackRepository.kt` | SQL identifier breakout via crafted schema | Quote schema identifiers via `ident()` helper |
| 15 | java.time used without core library desugaring (minSdk 24) | Medium | `app/build.gradle.kts`, `ExamPlanScreen.kt` | Runtime crash on API 24-25 | Enable core library desugaring |
| 16 | 86 lint errors blocked CI (NewApi + ProduceStateDoesNotAssignValue) | Medium | multiple UI files | CI gate broken | Fix errors; keep lint report visible (abortOnError left non-blocking for pre-existing warning debt) |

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
