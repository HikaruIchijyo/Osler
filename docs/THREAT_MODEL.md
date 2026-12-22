# Threat model — Osler

Status: **living document**, written during the `hardening/2026-12-21` pass. Findings and their
fixes are tracked in [`SECURITY_AUDIT.md`](SECURITY_AUDIT.md). This file describes *what* the app
 trusts and where; the audit file records *what was wrong* and how it was fixed.

## 1. Scope and assumptions

Osler is an offline Android study app. It has no account, server or sync. The valuable asset is
**study data** kept only on the device: answers, notes (including inline JPEG images), highlights,
bookmarks, review schedules, exam plans, QOTD history and settings. The app must never lose or
corrupt that data.

Adversarial inputs are treated as **untrusted**:

- third-party `.zip` / `.osler` / `.oslerpack` packs opened from another app or picked from storage;
- SQLite databases, PDF/EPUB/HTML and images *inside* those packs;
- JSON backup files chosen by the user in Settings → Study data;
- share/view intents and `content://` / `file://` URIs handed to `MainActivity`;
- remote JSON from GitHub's releases API, and (only if the user opts in) replies from Google Gemini;
- text the user pastes or types into notes, search and the AI chat.

We assume the Android sandbox holds and that the user intentionally opens packs/backups. We do **not**
assume pack or backup contents are well-formed.

## 2. Trust boundaries

```
other apps / file picker ──intent/URI──▶ MainActivity (untrusted URI)
                                            │ offers URI to PendingImport
                                            ▼
.zip / .osler pack ──file──▶ ImportScreen → ModuleStore (zip decode, validate, install)
                                            │
                          SQLite pack DB ──▶ PackRepository / PackStore (queries)
                          PDF/EPUB/HTML ───▶ viewer / WebView (rendering)
                                            ▼
                                   app-private filesDir
                                            │
JSON backup ──file──▶ StudyBackup.restore ──▶ SettingsStore / StudyStore / ProgressStore
                                            │
study data ─────────▶ StudyBackup.export ───▶ user-chosen file (share sheet)
```

Trust boundary crossings are at: intent receipt, URI opening, zip decode, SQL query construction,
HTML rendering, JSON parse, network reply parse, and every write to `filesDir`/DataStore.

## 3. Component inventory (from `AndroidManifest.xml`)

| Component | Exported | Input | Notes |
|---|---|---|---|
| `MainActivity` (`.MainActivity`) | `true` | `MAIN`/`LAUNCHER`, `VIEW` (scheme `content`/`file`, zip MIMEs), `SEND`, `SEND_MULTIPLE` | Launcher + pack import hand-off. No custom/deep-link scheme. |
| `androidx.core.content.FileProvider` | `false` | internal callers only | `grantUriPermissions=true`; paths limited to `cache-path shared/logs/` — no root, no external storage. |

There are **no** Services, BroadcastReceivers or custom ContentProviders. No component other than
the launcher activity is exported. `allowBackup=false` (no OS backup of app data).
`networkSecurityConfig` forbids cleartext for all traffic. Release signing material is kept out of
the repository (`.gitignore` + CI secrets).

## 4. External input points

| Input | Parser / decoder | Storage | Consumer |
|---|---|---|---|
| Share/view intent URI | `MainActivity.readIntent` → `looksLikePackUri` | `PendingImport.uris` (RAM) | `ImportScreen` |
| Pack `.zip` | `ModuleStore` (zip stream) | `filesDir` pack dir + SQLite | `PackStore`, `PackRepository`, viewers |
| Pack `manifest.json` | `org.json` | pack metadata | Modules screen, import screen |
| Pack SQLite bank | `PackRepository` / `SQLiteDatabase` | read-only from pack dir | QBank, search, export |
| Pack SQLite lexicon | `LexiCalculatorRepository` | read-only from pack dir | Calculator screen |
| Library PDF/EPUB/HTML | viewer / `WebView` (ToolsScreens) | streamed from pack | Library reader |
| Backup JSON | `StudyBackup` (`org.json`) | DataStore / files | all study screens |
| Font files | `FontStore` | app-private files | theme |
| GitHub release JSON | `UpdateChecker` (`org.json`) | none (RAM) | About card |
| Gemini reply JSON | `AiClient` (`org.json`) | none (RAM) | AI chat |
| Pasted note image / text | `NoteImages` | inline token in note string | notes, backup |
| Search query / highlight selection | `SearchSeed`, `HighlightableText` | search history DataStore | search, reader |

## 5. Persistence layers

- **OslerDb (`osler.db`, versioned SQLite):** structured local domain data (Doctordle runs, QOTD history, achievements, achievement_progress, index_state, meta). Additive migrations only; no destructive downgrade. Included in encrypted backup/restore with snapshot+rollback.
- **Encrypted backup zip:** `.zip` with `manifest.json` + `payload.enc` (AES-256-GCM). Keystore-wrapped data key by default; PBKDF2(passphrase)+AES-GCM wrapped key for portability. Restore validates format/version and decrypts before applying; DB restore is transactional with rollback.

- **DataStore Preferences** (`osler_settings`, plus per-feature stores): settings, study notes,
  progress, highlights, bookmarks, search history, pack metadata.
- **App SQLite**: none for study data; pack databases are opened from imported packs.
- **Files**: imported pack directories under `filesDir`; imported content fonts; exported PDF/Anki/JSON
  via the user's file picker; shared log files under `cachePath/shared/logs/`.
- **Android Keystore**: the optional Gemini API key (`AiKeyStore`), AES-GCM wrapped in prefs.
- **RAM-only**: pending import URIs, AI chat history, quiz session caches. Anything needed to avoid
  data loss must not live only here.

## 6. Reflection / WebView / dynamic code / network

- **Reflection**: none in app code; serialization uses kotlinx.serialization (static codegen).
- **WebView**: used in `ui/screens/ToolsScreens.kt` to display Lexi-style calculator content. This is a
  rendering surface for pack content and is reviewed in the audit.
- **Runtime exec / `dex.loadClass` / dynamic code**: none.
- **Network**: `INTERNET` permission is present. Two call sites: `UpdateChecker` (GitHub releases,
  read-only) and `AiClient` (Google Gemini, only when the user opts in and supplies a key). No
  analytics, ads, telemetry or third-party SDKs touch study data. Cleartext is disabled globally.

## 7. Dependencies (build-time supply chain)

Kotlin 2.0.21, AGP 8.7.3, Compose BOM 2025.01.00, core-ktx 1.15.0, activity-compose 1.9.3,
lifecycle 2.8.7, navigation-compose 2.8.5, datastore-preferences 1.1.1, coroutines 1.9.0,
kotlinx-serialization-json 1.7.3, coil-compose 2.7.0. Gradle wrapper 8.11.1
(`services.gradle.org`, `validateDistributionUrl=true`, wrapper jar SHA256 verified in CI). The repo
has no committed dependency lockfile or `verification-metadata.xml`; CI resolves the release runtime
classpath with a temporary lock on every build and scans it with OSV-Scanner. GitHub Actions are
pinned to immutable commit SHAs and the workflow uses least-privilege token permissions. Residual
supply-chain risks are tracked in the audit.

## 8. Findings index

See [`SECURITY_AUDIT.md`](SECURITY_AUDIT.md) for the finding table, residual risks and the dependency
list with known issues. Anything that could not be verified statically is marked *unverified* there
rather than assumed safe.
