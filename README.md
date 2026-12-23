<p align="center">
  <img src="docs/logo.png" width="112" height="112" alt="Osler logo">
</p>

<h1 align="center">Osler</h1>

<p align="center">
  <strong>Offline-first medical exam prep for Android.</strong><br>
  Install your own question banks, libraries and reference packs — then read, drill and review
  without an account, a sync server or a network connection.
</p>

<p align="center">
  <a href="https://github.com/HikaruIchijyo/Osler/actions/workflows/build.yml"><img src="https://github.com/HikaruIchijyo/Osler/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <a href="https://github.com/HikaruIchijyo/Osler/releases"><img src="https://img.shields.io/github/v/release/HikaruIchijyo/Osler?label=release&color=0F766E" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0-6D4AE0" alt="License: AGPL-3.0"></a>
</p>

<p align="center">
  <a href="#whats-inside">What's inside</a> ·
  <a href="#export-a-bank">Export</a> ·
  <a href="#design">Design</a> ·
  <a href="#install">Install</a> ·
  <a href="#building">Building</a> ·
  <a href="CHANGELOG.md">Changelog</a>
</p>

---

## Why Osler

- **Your content, not a subscription.** Packs are plain zip files with a SQLite database and an
  optional media folder. Import one or ten; nothing is bundled or uploaded.
- **No accounts, no tracking.** No analytics or accounts. Network is only a silent GitHub release check and, if you opt in, the Gemini AI assistant you configure yourself. Study data, progress and settings stay in the app's private storage.
- **Built for reading.** A calm, editorial layout — Inter for the interface, Merriweather for stems
  and explanations, tabular numerals wherever a number matters.
- **Two interfaces, one accent.** *Osler UI* — the default — is a dense, tactile dark-glass
  interface; *Classic* is a quieter reading app with System, Light, Dark and AMOLED Black themes
  and optional glass. A single accent colour runs through the app.
- **A bar you arrange.** Settings › Navigation picks which screens sit in the bottom bar, in what
  order, and whether it floats at the bottom, at the top or not at all. Home always stays; Search
  and Clinical can be pinned too.
- **Exports you own.** Any bank becomes a printable PDF or an Anki deck, generated on the device.

## What's inside

| | Screen | What it does |
|---|---|---|
| 🏠 | **Home** | Continue where you stopped, bank progress, due reviews and shortcuts into the day's work, the Question of the Day and the exam plan |
| 📚 | **Library** | Pack shelves, table of contents, search, a full reader with bookmarks, highlights and notes; a **Notebook** that groups every note by pack and topic; drug monographs and VisualDX-style image references |
| ✅ | **Q-Bank** | Question banks grouped by family, multi-select subjects and systems, question count, timed sessions, Clinical and Compact layouts, wrong-answer reattempt |
| 🃏 | **Flashcards** | Flip, shuffle and bookmark card packs; spaced review of questions you miss |
| 🧮 | **Tools** | 35 offline clinical calculators plus any Lexi-style calculator pack, all searchable and computed on the device |
| 🩺 | **Clinical** | Every installed clinical module in one grid: VisualDx, drug references and reference libraries |
| 🧠 | **Doctordle** | Offline daily diagnosis drill (verbatim 6-clue cases, typeahead, 6 attempts, progressive clues), plus practice mode with no-repeat pool and a streak/report calendar |
| 🎓 | **Study** | Search, progress, review, flashcards, the notebook and the Exam plan, gathered on one screen |
| 🎯 | **Review** | Incorrect answers, saved questions, highlights and notes, all in one place |
| 📈 | **Progress** | Accuracy, weak spots, the comeback queue and the exam plan per bank |
| 🏆 | **Achievements** | Local milestones for streaks, correct answers and Doctordle solves (including first-guess wins) |
| 🔍 | **Search** | One search across questions, articles and drugs in every installed pack |
| 🧩 | **Modules** | Switch an installed pack off without deleting it; it disappears from Home, Q-Bank and Library |
| ⚙️ | **Settings** | Appearance, navigation, QOTD/Doctordle toggles, reader size and font, optional AI assistant (Gemini, BYO key, consent-gated), encrypted backup/restore, update check |

### Export a bank

The bank screen exports the current selection — or only the questions you got wrong — in two formats:

- **PDF** — a minimal, dependency-free PDF 1.4 file, Helvetica 11 pt, one A4 page per ~50 lines.
  Numbered stems, lettered options, the answer and the explanation. Made for printing or reading
  on a tablet.
