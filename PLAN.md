# Osler — feature plan

Updated 2026-12-11 · baseline `main` @ `336b2d9` (1.0.1) · release 1.1.0 / versionCode 110.

Sources: MingMing `v0.14.17` (pulled 2026-12-11) and MedOsArchive `b3e280d`.

## Decisions

- **Keyboard shortcuts: dropped.** Not planned (user, 2026-12-11). MingMing's shortcut registry
  (`public/assets/app-shortcuts.js`, `docs/KEYBOARD_SHORTCUTS.md`) is reference only.
- Not planned either: PWA/WASM database support, desktop (Tauri/Rust) builds, user-imported
  `.woff2` webfonts with per-face detection — Osler is Android-only and bundles its fonts.
- Already covered in Osler, so nothing to port: subject/system filters and a question-count picker
  on the bank screen, timed sessions, per-pack progress and SRS, resume point in readers, JSON
  backup/restore, Classic + Stream with Light/Dark/AMOLED and glass.

## P1 — QBank export: PDF + Anki — SHIPPED (1.0.0)

**Why it mattered:** nothing in Osler exports a bank, so a bank couldn't be read offline, printed or
studied outside the app. Ported MedOsArchive's two dependency-free writers.

**Shipped**

- `data/QuestionExport.kt` — letters (`A`, `B`, … `Z`, then `27`), `[a-z0-9_]` file slugs, ASCII
  substitution (`≥`→`>=`, `–`→`-`, `…`→`...`, …), per-question block formatting, `yyyy-MM-dd` stamp.
  No Android types, so the whole formatter is JVM-testable.
- `data/PdfExport.kt` — PDF 1.4, Helvetica 11 pt, 90 chars/line, 50 lines per A4 page, hand-built
  xref. ASCII-only output so string length equals byte offset. Header names the bank and date and
  carries the "verify against current guidelines" line.
- `data/AnkiExport.kt` — Anki plain-text interchange `Front<TAB>Back<TAB>Tags`, newlines → `<br>`,
  tabs → space, tags `osler <bank>`, `wrong` added for misses.
- `ui/screens/BankScreens.kt` — `ExportCard` under the subject/system lists on `SubjectsScreen`:
  live scope count (whole bank / current ticks / wrong answers only), PDF and Anki pills, status
  line. Files build on `Dispatchers.IO`, then go through SAF `CreateDocument` — no storage
  permission.

**Deliberate choices**

- Inline card, not a bottom sheet: keeps the count and scope visible and matches the existing
  `HairlineCard` recipe in Classic and Stream.
