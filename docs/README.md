# Osler Packs

Osler is an offline study app. It ships without medical content and reads
**packs**: folders containing a `manifest.json`, a cover icon, and (for most
packs) a SQLite database. A pack can add a question bank, a flashcard deck,
an article/reference library, a drug reference, a VisualDx workflow, or a
PDF/EPUB book.

This folder is a builder's reference for the pack formats Osler understands.
It is written from the app's reader code (pack store, catalog, repository,
and VisualDx/calculator screens), not from a separate specification. Where a
format overlaps with MingMing packs, the differences are called out so an
existing pack can be adapted without guesswork.

## Documents

- [Question bank schema](schema-qbank.md) — `Questions`, `Answers`, `Subjects`, `Systems`
- [Flashcard schema](schema-flashcard.md) — qbank-shaped decks with `question` / `explanation`
- [Article library schema](schema-article.md) — `Docs` + `TOC`, search, reader behavior, fallback library tables
- [Lexi-Drugs schema](schema-lexidocs.md) — `chapter` / `document` / `field` drug references
- [VisualDX schema](schema-visualdx.md) — `VisualDX.db` plus workflow JSON and image assets
- [Calculator schema](schema-calculator.md) — the bundled Lexi calculator database
- [Doctordle schema](schema-doctordle.md) — offline diagnosis-guess game (diagnosis master + case records, scrape-friendly) (not a general import format)

## Where packs live

Osler is local-only. There is no remote catalog and no account sign-in to
install a pack. Imported packs are extracted into the app's private storage:

```
/data/user/0/com.osler.app/files/packs/<folder>/
  manifest.json
  icon.png
  <database>.db or <database>.sqlite
  ...media and other files...
```

The app finds packs by scanning the non-hidden folders under `files/packs/`
for a `manifest.json`. A folder without a readable `manifest.json` is not a
pack. Installed packs are listed by title (case-insensitive).

You normally add packs through Osler's **Import** screen. On a development
device you can also place an unzipped pack folder into `files/packs/`; the
next catalog scan picks it up.

## What a pack looks like

A pack is one folder. Everything the pack needs — manifest, icon, database,
JSON configs, images — belongs at that folder level or below it.

```
my-pack/
  manifest.json          required for Osler to see or import the pack
  icon.png               optional cover icon
  my-pack.db             SQLite database (name is chosen by manifest or discovered)
  media/                 optional assets (how they are used depends on the pack format)
```

The same folder can be distributed as a ZIP. Keep the folder as the archive's
single top-level folder:

```
my-pack.zip
  my-pack/
    manifest.json
    icon.png
    my-pack.db
    media/
```

### Import and archive rules

- The Import picker accepts files whose names end in `.zip` or `.osler`
  (case-insensitive), but the archive is read as a ZIP stream. Use a normal
  ZIP with a `.zip` extension unless you have a specific reason not to.
