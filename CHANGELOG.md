# Changelog

## [Unreleased — dev]

### Added

- **Commit-ID pre-releases.** Every push to `dev` or a `feature/**` branch builds an APK and publishes a pre-release labelled `v1.4.4 - <short commit id>`; `main` keeps the release tags. No version or tag is bumped for development builds. Pre-releases get their own changelog (Unreleased notes plus commits since the last release tag) instead of the release notes.
- **Offline Doctordle daily drill.** Settings › Study → Doctordle (on by default) shows one verbatim case per day in More, with diagnosis typeahead, six attempts and progressive clues: you start with the question and clue 1, and each wrong guess reveals the next clue. The answer is revealed only after all six attempts, with a read-only streak/calendar report and no repeat until the case pool is exhausted. Progress and answers travel in backup/restore.
- **Faster Modules screen.** Installed-pack sizes are measured off the main thread and cached, so switching a pack on or off no longer triggers a 5–6 s rescan.
- **A clearer Modules screen.** A rescan button, an installed-module and on-disk-size summary, a distinct icon/tone per family, id and size on each row, and an import shortcut. Switched-off packs stay installed but collapse into a hidden-modules disclosure instead of disappearing.
- **Multi-colour highlights.** Pick one of five highlighter colours before marking text; every mark keeps its own colour in the reader, the quiz stem and backup/restore. Highlights saved before this change keep their accent tint.
- **Pictures in notes.** Add an image from the gallery or paste one into a Notebook, article or question note. Pictures are re-encoded to bounded JPEG (metadata stripped), kept inside the note itself, shown as thumbnails in lists, and travel with backup/restore. Up to six per note.
- **Optional AI assistant.** Settings › AI has a default-off Gemini assistant. "Ask AI" in a question or article answers about the module you have open, using your own API key. Models are listed from Google's models endpoint with your key (Flash is faster; Pro is more capable and may cost more); several keys can be stored, and when one hits its quota the next key takes over the same question so the chat resumes where it stopped. AI chats live in More › Browse, are stored in a local SQLite database and travel with backup/restore (API keys and consent do not).
- **Connection test on key save.** Saving a key verifies it against Google's models endpoint first; a key that doesn't work is never stored.
- **Editable system prompt.** Settings › AI → Assistant → Instructions can replace the assistant persona; the security rules always apply, and Reset restores the built-in default.
- **Token economy.** The assistant sends a shorter system prompt, a bounded context (4,000 chars), at most 6 history turns (800 chars each, 4,000 total) and answers capped at 2,400 chars with maxOutputTokens 512.

### Security

