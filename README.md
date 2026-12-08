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

**Shipped in v0.1.0:** rebrand to Osler, the Clinical Editorial UI shell (Shelf / QBank / Tools / Settings), Light / Dark / System (follows the phone) / AMOLED themes, bundled Inter + Merriweather fonts, persisted settings (DataStore), R8 minified + resource-shrunk release builds, and the GitHub Actions pre-release pipeline.

**Phase 2 shipped:** the real pack layer — `PackStore` discovers installed packs under `files/packs/*/manifest.json` and parses them via kotlinx JSON; the QBank screen sources its bank list from installed packs, falling back to sample data.

**Phase 3 shipped:** the real import flow — the Import screen picks a pack via the document picker and unpacks it into the pack store with `ZipInputStream`.

**Next:** real question-bank sessions (pack SQLite → questions → answers → results) and the clinical calculator registry / evaluator wired into the Tools screen. Screens still render built-in sample data until those land.

## License

AGPL-3.0. See [LICENSE](LICENSE). Bundled fonts (Inter, Merriweather) are SIL Open Font License 1.1; notices are in `app/src/main/assets/licenses/`. Portions of the UI derive from MedOsArchive (MIT); its notice is retained.
