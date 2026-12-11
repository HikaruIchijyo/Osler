# Changelog

Notable changes to Osler, newest first. Versions follow [Semantic Versioning](https://semver.org/);
the format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.0.1] — 2026-12-11

### Changed

- **README.** Added a *Contributing* section that credits [MingMing](https://github.com/Grung-khan/MingMing)
  and [MedOsArchive](https://github.com/HikaruIchijyo/MedOsArchive) with links, and repeated the
  MingMing credit under *License*.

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
