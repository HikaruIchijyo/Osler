# Osler — phase plan

Working roadmap for the Doctordle / daily-drill work and the supporting UI/data fixes.
Note: the exact wording of the earlier 4-phase plan was not in this session's record; the phases
below are reconstructed from the recorded requirements. Correct any phase boundary in this file.

Sources consulted: `masmacer/-doctordle` (verbatim 6-clue cases and equivalence groups),
`MedOsArchive` `b3e280d` (pack metadata discipline), MingMing `v0.14.17`.

## Phase 1 — Offline Doctordle foundation — SHIPPED (`feature/doctordle-phase1`)

- Bundled read-only SQLite asset `app/src/main/assets/doctordle/doctordle.db` built from
  `tools/doctordle/diagnoses.json` + `tools/doctordle/cases.jsonl` by `tools/doctordle/build_db.py`.
- Diagnosis typeahead suggestions ranked offline over the diagnosis master list, with aliases.
- Schema and scraper contract in `docs/schema-doctordle.md`, linked from `README.md`.
- No site scraping in this phase; CI-only verification (no local Android SDK in this chat).

## Phase 2 — QOTD-style daily drill — SHIPPED (`feature/doctordle-daily`)

One case per local day, mirroring QOTD's streak/calendar model:

- Deterministic daily pick (`DoctordleDaily.caseForDay`) over the ordered case-id pool; case ids
  already used on previous days are excluded, so no repeats until the pool is exhausted (543 cases),
  then deterministic with no immediate repeat.
- Six attempts per day. Wrong guesses show only the guess list — no hints. The **Reveal answer**
  button appears only after all 6 attempts are exhausted (or after solving).
- Persisted in `AppSettings` / `SettingsStore` and included in encrypted `StudyBackup`:
  enabled flag, date, case id, guesses, solved, streak, last answered day, and up to 2000 days of
  history (`epochDay -> {correct, streak, caseId}`), enough to cover the full case pool without repeats.
- Streak counts consecutive answered days; a missed day resets it to 0 (`effectiveStreak`,
  `streakAfterAnswer`), matching QOTD.
- Read-only monthly report (`DoctordleReportScreen`): calendar cells are not clickable, cannot be
  used to alter history; shows today marker, attempted/correct/accuracy and current streak.
- Settings › Study has a **Doctordle** toggle (default ON). When off, the tile disappears from
  More and the route shows an explanatory screen.
- Doctordle and AI chats live in **More** only, not in the calculator/Tools screen.

## Phase 3 — Real content & metadata — IN PROGRESS

- Replace the 20 invented sample cases with 543 unique verbatim 6-clue cases from
  `masmacer/-doctordle` (general + emergency, dermatology, pediatrics, GI, women's health,
  cardiology, dental, mental health), plus 115 verbatim diagnosis names and the source's explicit
  equivalence groups mapped as aliases. Total: 1538 diagnosis options.
- Schema v2: `clues` (JSON list of 6) and `description` (verbatim teaching text), with `clue`
  retained as `clues[0]`. `DoctordleRepository.ASSET_VERSION` forces installed DBs to refresh.
- User-supplied `doctordle.org` scrape can be merged into `tools/doctordle/cases.jsonl` later
  and rebuilt with `python3 tools/doctordle/build_db.py`; no invented cases at any point.

### Open data question

The transcript with the specific GitHub repo the user sent was not available locally. If the user
meant a different repo than `masmacer/-doctordle`, swap the source in `tools/doctordle/` and
rebuild; the app code does not depend on the dataset origin.

## Phase 4 — Optional online / AI extension — NOT STARTED

- Site scraping of `doctordle.org` is explicitly deferred to the user.
- "Little AI" is intentionally not an on-device LLM: offline retrieval (local DB + FTS/BM25-style
  ranking) over bundled/installed modules, with optional Gemini only behind existing `aiConsent`
  and an explicit user action (draft-only in chat, sent only when the user asks).
- Per-app internet permission prompt: `3891bc4` declared `ACCESS_NETWORK_STATE` and hardened the
  AI network preflight; confirm the UI still prompts clearly when permission is missing.

## Supporting fixes

### Open Modules slow load (5–6 s) — FIXED (`ModulesScreen.kt`)

Root cause: `revision++` on every enable/disable toggle triggered a full catalog scan plus a
recursive `walkTopDown()` size measurement of every installed pack's files.

- Split into `dataRevision` (catalog/installed list) and `sizeRevision` (size measurement), with an
  in-memory per-folder size cache and off-main-thread `Dispatchers.IO` measurement of uncached
  folders only.
- Enable/disable only updates `ModuleStore` + local state (no rescan, no filesystem walk).
- Manual Rescan and Delete force a full fresh catalog + real size measurement.
- `ON_RESUME` (skipping initial resume) refreshes the catalog after an import; existing packs keep
  cached sizes, new packs are measured.
- Memoized `metaStore.get()` per refresh so grouping does not re-parse metadata per row.
- Sizes remain real measured bytes, not manifest estimates. First measurement still walks once.

### Metadata improvements (from `MedOsArchive` `b3e280d`)

Recommendations for manifest/pack metadata, keeping source-verbatim fields and no invented values:

- Explicit provenance/origin identity publisher/source and stable source-derived family grouping;
  keep family titles verbatim, qualify only on same-name collisions.
- Stable immutable `id` separate from cosmetic/migratable `folderName` and `title` (Osler already
  does this).
- Explicit manifest `schema`/`manifestVersion` plus `type`/`capabilities` for routing.
- Per-file integrity entries with uncompressed `bytes` and `sha256`, verified on install before
  replacing the previous install (MedOs model).
- Authoritative verified total `sizeBytes` (and optional item counts) stored in manifest/PackInfo;
  only display as authoritative when verified against on-disk bytes.
- Lifecycle timestamps and separate release/content version vs format version; normalise once on
  import while preserving original source metadata.
- Conservative handling of unknown/unreviewed content; never synthesise license, language or
  description fields.

## Release / verification rule

- No local Android SDK in this chat: verification is via GitHub Actions CI only.
- Push to git and wait for CI green; no permission prompt needed for git push.
- Every push to `main` bumps `versionCode`/`versionName` and adds a `CHANGELOG.md` section.
