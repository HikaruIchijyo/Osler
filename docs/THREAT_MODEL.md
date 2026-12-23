# Threat model (Osler, 2026-12-23)

Scope: offline-first Android study app (QBank, Doctordle, QOTD, notebook, AI chat) with optional Gemini calls.

## Assets
- User study data: QBank progress, notes, highlights, QOTD answers/streak, Doctordle runs, achievements.
- AI chats/prompts/memory and API key (user-provided).
- Encrypted backups (`.osler.zip`) containing study data and DB snapshots.
- Bundled Doctordle case/diagnosis asset DB (`assets/doctordle/doctordle.db`).

## Trust boundaries / entry points
| Input | Parser/consumer | Trust | Controls needed |
|---|---|---|---|
| Bundled `doctordle.db` asset | `DoctordleRepository` SQLite reads | Bundled, but treat as untrusted at parse boundary | Read-only, parameterized SQL, bounded fields, FTS MATCH parameterized, graceful malformed-data handling. |
| Doctordle JSON/JSONL (build-time) | `tools/doctordle/build_db.py` | Untrusted source data | Required-field validation, ID/signature dedup, length caps, HTML/script rejection, UTF-8, deterministic build manifest. |
| User backup file | `BackupCrypto`/`BackupManifest`/`StudyBackup` | Untrusted | Zip entry/size bounds, strict manifest field/size/base64 validation, AES-256-GCM auth tag, SHA-256 payload checksum/size verification, atomic restore + rollback, bounded JSON fields/keys/counts. |
| User-entered notes/QOTD/AI text | Room-less DB/JSON stores/UI | Untrusted | Length bounds, no HTML/script execution, image-token handling separated from text editing. |
| Pack/module imports | Pack importers | Untrusted | Existing manifest/hash/size validation; full audit pending. |
| Gemini API responses | `AiClient`/AI screens | External | HTTPS only, consent/preflight gate, bounded reads/timeouts, no secret logging, response treated as text. |
| Installed module DB content (QBank/library/drug) | `ModuleSearchIndexer` / `OslerDb.module_search` | Untrusted | Bounded row counts/field lengths, parameterized SQL/LIKE, no HTML execution, marker-based rebuild, removed on pack delete. |
| WebView/Lexi rendered content | WebView screens | Untrusted-ish | Must block file/content leakage, non-HTTPS navigation, JS interfaces; sanitization audit pending. |

## Main threats
- **Data loss/corruption:** interrupted write/migration/restore. Mitigate with atomic writes, transactions, backup snapshot+rollback, idempotent imports.
- **Malicious/oversized backup:** zip bomb / oversized JSON / key spam. Mitigate with max bytes, bounded counts/keys/text, checksum/auth-tag verification.
- **SQL injection / FTS injection:** untrusted query text in SQL. Mitigate with parameterized statements and FTS MATCH bind args.
- **Secret leakage:** API key in logs/backups/exports. Mitigate with Keystore-backed key storage, no key logging, key excluded from normal settings.
- **Unintended network egress:** AI calls without consent. Mitigate with explicit consent + preflight + user-initiated Ask only.
- **XSS/content injection in rendered HTML:** note/module content. Mitigate by sanitizing/locking down WebView and avoiding raw HTML execution paths.

## Verification
- CI: assemble/test/lint.
- Manual (when device available): backup round-trip, wrong-passphrase/tampered backup failure, QOTD/Doctordle persistence across restart, airplane-mode AI blocked, note image edit does not corrupt text.
