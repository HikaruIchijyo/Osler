# Osler

A personal, offline-first medical exam-prep app for Android. Built for one thing above all: a calm, editorial reading experience that doesn't look like a flashcard app.

Kotlin · Jetpack Compose · Material 3 · single `:app` module.

## Design

The UI follows the **Clinical Editorial** system:

- **Inter** for UI, **Merriweather** for question stems and explanations only
- Tabular numerals everywhere numbers matter (scores, timers, lab values)
- Light, Dark, System (follows the phone) and AMOLED Black themes with eight accent families
- A floating pill dock on the four top-level destinations (Shelf, QBank, Tools, Settings)
- Quiet motion: short fades and small slides, all gated by the Reduce motion setting
- Cards over chrome: hairline borders, soft surfaces, generous line height
- Release builds are minified and resource-shrunk with R8

## Building

Nothing is built locally. Every push to `main` runs GitHub Actions, which:

1. Builds `assembleDebug` and a signed `assembleRelease`
2. Uploads both APKs as workflow artifacts
3. Publishes them to a GitHub **pre-release** tagged `v<versionName>`

Grab the APK from the [Releases](https://github.com/HikaruIchijyo/MedOsPersonal/releases) page. Release APKs are signed with a keystore stored only in GitHub Actions secrets, so each build updates the previous one in place.

| | |
|---|---|
| Package | `com.osler.app` |
| Version | 0.1.0 (versionCode 1) |
| minSdk | 26 |
| compileSdk / targetSdk | 35 |
| JDK | 17 |

## Import format

Osler imports resource packs: a zip containing `manifest.json` plus a `media/` folder, using the `Questions` / `Answers` / `Subjects` / `Systems` schema. The compat layer detects the schema on import and maps it to Osler's own models.

## Status

Phase 0 — UI shell, theme, fonts, persistence (DataStore), and CI release pipeline. Screens run on sample data; the pack reader, real question bank and calculator registry land in Phase 1.

## License

AGPL-3.0. See [LICENSE](LICENSE). Bundled fonts (Inter, Merriweather) are SIL Open Font License 1.1; notices are in `app/src/main/assets/licenses/`. Portions of the UI derive from MedOsArchive (MIT); its notice is retained.
