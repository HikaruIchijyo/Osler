# Calculator Schema

Osler's Tools tab contains two groups of clinical calculators: a fixed set of
native calculators compiled into the app, and a Lexicomp/Lexicom calculator
bundle read from a SQLite database. This document covers the bundled
calculator database. It is **not a general pack import format**: there is no
Import/Clinical/Library path that connects an imported pack's `calc.sqlite`
to the calculator repository.

This matters when building or adapting packs:

- The calculator repository reads only the app's own bundled asset
  `lexi_calc.sqlite`. It copies that asset into app storage on first use and
  opens the copy. It never reads a manifest, a pack folder, or an imported
  `calc.sqlite`.
- The sample `lexi-medical-calculators.zip` pack has a `calc.sqlite` with a
  compatible `chapter`/`document`/`field`/`indexitem*` schema, but importing
  that ZIP does not populate Tools. It installs as a Library-kind pack; its
  title matches Osler's `isLexicomPack` filter (`lexicom`, or both `lexi` and
  `calc`), so it is hidden from the Clinical hub and the Library-home shelf
  only lists PDF/EPUB books. The imported file is untouched and unused by
  `LexiCalculatorRepository`.
- Changing the bundled calculators requires replacing
  `app/src/main/assets/lexi_calc.sqlite` in an app build and rebuilding/
  reinstalling. It cannot be done by dropping a file into `files/packs/` or
  importing a ZIP. The rest of this document describes the database shape and
  rendering rules the repository expects for that bundled asset, and is also
  a useful reference for any future pack-backed calculator feature.

Related docs: [Packs overview](README.md) · [Lexi-Drugs Schema](schema-lexidocs.md) ·
[VisualDX Schema](schema-visualdx.md)

## Where the database comes from

`LexiCalculatorRepository` is constructed with the Android application
context:

1. It looks for `<app files dir>/lexi_calc.sqlite` (typically
   `/data/user/0/<package>/files/lexi_calc.sqlite`).
2. If that file does not exist **or is smaller than 1,024 bytes**, it opens
   the app asset `lexi_calc.sqlite` and copies it over the output file.
3. It opens the output file read-only and closes it after each call.

Consequences for anyone updating the bundled asset:

- A truncated or missing copy (< 1,024 bytes) is replaced on the next call.
- An existing copy that is at least 1,024 bytes is **never** refreshed after an
  app update. During development, clear the app's storage (or uninstall) after
  installing a build with a new asset, otherwise the old database remains in
  `files/`. On a fresh install it copies once.
- If the asset itself is missing or not a valid SQLite database, the Tools
  screen catches the list failure and shows only native calculators; opening a
  calculator route shows "Calculator not found" / "This calculator isn't part
  of this build."

The bundled asset currently lives at
`app/src/main/assets/lexi_calc.sqlite` in the app repository. The repository's
Kotlin comment calls it `calc.sqlite`, but the actual asset name read by the
code is `lexi_calc.sqlite`.

## Tools screen and navigation

- On the Tools tab, `LexiCalculatorRepository.list()` runs and its results are
  merged with the native `Calculators.all` list.
- Native calculators are filtered by `name`, `desc`, or `group` containing the
  trimmed search term (case-insensitive) and grouped by `group`.
- Bundled calculators are filtered by `title` or `category` containing the
  trimmed search term (case-insensitive, plain substring; no minimum length),
  then grouped by `category` with category sections sorted by lowercase
  category name. An empty query shows all bundled calculators. Each row's
  subtitle is the literal word `Calculator`.
- The Tools subtitle counts native plus bundled calculators and switches to a
  matching count when the search box is non-empty.
- Tapping a bundled row navigates to `CalculatorScreen("lexi:<document id>")`.
  `CalculatorScreen` strips `lexi:` and parses an integer document id; a
  non-integer id shows the missing-calculator screen.
- Detail is loaded on a background thread. The screen shows a back bar with
  the calculator title (or `Calculator` while loading/missing), the category
  label when non-blank, and a JavaScript-enabled `WebView` that renders the
  assembled `pageHtml` via `loadDataWithBaseURL("https://lexicomp.local/",
  pageHtml, "text/html", "utf-8", null)`. DOM storage, built-in zoom, wide
  viewport, and overview mode are enabled. Only inline content in `pageHtml`
  is reliable; there is no packaged web asset server, so do not depend on
  relative CSS/JS/image/network fetches from that base URL.
