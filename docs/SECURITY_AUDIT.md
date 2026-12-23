# Security audit (2026-12-23)

Status: partial hardening pass (ongoing). No local Android runtime/emulator in this workspace; CI build/test/lint was used for verification.

## Scope reviewed
- Doctordle offline asset DB (`app/src/main/assets/doctordle/doctordle.db`) + builder (`tools/doctordle/build_db.py`)
- Local durable stores: `SettingsStore` (DataStore prefs), `OslerDb` (SQLite), `AiChatStore` (SQLite), `StudyBackup`/`BackupCrypto`
- AI flows (Gemini consent/preflight/model/key handling)
- Note editor / image handling

## Findings / actions

| Area | Finding | Severity | Status |
|---|---|---|---|
| Backup export/restore | Backup must be encrypted by default and bounded. | High | Mitigated: AES-256-GCM `.zip` backup default; passphrase option; zip entry/size bounds and strict `BackupManifest` format/field/base64 validation; `payloadSha256`/`payloadBytes` verified on restore (legacy v1 without them still accepted); restore uses snapshot + rollback. |
| Backup contents | Secrets/consent should not leak. | High | Mitigated: AI key stored in Keystore-backed store (not AppSettings); debug logging/device-local flags kept device-local; backup contains study/AI chat/settings metadata as designed. |
| Untrusted import/content | Bundled/imported content must be bounded/validated. | High | Partial: Doctordle builder validates required fields/ids/UTF-8/HTML-script payloads/length caps and rebuilds FTS; runtime still needs full bounds audit for all import paths. |
| SQL/FTS | User/content input must not be string-interpolated into SQL. | High | Partial: FTS queries use parameterized `MATCH ?`; room for a focused review of all raw SQL. |
| AI network | Network calls must be explicit, consent-gated, HTTPS-only, bounded, no secret logging. | High | Partial: consent gate + preflight present; full network/key/logging audit still pending. |
| WebView/rendering | Rendered content must be sanitized/locked down. | Medium | Pending: full WebView/markdown/HTML sanitization audit. |
| Data loss/corruption | Writes/migrations must be atomic/idempotent. | High | Partial: OslerDb schema versioned; backup restore has rollback; QOTD/Doctordle dual-store migration still in progress. |
| Notes | Note editor corrupted text when images attached (user report). | Medium | Mitigated in code: editors keep plain text separate from image tokens during typing; needs device verification on new build. |

## How to verify
- CI: `./gradlew assembleDebug testDebugUnitTest lintDebug` (GitHub Actions Build & Release).
- Backup: export encrypted backup, restore on clean install, confirm QOTD/Doctordle/AI chats/settings restore; wrong passphrase fails; tampered checksum fails.
- Doctordle DB: `python3 tools/doctordle/build_db.py` rebuilds asset and emits manifest/report; confirm FTS counts present.
- AI: with consent off/network off, no request sent; with consent on, only explicit Ask sends.

## Open items
- Full repo hardening pass (Phase 4): atomicity/migrations edge tests, WebView/render sanitization, network/key/logging audit, supply-chain/backup-rules audit.
- Finish DB-as-sole-source migration for remaining durable Prefs/JSON stores.
