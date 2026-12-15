# VisualDX Schema

A VisualDX pack is a Library-kind pack (`type: "library"`) that ships
`VisualDX.db`, a `focusAreaList.json`, one JSON module per focus area, optional
body-location configs, and image folders. Unlike a generic article library,
the VisualDX screen is a native workflow: choose a focus area → optionally pick
body regions/distribution → select findings and answer key questions → build a
ranked differential → open a diagnosis with images and clinical sections. The
same database also has a column-based browse/search fallback through the
generic library reader.

Related docs: [Packs overview](README.md) · [Article Library Schema](schema-article.md) ·
[Lexi-Drugs Schema](schema-lexidocs.md)

## Routing and naming requirements

1. **Pack kind must be Library.** Use `"type": "library"` in the manifest (any
   recognised Library type works; `library` is the safe default). Osler ignores
   a MingMing `"adapter": "visualdx"` value.
2. **VisualDX screen routing is keyword based.** The Clinical hub's
   `isVisualDx` check looks only at the pack's title, id, and folder name
   (not `type` or the DB contents) for the substring `visualdx` or
   `visual dx`, case-insensitively. Import's quick-action heuristic also checks
   `type` in addition to those three fields. Use a title like
   `VisualDX Clinical Dermatology` and/or an id/folder containing `visualdx` so
   the Clinical tile opens the native VisualDX screen.