- If `detail(id)` returns null or throws, the screen shows "Calculator not
  found" and "This calculator isn't part of this build."

## Tables read by the repository

The reference `calc.sqlite`/`lexi_calc.sqlite` schema includes `chapter`,
`document`, `field`, `indexitem`, `indexitem_document`, `indextype`, `view`,
`viewfield`, `media`, `version`, and `android_metadata`. The repository
queries only the columns below.

### `chapter` — required

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key; matched by `document.chapter_id`. |
| `title` | TEXT | The calculator list is the chapter whose title is exactly `Calculator` (case-sensitive SQLite `=` comparison). Other chapters in the sample (`Library`, `CSS`, `Disclaimer`) are not listed as calculators. `view_id` and other columns are ignored. |
| `view_id` | INTEGER | Present in the sample schema; not read. |

```sql
SELECT id FROM chapter WHERE title = ? LIMIT 1;   -- bound to 'Calculator'
```

If no chapter has the exact title `Calculator`, `list()` returns an empty
list. If multiple rows have that title, the first row returned by SQLite is
used (no `ORDER BY`); keep a single one.

### `document` — required

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key. Passed from the Tools row (`lexi:<id>`) to detail. |
| `chapter_id` | INTEGER | Must equal the `Calculator` chapter's `id` for the document to appear in Tools. |
| `title` | TEXT | Calculator name and WebView screen back-bar title; trimmed in the repository. Listed `ORDER BY title COLLATE NOCASE`. |
| `globalid` | — | Ignored. |

List query:

```sql
SELECT id, title FROM document WHERE chapter_id = ?
ORDER BY title COLLATE NOCASE;
```

Detail first verifies the document exists in any chapter:

```sql
SELECT title FROM document WHERE id = ?;
```

A missing row makes `detail()` return null. Detail does not re-check that the
document belongs to the `Calculator` chapter; a deep link to any valid
document id loads it if its fields exist.

### `field` — required

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key in the reference schema; not read by the two repository field queries. |
| `fieldtype_id` | INTEGER | Section/HTML slot id; see the field map below. |
| `document_id` | INTEGER | Foreign key → `document.id`. Also used for **include** documents, which are looked up by treating their id as a `document_id` in `field`. |
| `content` | TEXT | Raw HTML/CSS/JS/text for that slot. Not HTML-cleaned before WebView rendering. |

Field lookup:

```sql
SELECT fieldtype_id, content FROM field WHERE document_id = ?;
```

The rows are loaded into a `Map<Int, String>` keyed by `fieldtype_id`, so if
one document has duplicate rows for the same `fieldtype_id`, the last row
processed wins. Keep one row per `(document_id, fieldtype_id)`.

### `indexitem` and `indexitem_document` — required for categories

Both tables must exist (or the category query fails and `list()`/`detail()`
throws, surfacing as no bundled calculators / missing calculator).

| Table | Column | Notes |
|---|---|---|
| `indexitem` | `id` | Primary key. |
| `indexitem` | `indextype_id` | Category items are those with `indextype_id = 2`. Other index item types (for example `1`) are ignored. |
| `indexitem` | `name` | Category label; trimmed. |
| `indexitem_document` | `indexitem_id` | → `indexitem.id`. |
| `indexitem_document` | `document_id` | → `document.id`. |

Category query:

```sql
SELECT idoc.document_id, ii.name
  FROM indexitem_document idoc
  JOIN indexitem ii ON ii.id = idoc.indexitem_id
 WHERE ii.indextype_id = 2;
```

The result is a map document id → category name. If a document has no category
row (or several; the last row in iteration order wins), its category is
`"Other"`. The `indextype` table itself is not read. Category is shown under
the calculator title on the detail screen and used as the Tools section
header and search field.

### Not read

