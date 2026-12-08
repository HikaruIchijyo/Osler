<p align="center">
  <img src="docs/logo.png" width="128" height="128" alt="Osler logo">
</p>

<h1 align="center">Osler</h1>

<p align="center">
  A personal, offline-first medical exam-prep app for Android.<br>
  A calm, editorial reading experience that doesn't look like a flashcard app.
</p>

<p align="center">
  <a href="https://github.com/HikaruIchijyo/Osler/actions/workflows/build.yml"><img src="https://github.com/HikaruIchijyo/Osler/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <a href="https://github.com/HikaruIchijyo/Osler/releases"><img src="https://img.shields.io/github/v/release/HikaruIchijyo/Osler?include_prereleases&label=release&color=0F766E" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0-6D4AE0" alt="License: AGPL-3.0"></a>
</p>

Kotlin · Jetpack Compose · Material 3 · single `:app` module.

## Design

The UI follows the **Clinical Editorial** system:

- **Inter** for UI, **Merriweather** for question stems and explanations only
- Tabular numerals everywhere numbers matter (scores, timers, lab values)
- Light, Dark, System (follows the phone) and AMOLED Black themes with eight accent families
- A floating pill dock on the four top-level destinations (Shelf, QBank, Tools, More)
- Quiet motion: short fades and small slides, all gated by the Reduce motion setting
- Cards over chrome: hairline borders, soft surfaces, generous line height
- Release builds are minified and resource-shrunk with R8

## Features

- **Question bank** — packs grouped into families (e.g. FCPS → FCPS Ethics, FCPS Pathology), multi-select subjects and systems with a floating start bar, Clinical and Compact layouts, question bookmarks and private notes
- **Flashcards** — flip, shuffle, bookmark
- **Library** — table of contents, search, reader, bookmarks and notes, for article, Lexidocs, UpToDate and VisualDX style packs
- **Tools** — 35 offline clinical calculators, grouped and searchable; every value is computed on the device
- **Modules** — switch any installed pack off without deleting it; it disappears from Shelf, QBank and Library
- **Import** — pick one or several packs in the app, or share/open packs straight from Telegram or a file manager
- **More** — a hub for Modules, Import and Settings, with room for more screens
- **Settings** — theme, accent, dynamic colour, haptics, reduce motion, question-bank style

## Building

Nothing is built locally. Every push to `main` runs GitHub Actions, which:

1. Builds `assembleDebug` and a signed `assembleRelease`
2. Uploads both APKs as workflow artifacts
3. Publishes them to a GitHub **pre-release** tagged `v<versionName>`

Grab the APK from the [Releases](https://github.com/HikaruIchijyo/Osler/releases) page. Release APKs are signed with a keystore stored only in GitHub Actions secrets, so each build updates the previous one in place.

| | |
|---|---|
| Package | `com.osler.app` |
| Version | 0.1.14 (versionCode 15) |
| minSdk | 26 |
| compileSdk / targetSdk | 35 |
| JDK | 17 |

## Import format

Osler imports resource packs: a zip containing `manifest.json` plus a `media/` folder, using the `Questions` / `Answers` / `Subjects` / `Systems` schema. The compat layer detects the schema on import and maps it to Osler's own models. Packs are unpacked under `files/packs/<resourceId>/`; nothing is bundled with the app.

## Status

**Shipped:** the Clinical Editorial UI (Shelf / QBank / Tools / More), Light / Dark / System / AMOLED themes, bundled Inter + Merriweather, persisted settings, R8 release builds, the GitHub Actions pre-release pipeline, the real pack and import layer, question sessions with floating Submit/Cancel controls and results, family grouping, multi-select subjects and systems, batch import, flashcards, the library reader, 35 calculators, module switches, and importing packs from Telegram.

## License

AGPL-3.0. See [LICENSE](LICENSE). Bundled fonts (Inter, Merriweather) are SIL Open Font License 1.1; notices are in `app/src/main/assets/licenses/`. Portions of the UI derive from MedOsArchive (MIT); its notice is retained.