3. If the keyword check misses, the pack still installs as an ordinary
   Library tile and opens the generic `LibraryScreen`. That fallback lists
   `Diagnoses` rows by `dName` and assembles a diagnosis body from
   `DiagnosesModules`, `Documents`, `Images`, and optional `Modules`/`Fields`
   (see [Generic-library fallback](#generic-library-fallback)). It does **not**
   run the focus-area/findings workflow.
4. **`VisualDX.db` is hardcoded in the VisualDX screen.** Every workflow query
   opens `<pack folder>/VisualDX.db` read-only regardless of the manifest's
   `primaryDb`. Set `primaryDb` to `VisualDX.db` as well so the repository's
   own database discovery and any generic-library path use the same file.

Example manifest:

```json
{
  "id": "visualdx-core",
  "title": "VisualDX Clinical Dermatology",
  "type": "library",
  "version": "2025",
  "primaryDb": "VisualDX.db"
}
```

A MingMing-shaped manifest with `resourceId`, `displayName`, `adapter`,
`searchDb`, `files`, etc. is accepted; Osler only reads the usual manifest
aliases and selects the pack database by discovery. Extra databases (such as
`fcontentsearch.db`) are ignored unless they are the discovered primary DB.

## Folder layout

```
visualdx-core/
  manifest.json                required
  icon.png                     optional cover icon
  VisualDX.db                  required by VisualDx screen (exact filename)
  focusAreaList.json           required for the focus picker (root JSON array)
  modules/
    <moduleId>.json            required for each selectable moduleId
  BodyLocation/
    <loc>/info.json            optional body-region config (checked first)
    <loc>/info.js              optional JS-wrapped body config
    <loc>.json                 optional body config
    <loc>/config.json          optional body config
    ...body images (not shown by the current Body step)...
  Icons/                       lesion/distribution finding thumbnails
  Medium/
    <imageId>.jpg              diagnosis detail images (exact name/extension)
  ...optional media/assets...
```

Paths are relative to the pack folder. The workflow screen trims a leading
`/` or `\` from image paths in JSON, so both `/Icons/foo.jpg` and
`Icons/foo.jpg` work when the file exists under the pack folder. If the direct
path is missing, finding-card images try the file's basename in
`Icons/`, `icons/`, `images/`, `Medium/`, `media/`, and `assets/`.

## JSON configuration

The JSON readers use Android's `org.json` objects. Parse failures for
`focusAreaList.json` surface as a load error; parse failures for a module or
body config are handled more quietly (empty module / no body step) as
described below.

### `focusAreaList.json`

A JSON array of nodes. Each node is an object:

```json
[
  {
    "name": "Adult Skin",
    "moduleId": -1,
    "bodyLocation": "",
    "children": [
      {
        "name": "Multiple Lesions or Rash",
        "moduleId": 7,
        "bodyLocation": "bl_adultMale",
        "children": []
      },
      {
        "name": "Single Lesion or Growth",
        "moduleId": 11,
        "bodyLocation": "bl_adultMale",
        "children": []
      }
    ]
  }
]
```

| Key | Read as | Notes |
|---|---|---|
| `name` | string | Display title of the group or focus area. |
| `moduleId` | int, default `-1` | Nodes with `moduleId > 0` are selectable and load `modules/<moduleId>.json`. Non-positive ids are group-only headers. |
| `bodyLocation` | string | Used to find a body config and as secondary text/filter text under the focus name. Empty means no body step. On a non-compact leaf row the UI shows the value with a leading `bl_` removed, underscores replaced by spaces, and the first character title-cased. |
| `children` | array of nodes | Recursive. Missing/invalid children become an empty list. |
| `icon` | string | Ignored by Osler. |

How the focus picker uses the tree:

- The root list is rendered with emoji/icon chips and an expandable module
  count. A root node with `moduleId > 0` and no children is a plain leaf row
  that opens its module; any other root node is a collapsible group.
- Expanding a group shows an `All <name>` row when the group itself has
  `moduleId > 0` (it opens the parent module), followed by each child. A child
  that has children and `moduleId <= 0` is a nested collapsible group; every
  other child is a leaf row. In particular, a nested child with children and
  `moduleId > 0` opens its own module directly and is not expanded in the
  picker.
- `leafFocuses()` drives the search filter: a node with `moduleId > 0`
  contributes itself (without its children, keeping its own name, not
  `All <name>`) plus any descendant leaves; a node with `moduleId <= 0`
  contributes only descendant leaves.
- Typing in the focus search box filters flattened leaves by `name` or
  `bodyLocation` (case-insensitive substring). Tapping a row calls
  `openFocus(focus)`, which loads `modules/<moduleId>.json` and the body config
  and then goes to the Body step (if the config has regions/distribution) or
  directly to the Findings step.
- If `focusAreaList.json` is missing, the picker uses an empty list. Because
  the Focus screen shows a loading spinner whenever the list is empty and
  there is no error, a missing focus list looks like it is stuck loading —
  ship a valid non-empty array. Malformed JSON raises a load error and shows
  the "Something went wrong" card.
- A module JSON file that is missing or fails to parse in `loadModule`
  produces an empty module (the Findings step then shows "No findings/questions
  found for this focus area." and search still works).

### `modules/<moduleId>.json`

One JSON object per module id:

```json
{
  "visualFindingIconImageList": [
    {
      "findingId": 3021,
      "name": "Macule",
      "imageName": "/Icons/maculeNotOver.jpg",
      "mouseoverImageName": "/Icons/maculeOver.jpg",
      "childIcons": [
        {
          "findingId": 3022,
          "shortName": "Hypopigmented macule",
          "imageName": "/Icons/maculeChild.jpg"
        }
      ]
    }
  ],
  "distributionFindingIconImageList": [
    { "findingId": 20192, "name": "Widespread", "imageName": "/Icons/widespread.jpg" }
  ],
  "keyQuestionList": [
    {
      "title": "Is the lesion raised?",
      "type": "radiogroup",
      "options": [
        { "findingId": 9101, "name": "Flat" },
        { "findingId": 9102, "name": "Raised" }
      ]
    }
  ]
}
```

**Finding lists**

- Lesion list key: `visualFindingIconImageList`, falling back to
  `lesionFindingIconImageList` only when the first is absent/empty.
- Distribution list key: `distributionFindingIconImageList`.
- A finding object is parsed as:

| Key | Read as | Notes |
|---|---|---|
| `name` | string | Preferred display name. Falls back to `shortName`, then the fallback name argument (normally empty). After loading, names may be overridden from `Findings` (see [Name resolution](#name-resolution)). |
| `shortName` | string | Used if `name` is blank. |
| `findingId` | int | Preferred id. Falls back to `id`; if neither exists, `-1`. Only ids `> 0` can be selected. |
| `id` | int | Fallback for `findingId`. |
| `imageName` | string | Preferred thumbnail path; falls back to `icon` if blank. |
| `icon` | string | Fallback for `imageName`. |
| `mouseoverImageName` | string | Used for the card image only when `imageName` is blank. Mouseover itself is not an interaction. |
| `childIcons` | array | Child finding objects, parsed with the same shape. Falls back to `children` if `childIcons` is absent. |
| `children` | array | Fallback child list. |
| anything else (`imageId`, `mouseoverImageId`, ...) | — | Ignored. |

For lesion findings with children: the parent card shows "N subtypes"; its
child cards appear (indented, compact) only after the parent has been
selected. Selecting the parent adds the parent's id; tapping a child adds or
removes the child's id separately.

**Key questions**

`keyQuestionList` is an array of question objects:

| Key | Read as | Notes |
|---|---|---|
| `title` | string | Preferred title. Falls back to `question`, then `name`. A question is dropped only if both its title is blank and its options list is empty. |
| `type` | string | If the `type` key is absent, `org.json.OptString` supplies `"radiogroup"` only when the object has an `options` key; otherwise `"checkbox"`. Note this checks the literal `"options"` key, so a question using `"findings"` or `"answers"` without an explicit `type` defaults to checkbox. |
| `findings` / `options` / `answers` | array | Checked in that order; the first present array is the option list. Each element is parsed as a finding object (`name`/`shortName`, `findingId`/`id`, images, children). |

UI rules for questions:

- A `type` equal (case-insensitive) to `radiogroup` or `radio` is shown as
  "Choose one" with radio buttons. Any other `type` is "Choose all that
  apply" with checkboxes.
- Radio selections are stored in a map keyed by the **question title**, so two
  radio questions with the same title share one answer slot; keep titles unique.
  Selecting another option replaces that title's answer. Answer values are
  option finding ids.
- Checkbox selections are stored in one set of option finding ids shared
  across all checkbox questions; duplicate option ids toggle together.
  Option ids must be `> 0` to be selectable and to enter the differential.
- Option children are not displayed as nested choices in the question card;
  only the option row itself is. Put selectable findings directly in the
  option list.

**Filtering the Findings step**

The filter field matches lesion findings where the finding `name` or any
child's `name` contains the query (case-insensitive), distribution findings by
their `name`, and questions where the title or any option name contains it.
Filtering is UI-side only.

**Building the differential**

Every selected finding id is pooled: ids from selected body regions and
distributions (each area expands to its `findingIds`), top-level lesion
selections, selected lesion child ids, selected distribution findings,
current radio answers, and checkbox answers. If at least one id is selected,
"Build differential" runs the query in
[Differential query](#differential-query). `Clear` on the Findings step resets
lesion, distribution-finding, radio, and checkbox selections; body-area
selections are reset when a new focus is opened.

### Body-location configs

`openFocus` reads the focus node's `bodyLocation`, trims whitespace, and
removes a leading `BodyLocation/` or `bodyLocation/` prefix. If blank, there is
no Body step. Otherwise the first existing file from this list is used:

1. `BodyLocation/<loc>/info.json`
2. `BodyLocation/<loc>/info.js`
3. `BodyLocation/<loc>.json`
4. `BodyLocation/<loc>/config.json`

The sample pack's `focusAreaList.json` points at values such as
`bl_adultMale`; make sure a matching file exists for whatever string you put
in `bodyLocation` (e.g. `BodyLocation/bl_adultMale/info.js`).

Parsing:

- The file text is trimmed. If it starts with `{` or `[`, it is passed
  directly to `JSONObject`. Otherwise the parser takes the substring from the
  first `{` through the last `}` (so a JS assignment like
  `var bodyConfig = { ... };` works as long as the braces enclose one object).
  The extracted text must parse as a JSON object; arrays or non-object files
  fail and are ignored (`loadBodyConfig` returns null).
- Region key: `bodyLocation`, falling back to `regions` if `bodyLocation` is
  absent/empty.
- Distribution key: `bodyDistribution`, falling back to `distribution`.
- Each area object is parsed as:
  - `title` (fallback `name`, then `imageName`): pill label. In the UI the
    pill falls back to `imageName` again if the selected label is blank.
  - `imageName`: stored but **not drawn** by the current Body step. Pills are
    text-only.
  - `findingIds`: array of ints added to the area.
  - `findings`: array whose elements may be ints or objects; objects use
    `findingId` or `id`. All ids are pooled into that area.
  - ids `<= 0` are dropped. Other area keys are ignored.
- A config with at least one region or distribution area opens the Body step
  ("Where is it?"). Otherwise the focus opens directly on Findings. A
  malformed/missing config also skips the Body step.
- The Body step lets the user toggle region and distribution pills, then
  **Continue to findings** or **Skip**; both go to Findings, and selected area
  ids stay in the selection pool even after Skip. Body shape images,
  highlights, and body-shape interaction are not rendered by this screen
  despite the sample pack shipping `BodyLocation/<loc>/*.png` files.

## Database schema

`VisualDX.db` is read-only from the workflow screen. All ids are SQLite
integers; columns must be named exactly as the queries reference them even if
unused columns like `images` are ignored by the UI.

### `Findings`

Used only to override display names of findings loaded from JSON.

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Matches `findingId`/`id` in JSON. |
| `shortName` | TEXT | Preferred name; cleaned with `cleanHtml`. |
| `name` | TEXT | Fallback name column, used only when the `shortName` query fails to resolve any id in that 400-id chunk. |
| `longName`, `leaf`, `parentId`, `children`, `supportedModules` | — | Ignored by Osler. |

Name resolution runs after a module loads and before the Findings step is
shown. It collects every positive id in lesion findings (including children),
distribution findings, and question options, then queries in chunks of at most
400 ids:

```sql
SELECT id, shortName FROM Findings WHERE id IN (?, ?, ...);
-- If the shortName query yields no id for that chunk:
SELECT id, name FROM Findings WHERE id IN (?, ?, ...);
```

- Each query is wrapped in its own error handling. If `Findings` lacks
  `shortName`, that chunk's query fails and the reader tries `name` for that
  chunk. If a chunk has rows for `shortName`, even blank/cleaned-empty values,
  the `name` fallback is not run for that chunk.
- A non-blank resolved name replaces the JSON finding name; otherwise the JSON
  name (or fallback) is kept.
- If `VisualDX.db` is missing, the query fails, or no ids are positive, the
  JSON names are shown unchanged. Finding selection and differential building
  still work from JSON ids even when `Findings` is absent.

### `DiagnosesModulesFindings` — required for the differential

One row per (diagnosis-module, finding) association, with denormalized
diagnosis fields.

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Not read, but the sample table has it as primary key. |
| `diagnosesModulesId` | INTEGER | Module-diagnosis row id. This is the id passed to the detail loader and used as the UI list key. |
| `moduleId` | INTEGER | Focus-area module id; matched against the selected focus's `moduleId`. |
| `findingId` | INTEGER | Matches selected finding/option/body-area ids. |
| `diagnosisTitle` | TEXT | Display name shown in the differential; cleaned. |
| `severity` | INTEGER | Ascending tie-breaker in the differential (lower numbers sort first). Shown as `Severity N` only when `> 0`. |
| `sort` | INTEGER | Second ascending tie-breaker. |
| `images` | TEXT | Selected by the query but not read into the result model. Column must exist for the query to run. |

### Differential query

```sql
SELECT diagnosesModulesId, diagnosisTitle, severity, sort, images,
       COUNT(DISTINCT findingId) AS matchCount
  FROM DiagnosesModulesFindings
 WHERE moduleId = ?
   AND findingId IN (?, ?, ...)
 GROUP BY diagnosesModulesId
 ORDER BY matchCount DESC, severity ASC, sort ASC
 LIMIT 200;
```

Reader and UI behavior:

- Bound values are the focus `moduleId` followed by each selected finding id
  (positive ids; selection is deduplicated in a `LinkedHashSet`, then passed
  as a set whose iteration order is not guaranteed).
- `matchCount` is the number of distinct selected findings associated with
  that diagnosis-module row. Diagnosis-module rows matching at least one
  selected finding are returned, ranked by the most matched findings, then
  lower `severity`, then lower `sort`, capped at 200.
- `diagnosisTitle` comes from an arbitrary row in the grouped set (SQLite's
  bare-column aggregate choice); keep it identical across a module's rows.
- The Results screen lists each row with its title, "Match: N", and
  "· Severity N" when severity `> 0`. Tapping a result opens detail using the
  row's `diagnosesModulesId`.
- If the query succeeds with zero rows, the Results screen shows "No matching
  diagnoses found for the selected findings." and "Try fewer or different
  findings." If the table is missing or the query throws, no Results screen is
  opened: the global "Something went wrong" card appears with the caught
  error (or "Couldn't build differential."). There is no fallback query for
  differentials.
- If no findings are selected, `buildDifferential` returns without querying.

### `DiagnosesSearch` and `Diagnoses` — diagnosis search and library browse

| Table | Required columns | Use |
|---|---|---|
| `DiagnosesSearch` | `dName` (FTS column), plus `id` and whatever FTS machinery the virtual table needs | Preferred FTS search table. Any virtual table supporting `WHERE dName MATCH ?` works (the sample uses FTS4 with `prefix='2,4', tokenize=porter`). |
| `Diagnoses` | `id`, `dName` | Browse list in the generic library fallback, plain `LIKE` search fallback, and diagnosis title lookup in the library body fallback. |

Search query:

```sql
SELECT id, dName FROM DiagnosesSearch WHERE dName MATCH ? LIMIT 80;
-- with the bound query built as: q.trim() + "*"
```

- The VisualDx screen's search step has a text field and a **Search** button;
  blank input does nothing. It trims the query and only runs when non-blank.
- The FTS bound string is simply the trimmed query plus `*`; it is not quoted
  or escaped per term. Terms with FTS syntax characters can make the `MATCH`
  query fail, in which case the error is caught.
- If the `DiagnosesSearch` query fails **or returns no rows**, Osler falls
  back to:

  ```sql
  SELECT id, dName FROM Diagnoses
   WHERE dName LIKE ?
   ORDER BY dName
   LIMIT 80;
  -- bound: '%' || q.trim() || '%'
  ```

- Results are capped at 80. If `VisualDX.db` is missing, search returns empty.
- `dName` is cleaned with `cleanHtml`; rows are shown with a generic icon and
  tapping one calls the detail loader.

**Important id-space mismatch:** diagnosis search selects `id` from
`Diagnoses`/`DiagnosesSearch` (the diagnosis id), but the detail loader treats
the result's `diagnosesModulesId` field as a `DiagnosesModules` row id and
queries `Documents WHERE diagnosesModulesId = ?` and `Images WHERE
diagnosesModulesId = ?`. In the reference VisualDX database these are
different id spaces (`Diagnoses.id` such as `50016`, `DiagnosesModules.id`
such as `500169`), so a diagnosis opened from search can display an empty
detail (no clinical sections or images) even though the search hit is
correct. Differential results carry a real `diagnosesModulesId`, so they open
detail correctly. If you author a custom VisualDX-compatible database and
need search-opened details to work with the current screen, make
`Diagnoses.id` values equal the `DiagnosesModules.id` you want the detail
loader to read (for example one module per diagnosis with the module row id
set to the diagnosis id, referenced by `DiagnosesModulesFindings`), or keep
the module's `Documents`/`Images` keyed by the same id. Otherwise rely on the
differential or the generic library fallback for full diagnosis text.

### `Documents`, `Fields`, `Images` — diagnosis detail

| Table | Required columns | Use |
|---|---|---|
| `Documents` | `fieldId`, `doc`, `diagnosesModulesId` | Clinical sections for a diagnosis module. Rows ordered by `fieldId`. Blank cleaned `doc` values are skipped. |
| `Fields` | `id`, `fieldName` | Optional label map. `fieldName` is cleaned; if blank, that id maps to `Field <id>`. If the table or query fails, the loader uses the built-in label map. |
| `Images` | `diagnosesModulesId`, `imageId` | Diagnosis detail gallery. Each `imageId` is checked as `<packDir>/Medium/<imageId>.jpg`; only existing files are included. |

Detail query:

```sql
SELECT fieldId, doc FROM Documents
 WHERE diagnosesModulesId = ?
 ORDER BY fieldId;

SELECT imageId FROM Images
 WHERE diagnosesModulesId = ?
 ORDER BY imageId;
```

- `Fields` is loaded with `SELECT id, fieldName FROM Fields`; a field label
  is the `Fields` name for that `fieldId` when available, otherwise the
  built-in label for ids 1–11, otherwise `Section <id>` inside the VisualDx
  screen. Field labels in the generic-library fallback differ; see below.
- Built-in labels used by the VisualDx screen:

  | fieldId | Label |
  |---|---|
  | 1 | ICD codes |
  | 2 | Synopsis |
  | 3 | Look for |
  | 4 | Diagnostic pearls |
  | 5 | Differential diagnosis & pitfalls |
  | 6 | Best tests |
  | 7 | Management pearls |
  | 8 | Therapy |
  | 9 | References |
  | 10 | Associated findings |
  | 11 | Associated medications |

- Every image fetches a file check against `Medium/<imageId>.jpg`. The image
  table's `copyRight` column is not used on the VisualDx detail screen (the
  generic library fallback prints it). The detail screen displays at most the
  first 60 existing images in a horizontal strip.
- A diagnosis detail with no clinical sections shows "No clinical sections
  found for this diagnosis in this pack."; if no images exist, the Images
  section is omitted. If `VisualDX.db` is missing, detail returns the
  diagnosis name with no fields/images rather than an error.
- `Documents` and `Images` should be indexed by `diagnosesModulesId` for fast
  detail loads on large databases.

## Generic-library fallback

When a VisualDX-shaped pack has no VisualDX keyword in title/id/folder, it
opens through `LibraryScreen` instead. That path uses these repository rules:

### Browse list

With no `TOC`, `Docs`, or `document` table, `libraryEntries` falls back to:

```sql
SELECT id, dName FROM Diagnoses ORDER BY dName;
```

Each diagnosis row becomes an entry whose id is `Diagnoses.id` and whose
`docId` is that same id. `dName` is cleaned. The generic library UI groups
large lists (over 200 entries) with `#`/`A`–`Z` headers.

### Article body

`libraryDoc(pack, docId)` enters the `Diagnoses` path when neither `Docs` nor
`document` exists and both `Diagnoses` and `Documents` tables exist:

1. Title: `SELECT dName FROM Diagnoses WHERE id = ?` (cleaned; empty if no
   row).
2. Module rows:
   - if a `Modules` table exists:
     ```sql
     SELECT dm.id, m.longName
       FROM DiagnosesModules dm
       LEFT JOIN Modules m ON m.id = dm.moduleId
      WHERE dm.diagnosisId = ?
      ORDER BY dm.id;
     ```
   - otherwise:
     ```sql
     SELECT id, '' FROM DiagnosesModules WHERE diagnosisId = ? ORDER BY id;
     ```
   The join query is wrapped in error handling. If it produced no rows (query
   failed or empty), a fallback query is attempted:
   `SELECT id FROM DiagnosesModules WHERE diagnosisId = ? ORDER BY id LIMIT 1`.
3. Images for all module rows:
   ```sql
   SELECT diagnosesModulesId, imageId, copyRight
     FROM Images
    WHERE diagnosesModulesId IN (...)
    ORDER BY imageId;
   ```
   Blank `imageId` values are skipped. Each image is rendered as a text line:
   `Image <imageId> (Medium/<imageId>.jpg)`, with ` — <copyRight>`
   appended when the cleaned copyright is non-blank. Unlike the VisualDx
   screen detail, this path does not check whether the jpg exists and does
   not render image bitmaps.
4. For each module row in order:
   - If there are multiple module rows and the joined `longName` is non-blank,
     a `Module: <longName>` heading is emitted before that module's content
     (blank line between multiple modules). Single-module diagnoses get no
     module heading.
   - Clinical fields:
     ```sql
     SELECT fieldId, doc FROM Documents
      WHERE diagnosesModulesId = ?
      ORDER BY fieldId;
     ```
     Each non-blank cleaned `doc` gets a label line from the **hardcoded**
     1–11 map above (identical wording for 1–5, 8–11: `ICD codes`,
     `Synopsis`, `Look for`, `Diagnostic pearls`,
     `Differential diagnosis & pitfalls`, `Therapy`, `References`,
     `Associated findings`, `Associated medications`; 6 `Best tests`;
     7 `Management pearls`). `Fields` is **not** read in this path, and an
     unknown `fieldId` produces no label line (text only). This differs from
     the VisualDx screen, which prefers `Fields.fieldName` and falls back to
     `Section <id>`.
   - Its images, if any, are appended as:
     ```
     Images
     • Image <imageId> (Medium/<imageId>.jpg)[ — <copyright>]
     ```
5. The assembled body is returned trimmed. A diagnosis with no fields/images
   returns an empty body (screen shows the empty-article message), not a
   "no readable body" error.

If `Diagnoses` exists but `Documents` does not, and there is no `Docs` or
`document`, the reader throws
`This pack has no readable article body for #<docId> (source: Diagnoses).`

### Generic library search

The generic library search reaches `Diagnoses` only when neither a `Docs` nor
a `document` table exists and the earlier `Search`/`toc_fts` steps have not
already returned 60 results. `Search` and `toc_fts` run first when their
tables exist, then:

```sql
SELECT id, dName FROM Diagnoses
 WHERE dName LIKE ?
 ORDER BY dName
 LIMIT 60;
```

with `%query%` bound, for queries of at least two characters. Results carry an
empty snippet and use the cleaned `dName`. With no earlier `Search`/`toc_fts`
rows this returns at most 60; if those earlier steps already added rows, this
final query inserts via `getOrPut` without re-checking the 60-result cap, so
the combined list can exceed 60. The `Docs` and `document` branches similarly
return early and prevent the `Diagnoses` search fallback from running.

## Other tables in the reference database

The reference `VisualDX.db` also contains `Citations`, `DiagnosesSpell`,
`FindingsSearch`, `FindingsSpell`, `PatientPrints`, `Prints`, and FTS shadow
tables. Osler's current readers do not query them. They can remain in a
compatible database; `fcontentsearch.db` from the reference manifest is never
opened by the VisualDx screen. Only the tables and columns above affect
behaviour.

## Minimum viable database for the VisualDX workflow

For the focus → findings → differential → detail flow, ship at least:

```sql
CREATE TABLE Findings (
  id INTEGER PRIMARY KEY,
  shortName TEXT,
  name TEXT
);

CREATE TABLE DiagnosesModulesFindings (
  id INTEGER PRIMARY KEY,
  diagnosesModulesId INTEGER,
  moduleId INTEGER,
  findingId INTEGER,
  diagnosisTitle TEXT,
  severity INTEGER,
  sort INTEGER,
  images TEXT
);

CREATE TABLE Documents (
  id INTEGER PRIMARY KEY,
  diagnosesModulesId INTEGER,
  fieldId INTEGER,
  doc TEXT
);

CREATE TABLE Fields (
  id INTEGER PRIMARY KEY,
  fieldName TEXT
);

CREATE TABLE Images (
  id INTEGER PRIMARY KEY,
  diagnosesModulesId INTEGER,
  imageId INTEGER,
  copyRight TEXT
);
```

Add these if you want diagnosis search, generic library browse, and the
generic library fallback body:

```sql
CREATE TABLE Diagnoses (
  id INTEGER PRIMARY KEY,
  dName TEXT
);

CREATE VIRTUAL TABLE DiagnosesSearch USING fts4 (id, dName);

CREATE TABLE DiagnosesModules (
  id INTEGER PRIMARY KEY,
  diagnosisId INTEGER,
  moduleId INTEGER
);

CREATE TABLE Modules (
  id INTEGER PRIMARY KEY,
  longName TEXT
);
```

Example rows tying one module to one diagnosis and two findings:

```sql
INSERT INTO Findings (id, shortName) VALUES (3021, 'Macule'), (3022, 'Papule');
INSERT INTO Fields (id, fieldName) VALUES (2, 'Synopsis'), (3, 'Look for');
INSERT INTO Diagnoses (id, dName) VALUES (50016, 'Tinea Corporis');

INSERT INTO DiagnosesModules (id, diagnosisId, moduleId) VALUES (50016, 50016, 7);

INSERT INTO DiagnosesModulesFindings
  (diagnosesModulesId, moduleId, findingId, diagnosisTitle, severity, sort, images)
VALUES
  (50016, 7, 3021, 'Tinea Corporis', 1, 1, ''),
  (50016, 7, 3022, 'Tinea Corporis', 1, 2, '');

INSERT INTO Documents (diagnosesModulesId, fieldId, doc) VALUES
  (50016, 2, '<p>Superficial fungal infection of keratinized tissue.</p>'),
  (50016, 3, '<p>Annular plaque with central clearing.</p>');

INSERT INTO Images (diagnosesModulesId, imageId, copyRight) VALUES
  (50016, 123456, 'Example copyright');
```

Put `123456.jpg` at `Medium/123456.jpg`, a focus node in
`focusAreaList.json` with `"moduleId": 7`, a module file
`modules/7.json` referencing finding ids `3021` and `3022`, and a body config
at `BodyLocation/<bodyLocation>/info.js` with region/distribution
`findingIds`. Build a differential from finding `3021` or `3022` to see
Tinea Corporis; open it to view the labelled `Documents` sections and image.
Because `Diagnoses.id` equals `DiagnosesModules.id` in this example,
searching for `tinea` and opening the result also resolves to the same
detail rows.

## Verify

Run these against a copy of `VisualDX.db` before packaging:

```sql
-- Differential for module 7 and finding 3021:
SELECT diagnosesModulesId, diagnosisTitle, severity, sort, images,
       COUNT(DISTINCT findingId) AS matchCount
  FROM DiagnosesModulesFindings
 WHERE moduleId = 7 AND findingId IN (3021)
 GROUP BY diagnosesModulesId
 ORDER BY matchCount DESC, severity ASC, sort ASC
 LIMIT 200;

-- Detail documents and labels for a module id:
SELECT d.fieldId, IFNULL(f.fieldName, ''), length(d.doc)
  FROM Documents d LEFT JOIN Fields f ON f.id = d.fieldId
 WHERE d.diagnosesModulesId = 50016
 ORDER BY d.fieldId;

-- Images for a module id (check Medium/<imageId>.jpg exists for each):
SELECT diagnosesModulesId, imageId, copyRight
  FROM Images WHERE diagnosesModulesId = 50016 ORDER BY imageId;

-- Search smoke test:
SELECT id, dName FROM DiagnosesSearch WHERE dName MATCH 'tinea*' LIMIT 80;
SELECT id, dName FROM Diagnoses WHERE dName LIKE '%tinea%' ORDER BY dName LIMIT 80;

-- Check for id-space conflicts between search and detail:
SELECT d.id, d.dName,
       (SELECT COUNT(*) FROM DiagnosesModules dm WHERE dm.id = d.id) AS modules_with_same_id
  FROM Diagnoses d
 LIMIT 20;
```

Also validate the JSON outside the app:

- `focusAreaList.json` parses as a JSON array with at least one node
  `moduleId > 0` somewhere in the tree.
- For every `moduleId > 0` in the list there is a `modules/<moduleId>.json`
  object.
- For every `bodyLocation` shown in the tree, one of the four
  `BodyLocation/...` config files exists and parses as an object containing
  `bodyLocation`/`regions` and/or `bodyDistribution`/`distribution` arrays.
- Every `imageName` referenced by module JSON has a file either at its
  direct relative path or under `Icons/`, `icons/`, `images/`, `Medium/`,
  `media/`, or `assets/` by basename.
- Every `imageId` in `Images` has a `Medium/<imageId>.jpg` file.

After import into Osler, confirm the pack has a VisualDX tile in Clinical,
that focus areas list and expand, that selecting findings and building a
differential returns ranked diagnoses, that opening a differential result
shows sections and images, and that diagnosis search returns hits. Remember
the search-to-detail id caveat above and check one result opened from search.