`view`, `viewfield`, `indextype`, `media`, `version`, and
`android_metadata` are not queried by the calculator repository. The sample
database includes them for compatibility with the broader Lexi schema;
inline HTML/CSS/JS must be in `field.content`, not in `media`. `viewfield` is
not used to order or label calculator sections.

## Field slots and page assembly

`detail(id)` loads the document's field map, reads the category map, and
looks up the following fixed field type ids:

| Field id | Role | Placement in generated HTML |
|---|---|---|
| `1452` | Include list HTML, e.g. `<ul><li>70017</li></ul>` | Not rendered itself; parsed for include document ids. |
| `1453` | Calculator's own CSS | Inside its own `<style>` in `<head>`, after the fixed base CSS and before includes. |
| `1433` | Calculator's own JavaScript | Inside its own `<script>` in `<head>`, after include scripts. |
| `1434` | Calculator HTML markup (inputs, buttons, result containers) | In the body under `<h3>Calculator</h3>`. |
| `2462` | Equation HTML | Body section `Equation`. |
| `12` | Additional information | Body section `Additional information`. |
| `1646` | Helpful tips | Body section `Helpful tips`. |
| `94` | References | Body section `References`. |
| `244` | Disclaimer | Body section `Disclaimer`. |
| `2578` | Data-input disclaimer | Body section with **no** heading, placed after Equation and before Calculator. |
| `1454` | Dosage and administration | Body section `Dosage and administration`. |

Any other `fieldtype_id` on the document (for example `16` in the reference
data) is ignored by the page builder. Blank or missing fields are omitted
from the generated page; there is no placeholder heading for an empty slot.

### Include resolution

The include list in field `1452` is parsed with the exact regex:

```
<li>(\d+)</li>
```

- Only `<li>digits</li>` matches: no attributes, whitespace, or other tags
  inside the `<li>`. Each matched number is parsed as an Int (overflowing
  values are skipped).
- Include ids are processed in the order they appear. Duplicate ids are not
  removed; each occurrence appends its CSS and JS again.
- For each include id, the repository loads the field map with
  `SELECT fieldtype_id, content FROM field WHERE document_id = <includeId>`
  (the include id is used as a `document_id` in `field`; it does not need a
  `document` row, though the reference pack also stores include documents in
  other chapters).
- From the include field map it takes `1453` as CSS and `1433` as JS, in that
  order, appending only non-blank content:
  - CSS → `<style>` + raw CSS + `</style>\n`
  - JS → `<script>` + raw JS + `</script>\n`
- An include with neither non-blank field contributes nothing.

### Exact `pageHtml` structure

The generated page is:

```html
<!DOCTYPE html><html><head><meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<style>
/* fixed base CSS */
body{font-family:sans-serif;margin:0;padding:12px;color:#1a1a1a;background:#fff;line-height:1.4;}
input,select,button{font-size:16px;max-width:100%;}
table{width:100%;border-collapse:collapse;}
td,th{padding:4px;vertical-align:top;}
.block{margin:8px 0;}
#calc_equation{padding:10px 12px;background:#f3f6fb;border-radius:10px;margin:8px 0;}
#calc_result,.result,output{font-weight:700;}
.section{margin-top:16px;padding-top:12px;border-top:1px solid #e3e3e3;}
.section h3{margin:0 0 8px 0;font-size:14px;color:#444;}
</style>
<!-- own CSS: <style>1453 content</style> if non-blank -->
<!-- include blocks: for each id in 1452 order, each non-blank <style>include 1453</style> then <script>include 1433</script> -->
<!-- own JS: <script>1433 content</script> if non-blank -->
</head><body>
<!-- sections in the order below, each non-blank field wrapped as:
     <div class="section"><h3>Heading</h3>content</div>
     except 2578 which is <div class="section">content</div> -->
</body></html>
```

Section order and headings:

1. `Equation` — field `2462`
2. *(no heading)* — field `2578` (data-input disclaimer), still inside
   `<div class="section">`
3. `Calculator` — field `1434`
4. `Additional information` — field `12`
5. `Helpful tips` — field `1646`
6. `Dosage and administration` — field `1454`
7. `References` — field `94`
8. `Disclaimer` — field `244`