- **Anki deck** — a plain `.txt` file in Anki's interchange format (`Front⇥Back⇥Tags`). Import it
  with *File › Import*, the **Basic** note type, **Tab** separator and *Allow HTML* checked.
  Wrong-answer decks carry an extra `wrong` tag.

Both are written through Android's file picker, so the app needs no storage permission and the
file goes exactly where you choose.

## The study loop

1. **Import** a pack from the app, or share a `.zip` to Osler from Telegram, a browser or a file manager.
2. **Drill** a bank: tick the subjects and systems you want, choose how many questions, optionally
   time the session.
3. **Review** what you missed — reattempt the wrong set or let spaced repetition bring it back.
4. **Keep** what matters: bookmark questions, highlight the exact words you select in the reader and
   in question stems, write notes, and find them all again in the Notebook.
5. **Export** a PDF for the train or an Anki deck for your desktop deck.

## Docs

Pack formats and module schemas live in [`docs/`](docs/):

- [Qbank](docs/schema-qbank.md) · [Flashcards](docs/schema-flashcard.md) · [Articles](docs/schema-article.md) · [Lexi-Drugs](docs/schema-lexidocs.md)
- [VisualDx](docs/schema-visualdx.md) · [Calculator packs](docs/schema-calculator.md) · [Doctordle](docs/schema-doctordle.md)

## Design

The interface follows the **Clinical Editorial** system, documented in [`DESIGN.md`](DESIGN.md):

```
Calm, dense, readable · one accent for everything interactive · identity colour as decoration
coral only for attention · never hand-roll a card
```

- **Type** — Inter (UI), Figtree + Bricolage Grotesque in Osler UI, Merriweather for stems and reader text
- **Colour** — Material 3 tokens only; nine accent families; pandan lime in Osler UI, teal in Classic
- **Shape** — hairline borders and soft surfaces; pill buttons in Osler UI, 16 dp corners in Classic
- **Motion** — short fades and small slides, all gated by *Reduce motion*
- **Glass** — translucent surfaces over a soft glow, never an opaque white card

Every screen is checked in Classic × Osler UI, Light × Dark × AMOLED, with glass on and off.
Osler UI itself is always dark with glass, so its theme controls stay hidden.

## Install

