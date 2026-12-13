# Changelog

Notable changes to Osler, newest first. Versions follow [Semantic Versioning](https://semver.org/);
the format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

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