Each present section is wrapped in `<div class="section">`; headings other
than the data-input disclaimer are `<h3>...</h3>` inside that div. Raw field
content is inserted without entity decoding or tag stripping, so valid
HTML/CSS/JS is up to the bundle author.

### Script execution order and DOM timing

CSS order in `<head>`: fixed base CSS → own CSS (`1453`) → for each include,
include CSS (`1453`) then include JS (`1433`) → own JS (`1433`). Because
include styles come after own styles, include CSS rules can override own CSS
at equal specificity; uses your own CSS for page-specific overrides if you
need them to win. For scripts, include JS is emitted before own JS.

All `<script>` elements are inline in `<head>` and execute during head
parsing, before `<body>` markup exists. If a script queries or attaches
listeners to body elements immediately at top level, the elements will not
exist yet. Wrap initialization in `DOMContentLoaded` (or attach handlers that
look up elements at click/input time, or otherwise defer until the DOM is
ready). Scripts run with JavaScript and DOM storage enabled in the WebView;
no Internet permission is required for inline scripts, and external resources
loaded from `https://lexicomp.local/` will not exist.

### Detail screen error and loading behavior

- `detail(id)` runs on a background coroutine. If `document` row is absent,
  returns `null`. If the category or field query throws (missing tables,
  corrupt DB), the screen's `runCatching` turns it into the missing-calculator
  content. A document with a valid row but no recognized field rows produces
  an almost empty page (only the base CSS and body shell), not an error.
- The screen displays the category label above the WebView when `category` is
  non-blank. The category defaults to `"Other"`, which is non-blank, so a
  category label is normally shown even for uncategorized documents.

## Minimum viable bundled database

If you are building a test or replacement asset for `lexi_calc.sqlite`, the
schema needed by the repository is:

```sql
CREATE TABLE chapter (
  id INTEGER PRIMARY KEY,
  view_id INTEGER DEFAULT 0,
  title TEXT NOT NULL
);

CREATE TABLE document (
  id INTEGER PRIMARY KEY,
  globalid INTEGER,
  chapter_id INTEGER NOT NULL,
  title TEXT NOT NULL
);

CREATE TABLE field (
  id INTEGER PRIMARY KEY,
  fieldtype_id INTEGER NOT NULL,
  document_id INTEGER NOT NULL,
  content TEXT NOT NULL
);

CREATE TABLE indexitem (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  indextype_id INTEGER NOT NULL,
  name TEXT NOT NULL,
  section TEXT DEFAULT ''
);

CREATE TABLE indexitem_document (
  indexitem_id INTEGER NOT NULL,
  document_id INTEGER NOT NULL,
  PRIMARY KEY (indexitem_id, document_id)
);
```

Example calculator: BMI, stored under a `Calculator` chapter, with an include
document providing a shared style and helper script.

```sql
INSERT INTO chapter (id, title) VALUES
  (1, 'Calculator'),
  (2, 'CSS');

INSERT INTO indexitem (id, indextype_id, name) VALUES
  (1, 2, 'Body Size'),
  (2, 1, 'BMI');

INSERT INTO document (id, chapter_id, title) VALUES
  (100, 1, 'Body Mass Index'),
  (200, 2, 'BMI Include');

INSERT INTO indexitem_document (indexitem_id, document_id) VALUES
  (1, 100),
  (2, 100);

-- Own fields for the calculator.
INSERT INTO field (id, fieldtype_id, document_id, content) VALUES
  (1, 1453, 100, '.bmi-result { color: #0b6; }'),
  (2, 1452, 100, '<ul><li>200</li></ul>'),
  (3, 1433, 100, 'document.addEventListener("DOMContentLoaded", function () {});'),
  (4, 2462, 100, '<p>BMI = weight (kg) / height (m)<sup>2</sup></p>'),
  (5, 2578, 100, '<p>Enter values in metric units.</p>'),
  (6, 1434, 100,
      '<label>Weight (kg) <input id="weight" type="number"/></label><br/>'
      || '<label>Height (m) <input id="height" type="number"/></label><br/>'
      || '<button onclick="calcBmi()">Calculate</button>'
      || '<div id="calc_result" class="bmi-result"></div>'),
  (7, 12, 100, '<p>BMI is a screening measure, not a diagnosis.</p>'),
  (8, 1646, 100, '<p>Use consistent units.</p>'),
  (9, 1454, 100, '<p>No dosing.</p>'),
  (10, 94, 100, '<p>WHO reference.</p>'),
  (11, 244, 100, '<p>For educational use.</p>');

-- Include document's CSS/JS fields, looked up by document_id = 200.
INSERT INTO field (id, fieldtype_id, document_id, content) VALUES
  (20, 1453, 200, 'input { width: 120px; }'),
  (21, 1433, 200,
      'function calcBmi(){var w=parseFloat(document.getElementById("weight").value);'
      || 'var h=parseFloat(document.getElementById("height").value);'
      || 'var el=document.getElementById("calc_result");'
      || 'if(!w||!h){el.textContent="Enter weight and height";return;}'
      || 'el.textContent=(w/(h*h)).toFixed(1);}');
```