Download the latest **APK** from [Releases](https://github.com/HikaruIchijyo/Osler/releases)
and open it. Builds are signed with the same key, so each release updates the previous one in place —
no uninstall needed. For automatic update notices, add the repository to
[Obtainium](https://github.com/ImranR98/Obtainium).

| | |
|---|---|
| Package | `com.osler.app` |
| Version | 1.1.0 (versionCode 110) |
| minSdk | 24 — Android 7.0 |
| compile / target SDK | 35 |
| Permissions | Internet (optional GitHub release check and, only if you enable it, the Gemini AI assistant) |
| Language | Kotlin, Jetpack Compose, Material 3 |
| Modules | single `:app` |

## Pack format

A pack is a zip containing a `manifest.json` and one SQLite database, using the
`Questions` / `Answers` / `Subjects` / `Systems` schema:

```
manifest.json          title, type, version, primaryDb (the .db file name), icon, …
<primaryDb>.db         Questions, Answers, Subjects, Systems
media/                 images referenced by the content (optional)
```

`type` decides where the pack appears — `qbank` / `quiz` / `mcq`, `flashcards` / `cards`, or
`library` / `article` / `uptodate` / `lexidocs` / `visualdx` / `notes`. When it is blank the app
sniffs the database tables instead.

On import the compat layer detects the schema, maps it to Osler's models and unpacks the pack under
`files/packs/<resourceId>/`. Import is batched — several packs can be queued at once — and nothing
ever leaves the device.

Full pack builder docs: [`docs/README.md`](docs/README.md)

- [Question bank schema](docs/schema-qbank.md)
- [Flashcard schema](docs/schema-flashcard.md)
- [Article library schema](docs/schema-article.md)
- [Lexi-Drugs schema](docs/schema-lexidocs.md)
- [VisualDX schema](docs/schema-visualdx.md)
- [Calculator schema](docs/schema-calculator.md)

## Building

Nothing is built locally. Every push to `main` runs **Build & Release** on GitHub Actions:

1. Restores the signing keystore from secrets and builds `assembleDebug` + a signed `assembleRelease`
2. Minifies and resource-shrinks the release build with R8
3. Uploads both APKs as workflow artifacts
4. Publishes them as a GitHub release tagged `v<versionName>`, with notes taken from the matching
   section of [`CHANGELOG.md`](CHANGELOG.md)

Pushes to a `feature/**` branch run the same build and publish a **pre-release** tagged
`v<versionName>-pre` instead, so a branch can be tried on a phone before it lands on `main`.
Draft builds are signed with the same key, so they update in place like a release.

Each change bumps `versionCode` / `versionName` in `app/build.gradle.kts`, so a new APK appears for
every release. The latest run is on the [Actions](https://github.com/HikaruIchijyo/Osler/actions) page.

## Project layout

```
app/src/main/java/com/osler/app/
├── OslerApp.kt              navigation graph, app state, import handling
├── MainActivity.kt          single activity, edge-to-edge
├── data/                    packs, progress, SRS, study store, backup, exports
│   ├── PackRepository.kt    read-only queries over a pack's SQLite database
│   ├── PackCatalog.kt       installed packs and their question counts
│   ├── ProgressStore.kt     answered / correct / incorrect + spaced repetition
│   ├── StudyStore.kt        bookmarks, highlights, notes
│   ├── StudyBackup.kt       builds the JSON snapshot and the encrypted .zip container
│   ├── OslerDb.kt           versioned local SQLite DB (QOTD/Doctordle/achievements state)
│   ├── BackupCrypto.kt      encrypted backup container (AES-256-GCM, Keystore or passphrase)
│   ├── QuestionExport.kt    ASCII/letter/slug formatting shared by the exporters
│   ├── PdfExport.kt         dependency-free PDF 1.4 writer
│   ├── AnkiExport.kt        Anki plain-text deck writer
│   └── Calculators.kt       35 clinical calculators
└── ui/
    ├── components/          shared cards, rows, dock, icon set
    ├── screens/             Home, Library, Q-Bank, Tools, More, Settings, readers…
    └── theme/               colour schemes, type scale, design tokens
```

## Contributing

Read [`AGENTS.md`](AGENTS.md) for contribution conventions and [`DESIGN.md`](DESIGN.md) before
changing any UI. The live feature plan is in [`PLAN.md`](PLAN.md).

Osler is built on ideas from [MingMing](https://github.com/Grung-khan/MingMing), Dr. MingMing's
open medical-resources app (AGPL-3.0). If you improve a screen or the pack format, a patch or
issue is welcome.

## Privacy

- One read-only request to GitHub's public releases API, made at launch and from *Settings → About*,
  to say when a newer version exists. It sends no study data, can be dismissed for 8 hours, and
  fails silently when offline.
- The optional AI assistant is **off by default**. If you turn it on in *Settings → AI* and add your
  own Gemini API key, asking a question sends only a bounded excerpt of the module you have open to
  Google's Gemini API. The key is encrypted in the Android Keystore and sent only to Google; the chat
  stays in memory and is discarded when you leave the screen. Several keys can be stored; when one
  hits its quota the next key takes over the same question. Models are listed from Google's models
  endpoint with your key. No AI settings, key or chat text are included in backups.
- No analytics, no accounts, no ads, no third-party SDKs that read your study data.
- Packs and study data live in the app's private storage. Apart from the two network calls above,
  the only data that leaves the app is what you export or share yourself: a PDF, an Anki deck or
  an encrypted backup (zip with AES-256-GCM).

## Roadmap

[`PLAN.md`](PLAN.md) is the single living roadmap: shipped work is marked **[SHIPPED]** and
removed from the active phases once every item is done. It covers the Doctordle daily drill,
local DB and encrypted backup work, dedup and hardening phases, plus the Modules load-time and
metadata improvements.

## Changelog

Every release is listed in [`CHANGELOG.md`](CHANGELOG.md), and the same notes appear on the
[releases page](https://github.com/HikaruIchijyo/Osler/releases). **1.0.0** adds PDF and Anki bank
export, makes Osler UI with glass the default look, and publishes full releases from the changelog
instead of pre-releases.

## License

[AGPL-3.0](LICENSE).

Bundled fonts (Inter, Merriweather) are licensed under the SIL Open Font License 1.1; notices are in
`app/src/main/assets/licenses/`. Interface patterns and pack-format ideas follow
[MingMing](https://github.com/Grung-khan/MingMing) (AGPL-3.0).