- Archive entry names may use `/` or Windows `\`. Directory entries are
  skipped; paths are made relative.
- Osler looks for `manifest.json` at the archive root, then in a direct child
  folder, then recursively in subfolders. In practice, use one top-level
  folder: the installer moves the directory that contains `manifest.json`
  into the library. Files sitting beside that directory are left behind. In
  particular, a manifest at the archive root uses the whole archive, while a
  manifest inside `my-pack/` only installs the contents of `my-pack/`.
- The install folder name comes from the manifest id after sanitising:
  trim whitespace, replace every character outside `A-Z a-z 0-9 . _ -` with
  `_`, trim leading/trailing `.` and `_`, and cap at 64 characters. If that
  leaves nothing, import fails with `The pack has no id`.
- Import never merges into an existing install. If the sanitised destination
  folder already exists and contains a readable manifest, import stops with
  an "already installed" result unless the user chooses **Replace**. Replace
  deletes the old folder first. If the destination folder exists but has no
  readable manifest, it is overwritten.
- After installing, Osler checks that question-bank and flashcard packs have
  a database. A pack whose manifest `type` is blank is also treated as needing
  a database. If no `.db` or `.sqlite` file is found, the new folder is
  deleted and import fails with `The pack is missing its database file`.
- Library packs with a non-blank, non-qbank/non-flashcard `type` are allowed
  to install without a database (for example PDF/EPUB books).
- Every installed database that Osler discovers is normalised once: it is
  opened read-write, `PRAGMA wal_checkpoint(TRUNCATE)` is attempted,
  `PRAGMA journal_mode=DELETE` is attempted, and leftover `-wal` / `-shm`
  files are deleted. A normalisation failure is logged and does not abort the
  install. Ship a clean, checkpointed database anyway.

Import errors you may see, verbatim:

| Message | Meaning |
|---|---|
| `That file is empty` | The archive contained no files (only folders, or a zero-entry ZIP). |
| `The pack contains an unsafe file path` | An extracted file resolved outside the temporary extraction folder. |
| `No manifest.json found — is this an Osler pack?` | No manifest at root, one level down, or anywhere below it. |
| `The pack's manifest.json couldn't be read` | The manifest exists but is not valid JSON or not a JSON object. |
| `The pack has no id` | Sanitising the id left an empty folder name. |
| `The pack is missing its database file` | A qbank/flashcard/blank-type pack has no `.db`/`.sqlite` database. |

A failed import cleans up its temporary extraction folder. A failure after
the destination folder was created deletes that new folder when the missing
database check fails.

## `manifest.json`

The manifest is a JSON object. Osler's parser is lenient: it ignores unknown
keys, accepts JSON with comments/trailing commas, and falls back to defaults
for missing fields. The fields it actually reads are small:

| Field | Aliases (first non-blank wins) | Use |
|---|---|---|
| id | `id`, `resourceId` | Source of the install folder name after sanitising. Falls back to the folder name. |
| title | `title`, `displayName`, `name` | Display name on cards and shelves. Falls back to the folder name. |
| type | `type` | Selects how the pack is classified and routed. See [Pack types](#pack-types-and-routing). |
| version | `version` | Stored in pack info; not used by readers. |
| database | `primaryDb`, `db`, `database` | Preferred SQLite filename. If that file is absent, Osler falls back to the first `.db`/`.sqlite` file directly in the pack folder. |
| database fallback | `files` | If no database field is set, the first string in `files` ending in `.db` becomes the database name. This fallback does **not** look for `.sqlite` entries. |
| installed date | `installed_at`, `installedAt`, `packagedAt` | Informational string. |
| icon | — | **Ignored.** Osler discovers the icon by filename only. |

Keys such as `description`, `publisher`, `tags`, `adapter`, `icon`,
`manifestVersion`, `searchDb`, `sizeBytes`, and `metaScheme` are not read by
the current importer or repository. They are harmless and help keep a pack
compatible with MingMing. In particular, Osler does not switch behaviour on
`adapter`; it uses `type`, table names, and, for screen routing, keyword
matching on the title/id/folder/type (see below).

### Minimal manifest

```json
{
  "id": "my-pack",
  "title": "My Pack",
  "type": "library",
  "version": "1.0",
  "primaryDb": "my-pack.db"
}
```

### MingMing-shaped manifest

This is also accepted by Osler. Keep `resourceId` equal to the top-level
folder name and `primaryDb` pointing at a real file if the same archive is
shared with MingMing.

```json
{
  "manifestVersion": 1,
  "resourceId": "my-pack",
  "displayName": "My Pack",
  "description": "What this pack contains",
  "type": "library",
  "publisher": "Publisher",
  "adapter": "article",
  "version": "2026.1",
  "packagedAt": "2026-10-20T12:48:29+00:00",
  "icon": "icon.png",
  "tags": ["Reference"],
  "primaryDb": "my-pack.db",
  "files": ["my-pack.db", "media/"]
}
```

Osler does not enforce `manifestVersion`, does not compare `resourceId` with
the archive folder name, and does not verify `files` against the archive.
Those are MingMing rules. For Osler, the only naming rule that matters is
that the install folder is the sanitised id, and the sanitised id must not be
blank.

### Icon discovery

An icon is optional. Osler looks in the pack folder, in this order:

1. `icon.png`
2. `icon.jpg`
3. `icon.jpeg`
4. `icon.webp`
5. Any other file whose name without its extension equals `icon`
   (case-insensitive), e.g. `ICON.gif`

Icon discovery is by real filename, not by `manifest.icon`. `icon.png` is the
portable choice.

### Database discovery

The reader calls the same lookup for every pack operation:

1. If the manifest supplied a database name (`primaryDb` / `db` / `database`
   / first `.db` in `files`), use that file if it exists directly inside the
   pack folder.
2. Otherwise use the first direct child file whose name ends in `.db` or
   `.sqlite` (case-insensitive), in filesystem listing order.

Consequences for builders:

- Prefer one obvious database with an explicit `primaryDb` in the manifest.
- Only `.db` and `.sqlite` are recognised by the reader's fallback. A
  database named `.sqlite3`, `.bin`, `.db3`, or similar is invisible unless a
  manifest field names it exactly — and even then, the database check for
  qbank/flashcard packs uses the same lookup, which requires the chosen file
  to exist. Name the file `something.db` or `something.sqlite`.
- Database files are opened read-write when possible (so SQLite can replay a
  shipped WAL) and read-only otherwise. Every repository call opens and
  closes the database; no connection is held between calls.
- The catalog caches question/subject/system counts per install folder and
  invalidates the entry when the database's modification time or size
  changes. Import clears the cache.
- If the chosen database is missing or cannot be opened, list/count queries
  return empty/zero and article/monograph readers show a failure message
  instead of crashing.

## Pack types and routing

Osler derives a `PackKind` from the manifest `type` first, and only sniffs the
database's tables when the type is missing or unrecognised.

| Manifest `type` (case-insensitive) | Pack kind | Import requires a database? |
|---|---|---|
| `qbank`, `q-bank`, `quiz`, `mcq` | QBank | Yes |
| `flashcard`, `flashcards`, `cards` | Flashcards | Yes |
| `article`, `library`, `uptodate`, `lexidocs`, `visualdx`, `notes` | Library | No |
| `pdf`, `epub`, `book`, anything else, or missing | Table sniff: Library if the database has `Docs` or `TOC`; else QBank if it has `Questions`; else Other | Yes only while `type` is blank |

More explicitly, when the type is not one of the recognised values above,
Osler reads table names and picks:

- `Docs` or `TOC` present → Library
- otherwise `Questions` present → QBank
- otherwise → Other

The `Questions` check is not a separate flashcard path: the flashcard test
there is effectively unreachable because a `type` of `flashcard` has already
returned above. A `Questions` table with a blank/unknown type is classified
as a question bank.

That table is only classification. The actual reader is selected from the
tables in the database, so a single Library pack can be read by any of the
schema readers below depending on what its database contains. See each
schema document for the exact table signatures.

### Where a pack appears

- **QBank packs** open in the question-bank screens.
- **Flashcard packs** open in the flashcard player.
- **Library packs** are the broad clinical/reference group. The Clinical hub
  lists every Library-kind pack except calculator packs, using title/id/
  folder/type keyword checks:
  - visualdx: title, id, or folder contains `visualdx` or `visual dx`;
  - drugs: title, id, folder, or type contains `drug`, `micromedex`, `lexidrug`,
    `pharmac`, or `sanford`, and is not a calculator pack;
  - otherwise: an ordinary reference library.
  - A calculator pack is one whose combined title/id/folder/type contains
    `lexicom`, or contains both `lexi` and `calc`; it is excluded from the
    Clinical hub. (The calculator DB itself is bundled, not imported — see
    [schema-calculator.md](schema-calculator.md).)
- The **Library home** shelf shows only PDF/EPUB books. It filters installed
  rows to `PackKind.Library` and then accepts a row when `type` is `pdf`,
  `epub`, or `book`, **or** when the pack has no root `.db`/`.sqlite` database
  (and no `.db`/`.sqlite` `primaryDb`) and has a `.pdf`/`.epub` file within
  three folder levels. Note that `pdf`, `epub`, and `book` are not special
  `type` values in the kind table above: a pure PDF pack with no database
  and `type: "pdf"` is classified as Other, not Library. For a no-database
  PDF/EPUB pack to reach the shelf, use a recognised Library type such as
  `type: "library"` (which also satisfies the import check because a
  non-blank library type does not require a database). If it ships a database
  with `Docs` or `TOC`, its type can be anything recognised or sniffed as
  Library. Other Library packs are reached from Clinical and the shelves.

Keyword checks use the pack's **title, id, folder name, type** — not its
description, tags, or MingMing `adapter`. A drug database with an unrelated
title may be classified as an ordinary clinical library and miss the drug UI.

## HTML and text cleaning

Most database text fields are cleaned before display: titles, question stems,
explanations, answers, article bodies, drug sections, and VisualDx labels.
The cleaner is a small tag stripper, not a browser engine:

- Fast path: strings with no `<` and no `&` only normalise spaces/tabs on each
  line, collapse runs of blank lines to one blank line, and trim.
- `<br>` becomes a newline; `<li>` becomes a newline and `• `; `</li>`,
  `</tr>`, block openings and block closings become newlines; table cells
  (`td`/`th`) become two spaces.
- All other tags are removed, including `<img>`, `<a>`, and `<script>`. Link
  text survives; images do not. Do not depend on CSS, classes, or inline
  styles in ordinary text fields.
- Common named entities (`&nbsp;`, `&amp;`, `&rsquo;`, `&mdash;`, `&deg;`,
  `&reg;`, etc.) and decimal/hex numeric entities are decoded. Unknown named
  entities are left as-is.
- Runs of spaces/tabs are collapsed, three or more newlines collapse to two,
  and the result is trimmed.

Because block tags are turned into line breaks, write ordinary `<p>`, `<ul>`,
`<li>`, `<table>`, and `<br>` markup. For guaranteed section breaks, emit a
blank line (`\n\n`) between blocks in the stored text or use separate fields.

## Pack-building checklist

1. Pick the schema that matches what you are shipping:
   [qbank](schema-qbank.md), [flashcards](schema-flashcard.md),
   [article library](schema-article.md), [Lexi-Drugs](schema-lexidocs.md),
   [VisualDX](schema-visualdx.md), or a PDF/EPUB library.
2. Build a clean SQLite database. Use `.db` or `.sqlite`, avoid uncheckpointed
   WAL journals, and name the file in `primaryDb`.
3. Keep the required tables and columns exactly as named. SQLite identifiers
   are case-insensitive, but the reader selects specific column names.
4. Add a `manifest.json` with at least `id`, `title`, `type`, and `primaryDb`.
   Use the exact type values in [Pack types and routing](#pack-types-and-routing)
   rather than relying on table sniffing or keyword matching.
5. Add `icon.png` (square, optional) beside the manifest.
6. For VisualDX, put `VisualDX.db`, `focusAreaList.json`, `modules/`, body
   location configs, and `Medium/` image files in the same pack folder as the
   manifest. For other pack types, keep any assets in clear relative folders.
7. Verify with the SQL in the relevant schema doc, then zip the **pack folder**
   (not just its contents) so the archive has one top-level folder.
8. Import through Osler and open the pack. Confirm the expected screen,
   browser/search results, and a sample article/question/monograph/diagnosis.
9. Do not commit or upload third-party copyrighted content you do not have
   rights to distribute.

## MingMing compatibility notes

A well-formed MingMing pack usually imports in Osler with few or no changes,
but Osler is not a drop-in implementation of MingMing's loader. The main
differences are:

- **Manifest rules are lenient.** Osler ignores `manifestVersion`,
  `adapter`, `description`, `publisher`, `tags`, `icon`, `searchDb`, and
  `files` validation. It uses `id`/`resourceId` and `title`/`displayName`/
  `name` aliases.
- **Routing is by `type` and tables, not `adapter`.** Both `type: "library"`
  with `adapter: "lexi-drugs"` and `type: "library"` with `adapter: "article"`
  classify as Library; the database's `chapter`/`document`/`field`, `TOC`/
  `Docs`, or `Diagnoses` tables select the reader.
- **Database discovery is narrower.** Osler looks for `.db`/`.sqlite` (or an
  explicit manifest name that exists). Prefer `.db` and set `primaryDb`.
- **No on-demand search index for plain `Docs` libraries.** Osler uses a
  shipped `Search` table or `toc_fts` if present, then falls back to `LIKE`
  queries over `Docs`/`document`/`Diagnoses`. A plain library still searches,
  but large databases pay for the scan.
- **The article reader is native.** It shows cleaned plain text split into
  sections; HTML/CSS/JS bespoke layouts are not rendered.
- **Lexi monographs support two layouts.** A whole-monograph field
  (`fieldtype_id = 14` over 2,000 characters with multiple `<div id="…">`
  sections) is split by div id and labelled/ordered from a built-in map.
  Per-field monographs are labelled and ordered from `viewfield` when
  present. `view` is not queried.
- **Flashcards do not use `Answers`.** Front is `Questions.question`, back is
  `Questions.explanation`.
- **QBank extras are ignored.** Linked-set columns such as `parentQId` and
  `questionType`, flags/logs, and separate qbank search tables are not read
  by the current question reader.
- **VisualDX is a native workflow**, not a generic library. The screen opens
  `VisualDX.db` by hardcoded name regardless of `primaryDb`, and reads the
  JSON configs and `Medium/` assets described in
  [schema-visualdx.md](schema-visualdx.md).
- **Calculators are bundled only.** A `calc.sqlite` inside an imported pack
  is not wired to the calculator repository. See
  [schema-calculator.md](schema-calculator.md).
- **The old `local-databases/` folder is not used.** Osler's own install
  directory is `files/packs/`; packs are added through Import or by placing
  unzipped pack folders there on a development device.

## Schema documents

| Format | Start here | Key tables |
|---|---|---|
| Question bank | [schema-qbank.md](schema-qbank.md) | `Questions`, `Answers`, `Subjects`, `Systems` |
| Flashcards | [schema-flashcard.md](schema-flashcard.md) | `Questions` (`question` = front, `explanation` = back), `Subjects` |
| Article/reference library | [schema-article.md](schema-article.md) | `Docs`, `TOC`, optional `Search` / `toc_fts`; fallback `document`/`field` and `Diagnoses`/`Documents` |
| Drug reference (Lexi-style) | [schema-lexidocs.md](schema-lexidocs.md) | `chapter`, `document`, `field`, optional `viewfield` / `indexitem*` |
| VisualDx | [schema-visualdx.md](schema-visualdx.md) | `VisualDX.db` tables plus JSON and image folders |
| Calculator | [schema-calculator.md](schema-calculator.md) | Bundled `lexi_calc.sqlite` (`chapter`, `document`, `field`, `indexitem*`) |