With this asset in place, Tools lists `Body Mass Index` under the `Body
Size` category (plus native calculators), filtering by `bmi` or `body` finds
it, and opening it renders the equation, data-input disclaimer, calculator
form with working `calcBmi()`, additional information, helpful tips, dosage,
references, and disclaimer sections in that order.

## Verify

Run these against a copy of the database before replacing the asset:

```sql
-- The list chapter must exist exactly once and contain documents:
SELECT id, title FROM chapter WHERE title = 'Calculator';
SELECT COUNT(*) FROM document
 WHERE chapter_id = (SELECT id FROM chapter WHERE title = 'Calculator' LIMIT 1);

-- Categories for listed calculators:
SELECT d.id, d.title, IFNULL(ii.name, 'Other') AS category
  FROM document d
  LEFT JOIN indexitem_document idoc ON idoc.document_id = d.id
  LEFT JOIN indexitem ii ON ii.id = idoc.indexitem_id AND ii.indextype_id = 2
 WHERE d.chapter_id = (SELECT id FROM chapter WHERE title = 'Calculator' LIMIT 1)
 ORDER BY d.title COLLATE NOCASE;

-- Field slots for one calculator:
SELECT fieldtype_id, COUNT(*) AS rows, SUM(length(content)) AS chars
  FROM field WHERE document_id = 100
 GROUP BY fieldtype_id ORDER BY fieldtype_id;

-- Duplicate field slots (later rows overwrite earlier ones in the repository):
SELECT document_id, fieldtype_id, COUNT(*) FROM field
 GROUP BY document_id, fieldtype_id HAVING COUNT(*) > 1;

-- Include targets referenced by fieldtype_id 1452:
SELECT f.document_id AS calc_id, f.content AS includes
  FROM field f WHERE f.fieldtype_id = 1452
 ORDER BY f.document_id;

-- Every include id should have CSS (1453) and/or JS (1433) rows in field:
SELECT fieldtype_id, COUNT(*) FROM field
 WHERE document_id IN (200) AND fieldtype_id IN (1433, 1453)
 GROUP BY fieldtype_id;

-- FTS/JS placeholders are not used here; check HTML field ids used by scripts
-- against calculators' fieldtype_id 1434 content manually (e.g. #calc_result).
```

After placing the database at `app/src/main/assets/lexi_calc.sqlite` and
installing a build (clear app storage or reinstall so the copy in `files/` is
replaced), open Tools and confirm:

- the bundled calculator count is included in the subtitle;
- native and bundled calculators both appear, with bundled calculators grouped
  under sorted category headers;
- searching by a title word and by a category word filters the list (no
  minimum length);
- opening a calculator shows its title/category, renders the HTML form in the
  WebView, and pressing a button updates the result via the inline script;
- sections appear in the fixed order: Equation, unheaded disclaimer,
  Calculator, Additional information, Helpful tips, Dosage and
  administration, References, Disclaimer;
- a bogus `lexi:` id shows "Calculator not found" / "This calculator isn't
  part of this build."

Do not expect an imported `calc.sqlite` pack to appear in Tools, and do not
add a manifest or pack-folder layout for this schema unless the app is
changed to support pack-backed calculators.
