# Security audit (2026-12-23)

Status: partial hardening pass (ongoing). No local Android runtime/emulator in this workspace; CI build/test/lint was used for verification.

## Scope reviewed
- Doctordle offline asset DB (`app/src/main/assets/doctordle/doctordle.db`) + builder (`tools/doctordle/build_db.py`)
- Local durable stores: `SettingsStore` (DataStore prefs), `OslerDb` (SQLite), `AiChatStore` (SQLite), `StudyBackup`/`BackupCrypto`
- AI flows (Gemini consent/preflight/model/key handling)
- Note editor / image handling
- Unified module search index (`OslerDb.module_search`)

## Findings / actions

| Area | Finding | Severity | Status |
|---|---|---|---|
| Backup export/restore | Backup must be encrypted by default and bounded. | High | Mitigated: AES-256-GCM `.zip` backup default; passphrase option; zip entry/size bounds and strict `BackupManifest` format/field/base64 validation; `payloadSha256`/`payloadBytes` verified on restore (legacy v1 without them still accepted); restore uses snapshot + rollback. |
| Backup contents | Secrets/consent should not leak. | High | Mitigated: AI key stored in Keystore-backed store (not AppSettings); debug logging/device-local flags kept device-local; backup contains study/AI chat/settings metadata as designed. |
| Untrusted import/content | Bundled/imported content must be bounded/validated. | High | Partial: Doctordle builder validates required fields/ids/UTF-8/HTML-script payloads/length caps and rebuilds FTS; runtime still needs full bounds audit for all import paths. |
| SQL/FTS/search | User/content input must not be string-interpolated into SQL. | High | Partial: Doctordle FTS uses parameterized `MATCH ?`; module search uses parameterized LIKE args with bounded token count/limits and no string-concatenated user values. Focused review of all raw SQL still pending. |
| Module search index | Indexed content is derived from installed packs (untrusted input). | Medium | Mitigated: rows bounded per-pack (caps), text fields truncated, marker-based rebuild, delete removes rows; no raw SQL interpolation from content. |
| AI network | Network calls must be explicit, consent-gated, HTTPS-only, bounded, no secret logging. | High | Partial: consent gate + preflight present; full network/key/logging audit still pending. |
| WebView/rendering | Rendered content must be sanitized/locked down. | Medium | Pending: full WebView/markdown/HTML sanitization audit. |
| Data loss/corruption | Writes/migrations must be atomic/idempotent. | High | Partial: OslerDb schema versioned (v3 additive); backup restore has rollback; QOTD/Doctordle dual-store migration still in progress. |
| Notes | Note editor corrupted text when images attached (user report). | Medium | Mitigated in code: editors keep plain text separate from image tokens during typing; needs device verification on new build. |

## How to verify
- CI: `./gradlew assembleDebug testDebugUnitTest lintDebug` (GitHub Actions Build & Release).
- Backup: export encrypted backup, restore on clean install, confirm QOTD/Doctordle/AI chats/settings restore; wrong passphrase fails; tampered checksum fails.
- Doctordle DB: `python3 tools/doctordle/build_db.py` rebuilds asset and emits manifest/report; confirm FTS counts present.
- Search: install a QBank/library module, confirm Search finds QBank questions/articles/drugs; remove module and confirm it disappears from results.
- AI: with consent off/network off, no request sent; with consent on, only explicit Ask sends.

## Open items / accepted residual risks
- Full repo hardening pass (Phase 4): atomicity/migrations edge tests, WebView/render sanitization, network/key/logging audit, supply-chain/backup-rules audit.
- Finish DB-as-sole-source migration for remaining durable Prefs/JSON stores (settings dual-write remains for compatibility).
- Module search index is a derived cache (rebuildable) and not included as a separate signed artifact; backup includes `osler.db` which contains it.
- Doctordle-ai dataset fetch/import intentionally deferred (no dataset fetch/MedGemma).