- Whole-bank scope when no ticks are selected (matches the start button's "Mixed · all subjects").
- Non-ASCII characters degrade to `?` in the PDF (no font embedding) and are kept as-is in Anki.

**Still open**

- JVM unit tests (page count, xref offsets, `%%EOF`, wrapping, ASCII, Anki escaping) and a
  `testDebugUnitTest` step in the workflow — no test source set or junit dependency yet.
- Very large banks are built in memory; streaming per page can wait until a real bank hits ~5 k
  questions.
- The status line is inline text; a snackbar/toast with the saved file name is nicer but not needed.

## P0 — Defaults: Stream + glass (1.0.0)

Fresh installs now start in Stream with glass on and the Pandan lime accent, so the app opens in
its best-looking state instead of Classic Teal. Saved settings still win: anyone who already chose
a style or turned glass off keeps that choice. Changed in `AppSettings` and the `SettingsStore`
fallbacks; documented in `DESIGN.md` and the README.

## P2 — Notebook — SHIPPED (1.1.0)

**Shipped:** `ui/screens/NotebookScreen.kt` groups every note by pack → topic, searches text,
title, pack, topic and `#tag`, opens the question or article, and edits or deletes on long-press
with a draft-discard guard. Library → Notes and Review → Notes both lead to it; the Review tab is
now a card that explains where notes live. Recipe added to `DESIGN.md`.

Notes are already stored per item (`StudyStore.note(pack, item)`) and listed flat in
`ReviewScreen` ("Notes"). Missing: a real browser.

- New screen under Library → Notes: list every note grouped by pack → topic/subject, with search
  across note text and titles, and an item count.
- Optional `tags` per note (`#tag` typed inline, parsed on save — no schema change needed).
- Tap opens the question or article at that note; long-press → edit/delete.
- Editor: keep the existing inline field, add Save/Cancel and a draft guard so leaving doesn't
  silently drop text.
- Works in Classic and Stream, Light/Dark/AMOLED, glass on/off; update `DESIGN.md` with the
  note-row recipe.

## P3 — Highlights on the exact selection — SHIPPED (1.1.0)

**Shipped:** `data/HighlightMark.kt` stores `(start, end, occurrence)` plus the sentence anchor and
resolves it against the current text; `ui/components/HighlightableText.kt` is one shared renderer
for the reader and quiz stems (long-press drag selects, tap marks a word, tap a mark removes it,
overlaps merge). Existing sentence highlights are read as legacy marks, and the backup stores the
encoded mark strings in the existing arrays — no schema bump.

Today `StudyStore` stores a highlight as a whole sentence (`Set<String>` of sentences). MingMing
anchors to the selected occurrence and stores character offsets.

- Store `(start, end, occurrence, colour?)` alongside the sentence fallback; migrate existing
  highlights by matching their sentence once, then keep both keys for one release.
- Rendering: `AnnotatedString` ranges in the reader and in quiz stems/explanations, so only the
  selected words are marked.
- Keep overlap merging (union range) and per-text-node slicing for multi-block selections.
- Black text on highlight colours everywhere for contrast.
- Bigger job than P2: touches storage, backup format (`StudyBackup`), reader and quiz renderer.
  Bump the backup schema version and keep backwards-compatible reads.

## P4 — In-app update check — SHIPPED (1.1.0)

**Shipped:** `data/UpdateChecker.kt` reads the public `releases/latest` endpoint, compares the tag
numerically and returns null on any failure; the About card shows the new version with *Release
notes* and *Later* (8 h snooze in `SettingsStore`), plus a manual check. `INTERNET` is the only
permission. No download or install intent.

Osler ships GitHub releases; the app should say when a newer one exists.

- On launch (and from About), read `releases` of the repo, compare `tag_name` with `BuildConfig.VERSION_NAME`,
  show a one-line card in Settings → About: *1.0.1 is available* + *Open* (release page).
- Snooze for 8 h after dismissal, stored in `SettingsStore`.
- No auto-download, no install intent: the user taps the asset on GitHub as today.
- Fail silently offline — never block the UI on the check.

## P5 — Content font import — SHIPPED (1.1.0)

**Shipped:** Settings → Reader → *Content font* imports `.ttf`/`.otf` through the system picker,
checks the sfnt header, copies into `filesDir/fonts`, lists and deletes imported faces, and applies
the choice to `readerBody()`, `StemStyle` and `ExplanationStyle` only. The interface keeps its
bundled fonts. Font names travel in the JSON backup; a missing file falls back to Merriweather.

Reader and quiz content can already pick a bundled family; allow a user font.

- Settings → Reader → *Content font* → pick `.ttf`/`.otf` (no `.woff2`: Android needs conversion).
- Copy into app storage (`filesDir/fonts`), list imported fonts, allow delete; disabling the active
  font returns to the bundled default.
- Applied to article/quiz body only — app chrome untouched.

## P6 — Polish (batch into any release)

- Bank version badge where the pack manifest provides it.
- Keep the question-list scroll position across answer submit and question navigation.
- Header button toggling Home ↔ Settings.
- Settings: collapsible cards with a count badge, matching the compact Preferences redesign.
- Note the export formats and the notebook in `README.md` / `DESIGN.md` when they ship.

## Local study loop — SHIPPED (unreleased)

Five offline, TheHouseJob-inspired study features, all local-first (no login, cloud or sync):

- **Question of the Day** — deterministic per local day (`StudyInsights.questionOfDay`), shown on
  Home in both layouts. Tapping records the selection and starts a one-question session; the
  submit hook updates the QOTD streak and last-answer/correctness in `AppSettings`.
- **Exam plan** — Study → Exam plan sets name, date (`yyyy-MM-dd`) and target question count;
  Progress shows the live countdown, remaining and pace via `StudyInsights.examPlan`.
- **Weakest subjects** — `ProgressStore.weakestSubjects` ranks subjects with at least two
  answers by accuracy; Progress lists them per pack.
- **Comeback loop** — wrong answers that are not mastered form the comeback queue
  (`activeIncorrect` / `comebackDueIds`); the Progress screen lists them and offers Suspend
  (mark mastered) / Resume (unmark) through `ProgressStore.setMastered`.
- **Answer review links** — the pack `Questions` table may carry an optional `refs` column
  (comma/space-separated question ids); `PackRepository.questionRefs` reads it and
  `QuestionLinks.related` adds explicit refs first, then a local heuristic (same subject/system
  or two shared stem tokens), capped at three. Tapping a link reopens that question.

## Release rule

Every push to `main` bumps `versionCode`/`versionName` (`app/build.gradle.kts`) and adds a
`CHANGELOG.md` section; CI "Build & Release" publishes `osler-<version>.apk` with those notes.
Same version = clobbered APK, so never push two changes under one version.