- **Backup restore is safe by default.** Restoring now asks you to choose Merge (keeps this device's newer notes, highlights and progress) or Replace (clears the listed packs first). Only installed packs can be restored, keys and collection sizes are bounded, oversized files are rejected, and a shared backup no longer re-enables debug logging here.
- **Signing secrets can come from environment variables**, so neither CI nor a local build needs a plaintext `keystore.properties`.
- **Smaller attack surface.** Cleartext network traffic is disabled, app backups are off, only the log-export folder is shareable, pack imports accept only local content/file URIs from known Zip types, and untrusted packs are capped on file count and extracted size (zip-bomb guard).
- **Calculator pages are sandboxed.** The embedded WebView cannot navigate away, open windows, touch local files or make network requests.
- **Verbose logs stay off unless you enable them.** Debug and info entries (which can contain study text, file names and URLs) are no longer recorded by default. Update links are restricted to this project's GitHub pages.
- **AI is off until you opt in and add your own key.** The key is encrypted in Android Keystore and sent only to Google in a request header; the prompt carries only bounded text from the one module you have open, with instructions to ignore anything inside it. No redirects, strict timeouts and a response cap limit egress, key-like text is redacted from replies, and AI consent and API keys are excluded from backups and reset on restore.

### Fixed

- **No more log spam for non-QBank packs.** Packs that are not question banks no longer run Questions/Subjects/Systems queries, and an expected "no such table" is logged at debug instead of as a WARN.
- **Restoring keeps what you did since the backup.** Merge now unions answers, bookmarks and progress with the device's existing data instead of overwriting it.
- **Highlights keep their colours.** Layering one colour over another no longer erases the earlier mark, the highlight gesture stays in sync when a screen is reused, and highlighting selected text uses the colour you last picked.

## [1.4.4] — 2026-12-20

### Fixed

- **One bookmark icon, tinted by state.** Questions, articles, drugs and flashcards show a single bookmark icon in the accent colour when saved and the neutral tint when not; the two-icon swap is gone.
- **Search and Highlight never touch the clipboard.** Long-form text now uses a native selectable TextView: its Search and Highlight actions read the exact selected range straight from the view, so no custom action copies anything. Only Android's built-in Copy writes to the clipboard. Using the exact offsets also highlights the occurrence you actually selected when a word is repeated.
- **Swipe back returns to the tab you came from.** Opening Study or Clinical from More now keeps More in the history, so back lands on More instead of Home.

## [1.4.3] — 2026-12-20

### Fixed

- **QOTD monthly analysis counts today.** The report now includes today's answer even when the history entry hasn't been written yet, so the attempted count is correct (e.g. 1/31) instead of showing 0.
- **QOTD card stays stable on Home.** Today's question is resolved once per day and cached; revisiting Home no longer re-picks it. The answered/unanswered state still updates live from settings (on launch and immediately after answering).
- **Bookmark colour is unmistakable.** The saved bookmark now uses the filled icon in the accent colour and the unsaved one the outline icon in the neutral tint.
- **Selection actions truly leave the clipboard alone.** Restoring the previous ClipData is posted after Android's copy commits, so choosing Search/Highlight/Add note no longer leaves the selected word on the clipboard.

## [1.4.2] — 2026-12-20

### Added

- **Highlight chip setting.** Settings → Appearance has a "Highlight chip" toggle: show the visible Highlight chip in question and reader tool rows, or hide it (long-press tooltip only).
- **Seeded Search.** Search from the selection tooltip now opens the app's own Search screen with the query filled in (and records it as a recent search) instead of launching an external web search.

### Changed

- **One highlight control.** The visible chip and the tooltip's Highlight action share one state: the chip reads "Highlight" / "Remove highlight" and toggles existing marks, so Highlight on an already-marked selection removes it.
- **QOTD identity is captured at launch** and never re-derived from the title or settings, so answers can't be misattributed; quiz result routing follows that identity.

### Fixed

- **Bookmark state visibly updates.** Bookmark and BookmarkBorder are now distinct Lucide and Glyph marks (they were identical in those icon styles).
- **Selection actions leave the clipboard unchanged.** Search/Highlight/Add note capture the selection, then restore the exact previous ClipData; the floating action mode is finished when hidden or when the container leaves composition.

## [1.4.1] — 2026-12-20

### Added

- **Search, rebuilt.** A pill search field with a clear button, scope chips with live counts, a results summary with *Expand all* / *Collapse all*, one collapsible card per source pack with a kind tile, count and rotating chevron, the matched term highlighted in each snippet, and a *Show all* view for a single source. Recent searches are kept on the empty screen, and a proper no-results state replaces the old blank list.
- **Bookmarks screen.** Study → Bookmarks lists every saved question, article, drug and flashcard, with search, open and remove. Bookmarking now confirms with a toast instead of silently flipping an icon.
- **Question of the day streak report.** Once you have answered today's question, opening Question of the day shows a full-month calendar with each day's result, your streak and an analysis summary, instead of starting the quiz again.
- **Long-press text actions.** Question stems, article text, drug monographs and flashcards can be selected with the native Android selection menu, plus *Search* (runs the selection in global Search) and *Highlight* (saves it as a highlight on that item).

### Changed

- **Search no longer returns QBank questions.** Results come from your modules' articles and drugs, so bank content is found where it belongs: inside the banks.
- **Single questions end differently.** A one-question session shows *Done* instead of *See results*, and Question of the day shows *Analysis* which opens the streak report. *See results* stays for multi-question bank sessions.

### Fixed

- Bookmark state is read back correctly on open, and saved items open the right destination for questions, articles, drugs and flashcards.

## [1.4.0] — 2026-12-18

### Changed

- **Search results are grouped by module.** Each installed module now shows its single best match with its hit count; tap *Show all (N)* on a module to expand its remaining results, or *Show less* to collapse them again. Your expanded/collapsed choices carry over to the next query.

## [1.3.9] — 2026-12-18

### Added

- **Recent searches.** Global Search remembers your last eight terms on this device and offers them as tappable chips (with Clear) on the empty screen.
- **Share format choice.** Sharing a module now asks for Osler pack or Mingming style, the same as saving.

### Fixed

- **Search shows results instantly.** Results appear pack by pack instead of after a full scan, the previous answer set stays visible while a new query runs, and a slow or broken pack can no longer leave "Searching…" spinning forever.
- **Search logs now show up.** Search start/finish/cancel/fail, per-pack failures and slow reads are written to the in-app Logs screen; cancelling a query no longer gets swallowed by database reads.

## [1.3.8] — 2026-12-18

### Added

- **Delete notes in QBank and Library.** Inline note editors now offer a confirmed Delete action, with the same toast and logging as the Notebook note editor.

### Fixed

- **Glass cards no longer dark-tinted.** Restored translucent glass surfaces for cards and chips; only the navigation dock keeps the requested tint.
- **MingMing-style export keeps the full schema.** Exports preserve the pack's complete manifest (`reader`, `appearance`, `files`, …) and normalize only the fields MingMing validates, instead of dropping every extra field.

## [1.3.7] — 2026-12-18

### Fixed
- **Build fix.** Fixed missing imports/brace from the 1.3.6 UI changes so CI builds and releases successfully.

## [1.3.6] — 2026-12-18

### Changed

- **Readable surfaces.** Navigation dock and glass cards/sheets use more opaque surfaces so content stays readable over the backdrop.
- **Progress details.** Weakest-subject, comeback, and suspended entries show detailed rows and open the relevant qbank/question directly. The QBank Progress card shows progress stats and opens the full Progress screen.
- **Modules management.** Tapping a module opens a details sheet with Enable/Disable, Share, Save to folder, and Delete. Saving offers Osler-pack or MingMing-style export formats.
- **Exam plans.** Saved exam plans show as a detail card and support editing plus multiple saved plans with a New exam plan flow.

### Fixed

- **QBank organize parent picker.** Parent/group choices list QBank packs only.
- **Calculator icons.** Calculators use their initial letter instead of the same calculator icon.
- **Action feedback.** Export, save, logs, settings, exam-plan, organize, and note actions show app-styled status toasts. Added progress-screen debug logging for empty/error/load states.

## [1.3.5] — 2026-12-17

### Added

- **Progress card in QBank.** The Question bank tab shows a compact progress card (correct, answered, to review, due now); tapping it opens the full Progress screen.
- **Two save formats.** Saving a module now asks whether to save an Osler pack or a Mingming-style pack. Mingming style writes MingMing's own manifest schema (required fields only, `resourceId` equal to the zip folder, a real `primaryDb`), so it imports cleanly there.
- **Exam plan details.** The saved exam plan card on the Exam plan screen is tappable to show or hide its details, with a New plan action to start a fresh plan.

### Changed

- **Progress entries open their bank.** Weakest-subject, Comeback and Suspended entries in Progress are tappable and open that pack's bank directly. The per-question Suspend/Resume text buttons were removed from those rows.
- **QBank organizer parents.** Only QBank packs form parent families in the bank organizer; flashcard and library packs no longer appear as group parents.

### Fixed

- **Mingming-style exports missing questions.** Exports now set `resourceId` to the zip's top-level folder and only declare a `primaryDb` that is actually inside the archive, so MingMing can find the questions database.

## [1.3.4] — 2026-12-17

### Fixed

- **Progress screen stuck loading.** Progress now reads only the answered questions it actually displays instead of every question in every bank, so "Reading your progress…" resolves promptly. Added cancellation checkpoints and a per-pack debug log; the loading card always clears, even on error.
- **Parent-group picker sheet.** The QBank "Group / parent" bottom sheet and its options now use opaque surfaces, so the choices are readable in the Glass theme instead of being nearly transparent.

## [1.3.3] — 2026-12-17

### Added

- **More in-app diagnostics.** Key screens (Home, QBank, Clinical, More, Settings, Modules, Import, Exam plan, QOTD, Progress, Review, Tools, Logs) log open/load events so debug logs can show where a flow stalled.

### Changed

- **QOTD after answer.** Once the Question of the Day is answered, the app shows today’s result/streak and asks you to come back tomorrow instead of reopening the same question.
- **Progress and Exam plan status.** Progress shows a clear exam-plan status card (exam name, days left, answered/remaining, pace) and now surfaces loading errors/timeouts instead of staying stuck on “Reading your progress…”.
- **Calculator icons.** Each calculator row uses its first letter as the icon instead of the same calculator icon everywhere.
- **Bank organization.** Bank identity “Group / parent” uses a picker/bottom sheet of existing groups; import same-group conflicts use a group choice dropdown before applying.
- **Collapsed by default.** Module groups and article/monograph sections now start collapsed (single-module families still show normally). Tapping a header expands it.

### Fixed

- **QBank tab double-tap.** Top-level navigation now ignores taps when already on the destination and restores/pushes tabs with stable start-destination state to avoid needing a second tap.
- **Single-module groups.** Module family groups with only one module are shown normally (no unnecessary hide/show wrapper).
- **MingMing imports of Osler exports.** Exported manifests now use MingMing’s strict schema: an integer `manifestVersion`, its exact type/adapter vocabulary, non-blank publisher/display name, a non-empty tags array and numeric size. Re-export a pack after updating; older export ZIPs still carry the invalid manifest.


Notable changes to Osler, newest first. Versions follow [Semantic Versioning](https://semver.org/);
the format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.3.2] — 2026-12-17

### Added

- **Module management tools.** Modules screen now has search, collapsible family groups (same parent/group shown together), and per-module actions to share an export ZIP or save it to a chosen folder.
- **Logs shortcut in More.** More now includes a Logs entry that opens the in-app logs screen directly.

### Changed

- **Question of the Day flow.** Answered-today QOTD opens the day’s question for review and clearly says to come back tomorrow for a new one; QOTD review sessions are labeled as Question of the day.

### Fixed

- **Exam plan save UX.** Saving/clearing an exam plan now shows progress/feedback, prevents duplicate taps while saving, logs failures, and returns after a successful save/clear.
- **QOTD result noise.** NBME-style estimate is hidden for Question of the Day / very small sessions where it is not meaningful.
- **Layout spacing/width regressions.** Home QOTD card padding matches other home cards; Clinical and Study list rows have spacing so item cards no longer appear merged.
- **Import conflict message.** Removed duplicate conflict copy and kept one clear instruction when import pauses for a conflict choice.

## [1.3.0] — 2026-12-16

### Added

- **Question of the Day.** A deterministic question for the current local day, shown on Home
  (both layouts) and in the Study hub. Tapping it records the selection and starts a
  one-question session; answering it updates the daily streak and correctness in settings.
- **Exam plan.** A screen (Study → Exam plan) to set the exam name, date (`yyyy-MM-dd`) and
  target question count. Progress shows the live countdown, remaining questions and pace, and
  the target is compared against every answered question across packs.
- **Weakest subjects and comeback queue on Progress.** Per pack: subjects with the lowest
  accuracy (needing at least two answers), and the wrong answers that are not mastered yet.
- **Answer review links.** When a question is revealed, Osler shows up to three related
  questions: explicit `refs` from the pack's optional `refs` column plus a local heuristic
  (same subject/system, or questions sharing at least two stem tokens). Tapping a link
  reopens that question.
- **Pack schema: optional `refs` column** on `Questions` (comma/space-separated question ids).
- **Pack identity controls.** Bank rows/detail show source, publisher, version and id; a bank
  can be given a local display name, group/parent and source label (no pack DB changes) so
  same-family packs from different sources are easy to tell apart.
- **Multiple ZIP import.** Opening or sharing several ZIPs at once imports them as a batch with
  per-file results, and one bad file does not stop the rest.

### Changed

- **Reader loading feels lighter.** Articles keep their screen shell and show a skeleton/inline
  progress instead of a full-screen blocking spinner; large articles render a first slice, then
  the full content, and reopened articles use an in-memory cache.
- **Fast list scrolling is smoother.** List entry stagger animation is limited to the first
  visible items and skipped for deep/off-screen rows and Reduce Motion.

### Fixed

- **Safe pack replace.** Replacing an installed pack now validates the new pack, backs up the
  old one before swapping, verifies the swap, and restores the old pack automatically if
  anything fails (the backup is kept if restore fails).
- **Import choices for conflicts.** A same-id import can be installed as a separate copy or
  replace the existing pack; a different-id pack in the same family/group can be added to that
  group or kept separate.
- **Open-with / share import hardening.** File-manager open/share intents accept `clipData` and
  multiple URIs, recognise common ZIP MIME types, and show a clear message when a URI cannot be
  opened (suggesting in-app Import).
- **Study insights edge cases.** Question-of-the-day selection stays stable for the same day,
  avoids repeating only the previous day’s question, and loads off the main thread; comeback
  counts/lists exclude mastered questions; related-question matching ignores zero subject/system
  ids and runs off the main thread.

## [1.2.0] — 2026-12-13

### Added

- **Clinical hub.** More → Clinical opens its own screen with every installed clinical module
  (VisualDx, drug references, libraries) as a two-column grid instead of a long list, and the dock
  stays visible. It can also be pinned in the bar like any other screen.
- **Study hub.** More → Study (formerly the study rows on More) is now a screen of its own with
  Search, Progress, Review, Flashcards and the Notebook as tiles.
- **Two more icon styles.** Settings › Appearance now offers **Line** and **Glyph** beside the five
  existing families. Line is the single 2 dp round stroke used in Baton, drawn over the current
  silhouette so every Osler icon keeps one weight; Glyph is the thin typographic mark set from
  Sleeve (`‹ ✓ ✕ + −` on a 24 pt grid), falling back to Line where it has no mark.
- **Editable dock.** Settings › Navigation chooses which screens sit in the bar, in what order, and
  whether it floats at the bottom, at the top, or stays hidden. Home is always included and the bar
  takes two to five screens; Search and Clinical can be pinned too.

### Changed

- **More is now a hub.** It keeps tiles for Clinical, Study, packs and settings, and the long
  clinical and study lists live on their own screens.
- **Smaller, fully minified build.** The release APK goes through R8 full mode with resource
  shrinking, plus access widening, repackaging, the Play dependency block removed and debug
  logging stripped, so it stays around 3 MB even with the new hubs. Feature branches also publish
  a `v1.2.0-pre` pre-release for trying work before it lands on `main`.

### Fixed

- **Back returns to the tab you came from.** Opening Clinical (or Study, or a pinned Search) from
  More and swiping back lands on More again instead of jumping straight to Home. Switching to a tab
  that is already in the history rewinds to it with its scroll position intact.

## [1.1.1] — 2026-12-11

### Changed

- **Stream is one fixed look.** The modern interface now always renders dark with glass on, so the
  theme and glass controls no longer appear while Stream is selected. Switching styles no longer
  rewrites your saved Classic theme choice.
- **Classic keeps the theme controls.** Light, Dark, System and AMOLED, plus the glass switch, are
  shown only for Classic; Light stays hidden while glass is on.
- **Dynamic colour reaches more of the UI.** Material You now recolours the decorative tones and
  icon chips as well as the scheme and tiles, so switching it changes the whole app, not just the
  buttons.

## [1.1.0] — 2026-12-11

### Added

- **Notebook.** Library → Notes now opens a real browser for every note on the device, grouped by
  pack → topic. Search covers the note text, item title, pack, topic and `#tag`; tap opens the
  question or article, long-press edits or deletes, and leaving the editor with unsaved text asks
  first. Review → Notes explains where notes live and links to it.
- **Highlights on the exact selection.** The reader and question stems mark the words you select
  instead of the whole sentence: long-press and drag, tap a word to mark it, tap a mark to remove
  it; overlaps merge. Marks persist, follow edits (anchored start/end/occurrence + sentence
  fallback), and old sentence highlights still open as marks. One shared renderer, so Classic and
  Stream behave the same.
- **In-app update check.** Settings → About compares the installed version with the latest GitHub
  release and offers *Release notes* or *Later* (8 hours). A manual check is available too; it
  never downloads or installs anything and fails silently offline.
- **Content font import.** Settings → Reader → *Content font* imports a `.ttf`/`.otf` from the
  phone, keeps it in app storage, lists imported faces with a delete action, and applies the choice
  to articles, question stems and explanations only. The interface keeps its bundled fonts.

### Changed

- **Stream and Glass are dark-only.** While either is on, Light is no longer offered and a saved
  Light choice migrates to Dark; the theme control shows Dark / System / AMOLED.
- **Dynamic colour now works.** It follows the wallpaper scheme from Android 12 instead of silently
  doing nothing, including in AMOLED, and the accent picker bows out while it is on.
- The app requests `INTERNET` for the release check; there are still no accounts, analytics or ads.

## [1.0.1] — 2026-12-11

### Changed

- **README.** Added a *Contributing* section that credits [MingMing](https://github.com/Grung-khan/MingMing)
  with a link, and repeated the credit under *License*. The MedOsArchive mention was later removed
  in 1.1.0.

No app changes; the APK is identical to 1.0.0.

## [1.0.0] — 2026-12-11

First stable release. Osler is an offline-first study app for Android: import your own question
banks, libraries and reference packs, then read, drill and review with no account, no sync server
and no network permission.

### Added

- **Bank export.** The question-bank screen exports the current subject/system selection — or the
  whole bank — as a printable **PDF** or an **Anki deck**, with an optional *Wrong answers only*
  scope and a live question count.
  - PDF: dependency-free PDF 1.4 writer, A4, Helvetica 11 pt, numbered stems, lettered options,
    answer and explanation.
  - Anki: plain `Front⇥Back⇥Tags` text for Anki's *Basic* note type; wrong-answer decks carry a
    `wrong` tag.
  - Both are built off the main thread and written through Android's file picker, so the app needs
    no storage permission.
- **Stream is the default interface**, with **glass surfaces on** and the **Pandan lime** accent, so
  a fresh install opens in the app's most characteristic style. Classic, other themes and other
  accents remain one tap away in *Settings → Appearance*.
- `CHANGELOG.md`, a rewritten `README.md`, a design recipe for the export card, and a maintained
  feature plan in `PLAN.md`.

### Changed

- Release builds are published as full GitHub releases (not pre-releases) with hand-written notes
  taken from this file.
- Saved settings still win: anyone who already picked a style, theme or accent keeps it.

### Fixed

- PDF export stays ASCII-only, so the xref table's byte offsets survive non-ASCII pack titles and
  punctuation (curly quotes, dashes, `≥`, `±` and friends).
- File sizes and page counts no longer depend on device locale (Arabic/Hindi digit shaping).

### Earlier builds (0.1.0 – 0.1.40)

- **0.1.40** — PDF and Anki bank export; README rewrite.
- **0.1.39** — icons on Library bookmark tiles in Stream.
- **0.1.38** — glass dock no longer turns white in the dark theme.
- **0.1.37** — Settings split into category pages; glass dock gradient; category and poster icons.
- **0.1.36** — shared colour-fade helper for glass alpha; design docs.
- **0.1.35** — version bump.
- **0.1.34** — optional pack icons on Home; Q-Bank metric tile colours fixed.
- **0.1.33** — keyboard overlap, dock tint and Q-Bank stat colours.
- **0.1.32** — glass tints, note save button, Q-Bank stat colours.
- **0.1.31** — ETG/UpToDate reader crash fixed; compact Stream dock.
- **0.1.30** — optional Stream interface style and glass theme.
- **0.1.29** — library entries no longer empty (double `ORDER BY`).
- **0.1.28** — DrugsScreen route fix; faster UpToDate library, better reader errors.
- **0.1.26** — reader no longer hangs; faster library and monograph open.
- **0.1.25** — reader spinner and library loading states.
- **0.1.24** — ETG library loading; behaviour settings wired.
- **0.1.23** — VisualDx key-question options show finding names.
- **0.1.22** — progress dashboard, global search, reader resume and highlights, JSON backup.
- **0.1.21** — Lucide icon style; Lexi drug monograph browser.
- **0.1.20** — icon styles rebuilt on Material icon packs.
- **0.1.19** — icon styles, NBME estimate, question-bank layout setting.
- **0.1.18** — reader cards, import routing, VisualDx card layout.
- **0.1.17** — import improvements, reader sections, module deletion.
- **0.1.16** — VisualDx grouping polish.

[1.0.0]: https://github.com/HikaruIchijyo/Osler/releases/tag/v1.0.0
