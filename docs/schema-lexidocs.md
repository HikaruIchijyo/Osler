# Lexi-Drugs Schema

A drug reference pack uses manifest `type` set to `library` and a database
with three tables: `chapter`, `document`, and `field`. Osler calls this the
"Lexi-style" layout. It is unrelated to the `Docs`/`TOC` library shape: when
all three tables exist, the drug screens use their own chapters, A–Z browse,
search, and monograph reader. If any of the three is missing, the drug entry
point falls back to the generic library screen and reads the database with
the `Docs`/`document` paths described in
[Article Library Schema](schema-article.md).

Osler does not look at the MingMing `adapter` value (`lexi-drugs` or
anything else). Classification comes from `type` and tables. To make a pack
open in the drug UI rather than the generic clinical-library UI, its title,
id, folder name, or type should contain a drug keyword: `drug`, `micromedex`,
`lexidrug`, `pharmac`, or `sanford` (case-insensitive), and it must not look
like a calculator pack (see [Packs overview](README.md#where-a-pack-appears)).
For example, `title: "Lexi-Drugs"` with `type: "library"` routes to the drug
screens.

Related docs: [Packs overview](README.md) · [Article Library Schema](schema-article.md) ·
[VisualDX Schema](schema-visualdx.md) · [Calculator Schema](schema-calculator.md)

## Folder layout

```
lexi-drugs-2026/
  manifest.json            required by Osler (id, title, type, primaryDb)
  icon.png                 optional cover icon
  lexi-drugs.db            primary SQLite database (prefer .db or .sqlite)
  media/                   optional assets (not read by the drug queries)
```

```json
{
  "id": "lexi-drugs-2026",
  "title": "Lexi-Drugs",
  "type": "library",
  "version": "2026.1",
  "primaryDb": "lexi-drugs.db"
}
```

Do not use `type: "lexidrugs"` or another unrecognised type for a pack with
no `Docs`/`TOC` table: unrecognised types are classified by table sniffing,
and a `chapter`/`document`/`field` database has neither `Docs`/`TOC` nor
`Questions`, so it would land in `Other` instead of Library. Use
`type: "library"` (or another recognised Library type such as `lexidocs`).

## Tables

### `chapter` — required (navigation lists)

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key. Referenced by `document.chapter_id`. |
| `title` | TEXT | Chapter/list heading, normally the main drug list (for example `Drugs`) or a letter/section. Cleaned before display. |

Osler computes each chapter's document count with a correlated subquery over
`document.chapter_id = chapter.id`, orders chapters by that count descending
then by `chapter.id` ascending, and uses the first chapter with a positive
count as the active list. Other columns such as `view_id` are ignored. The
chapter UI shows filter pills only when the database has more than one
chapter; pills are shown for chapters with at least one document. A chapter
with zero documents is still returned by the repository but is not offered
as a pill.

### `document` — required (monographs)

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key. Passed to the monograph reader and used as the bookmark key. |
| `chapter_id` | INTEGER | Foreign key → `chapter.id`. Determines which chapter/letter list the document appears in. |
| `title` | TEXT | Monograph title (drug name). Cleaned for display. Raw title is used for SQL `LIKE`, prefix ordering, and letter filtering. |

`globalid` and other MingMing columns are optional and ignored. The current
reader does not use `globalid` for anything.

### `field` — required (monograph body)

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Standard schema primary key. The whole-document reader orders fields by `fieldtype_id` only, so `id` is not used by that query; keeping it is compatible with Lexi data and the calculator reader. |
| `document_id` | INTEGER | Foreign key → `document.id`. |
| `fieldtype_id` | INTEGER | Field/section type id. `14` is the whole-monograph body / name field in Lexi content. Other ids identify individual sections. |
| `content` | TEXT | Section HTML or plain text. Cleaned before display. |

Osler supports two layouts in the same table:

1. **Whole-monograph layout:** one `fieldtype_id = 14` row holds the entire
   monograph as a run of `<div id="...">` sections. If that row is longer
   than 2,000 characters and parsing finds **more than one** div section,
   Osler splits the body by div id, labels and orders sections from built-in
   maps, and skips the `nam` section when its text equals the title.
2. **Per-field layout:** one row per section. `viewfield` supplies each
   section's label and order when present; otherwise labels/orders fall back
   to a div id in the content or to generated labels. Rows are first read
   ordered by `fieldtype_id` and then sorted by the resolved order.

Details and edge cases for both are under
[How a monograph is assembled](#how-a-monograph-is-assembled).

### `viewfield` — optional (labels and ordering for per-field monographs)

| Column | Type | Notes |
|---|---|---|
| `fieldtype_id` | INTEGER | Matches `field.fieldtype_id`. |
| `label` | TEXT | Section label shown above that field's text. Cleaned; blank labels are ignored. |
| `sequence` | INTEGER | Section sort order. Lower numbers come first. |

The label query is `SELECT fieldtype_id, label FROM "viewfield" ORDER BY sequence`:
the first non-blank label per `fieldtype_id` wins. The sequence query is
`SELECT fieldtype_id, sequence FROM "viewfield"` with no `ORDER BY`; the
first row encountered per `fieldtype_id` determines its order value. Keep one
`viewfield` row per `fieldtype_id` (or at least make duplicates identical) to
avoid relying on row order. `view_id` is not filtered, so a multi-view
`viewfield` table should be reduced to the one view the pack wants, or avoid
duplicate `fieldtype_id` rows with conflicting labels/sequences.

### `indexitem` and `indexitem_document` — optional (search expansion)

If both tables exist, title search is expanded to index terms linked to each
document:

| Table | Column | Notes |
|---|---|---|
| `indexitem` | `id` | Primary key. |
| `indexitem` | `name` | Index term searched by `name LIKE`. No `indextype_id` filter is applied; every index item type matched by the query is eligible. |
| `indexitem_document` | `indexitem_id` | Foreign key → `indexitem.id`. |
| `indexitem_document` | `document_id` | Foreign key → `document.id`. |

If either table is missing, search matches document titles only. The
`indextype` table is not read by Osler. Additional columns in these tables
are ignored.

### Tables not read by Osler

`view`, `indextype`, `media`, and `version` from MingMing's Lexi-Drugs schema
are not queried by Osler's drug reader. They can remain in a shared database
without affecting the app. Inline images, custom `media` rows, and version
stamps are not rendered here.

## Queries the app runs

All four screens below use the pack database selected by the manifest. The
drug browser opens a database read-only or read-write (preferring writable
when the file is writable) and closes it after each call.

### Chapter list

```sql
SELECT c.id, c.title,
       (SELECT COUNT(*) FROM "document" d WHERE d.chapter_id = c.id)
  FROM "chapter" c
 ORDER BY 3 DESC, c.id;
```

- All chapters are returned with their document counts.
- The primary/active chapter is the first chapter with `docCount > 0`.
- Chapter tabs are hidden when there is exactly one chapter.

### Browse a chapter by letter

On the drug screen, browse is used while the trimmed search text is shorter
than two characters (including an empty field). The selected letter filter
is one of: `null` (pill `All`), `#`, or `A`–`Z`.

All documents in the active chapter:

```sql
SELECT id, title, chapter_id
  FROM "document"
 WHERE chapter_id = ?
 ORDER BY title COLLATE NOCASE;
```

`#` — titles that do not start with an ASCII letter:

```sql
SELECT id, title, chapter_id
  FROM "document"
 WHERE chapter_id = ?
   AND title NOT GLOB '[A-Za-z]*'
 ORDER BY title COLLATE NOCASE;
```

A letter — titles starting with that letter in either case:

```sql
SELECT id, title, chapter_id
  FROM "document"
 WHERE chapter_id = ?
   AND (title LIKE ? OR title LIKE ?)      -- 'D%' and 'd%'
 ORDER BY title COLLATE NOCASE;
```

Reader/UI notes:

- Titles are cleaned with `cleanHtml` before display. Filtering and sorting
  happen on the stored `title` column.
- The `#` check uses SQLite `GLOB '[A-Za-z]*'`, so titles beginning with a
  digit or punctuation match `#`; a `NULL` title matches neither branch.
- Letter filtering uses `LIKE 'X%' OR LIKE 'x%'` with no `ESCAPE`; non-ASCII
  initial letters are not folded by ASCII `LIKE` and generally need `#` or
  exact browsing.
- The letter pills are shown only when an active chapter exists and hide
  while a two-or-more-character search is active. Tapping the currently
  selected letter clears the letter filter.

### Search drugs and index terms

On the drug screen, search engages when the **trimmed** query has length
≥ 2; shorter queries show the chapter/letter browse instead. The repository
function itself accepts any non-blank query and returns nothing for a blank
one. It searches across every chapter with documents, not only the active
chapter.

With both `indexitem` and `indexitem_document` present:

```sql
SELECT DISTINCT d.id, d.title, d.chapter_id
  FROM "document" d
  LEFT JOIN "indexitem_document" l ON l.document_id = d.id
  LEFT JOIN "indexitem" i ON i.id = l.indexitem_id
 WHERE d.title LIKE ? OR i.name LIKE ?
 ORDER BY CASE WHEN d.title LIKE ? THEN 0 ELSE 1 END,
          d.title COLLATE NOCASE
 LIMIT ?;
```

Bound values, in order: `%query%`, `%query%`, `query%`, limit. So:

- `query` is the trimmed input;
- any title match or linked index-term match is returned once per document;
- documents whose **title starts with** the query sort before other matches;
- within each group, results sort by title case-insensitively;
- a title matching only in the middle is still found, and is ranked after
  prefix title hits;
- a document can match through any linked index item; `DISTINCT` collapses
  multiple index links for the same document.

Without both index tables, only titles are searched:

```sql
SELECT id, title, chapter_id
  FROM "document"
 WHERE title LIKE ?
 ORDER BY CASE WHEN title LIKE ? THEN 0 ELSE 1 END,
          title COLLATE NOCASE
 LIMIT ?;
```

Bound values: `%query%`, `query%`, limit.

Default and caller limits:

- the drug screen uses the repository default of **80** results;
- the app's global search calls the same method with `limit = 15`;
- the caller must request a positive limit; the query places `LIMIT ?`
  directly.

Other search behavior:

- No FTS or tokenisation is used here: search is SQLite `LIKE` on raw stored
  `document.title` and `indexitem.name`. `%` and `_` in the input act as SQL
  wildcards, and matching is SQLite's default (ASCII case-insensitive).
- Results carry cleaned titles, but no snippet; the row UI displays the
  cleaned title and a generic "Monograph" subtitle.
- While a search is active the chapter pills and letter pills are hidden.
  Clearing the field restores the active chapter and last letter selection.
- A 0- or 1-character non-blank query is not a search: the screen continues to
  show the chapter/letter browse, ignoring the query for filtering.

## How a monograph is assembled

`drugMonograph(pack, docId)` opens the database and surfaces failures to the
screen (which shows "This monograph couldn't be opened."). It starts by
loading the document title and chapter name:

```sql
SELECT d.title, IFNULL(c.title, '')
  FROM "document" d
  LEFT JOIN "chapter" c ON c.id = d.chapter_id
 WHERE d.id = ? LIMIT 1;
```

If no `chapter` table exists, it reads only `document.title`. Then it loads
all non-blank field contents for the document:

```sql
SELECT fieldtype_id, content
  FROM "field"
 WHERE document_id = ?
 ORDER BY fieldtype_id;
```

At this stage raw `content` is kept; a row whose raw content is blank is
dropped. If there are no non-blank fields **and** the title is blank, the
reader throws:

```
Monograph #<docId> was not found in <pack title>.
```

A document that exists with a title but has no field rows returns a valid
monograph with zero sections; the screen shows "This monograph has no text
the app can read." A missing `document` or `field` table throws its own
error ("This pack doesn't contain a drug document table." / "This pack
doesn't contain drug content fields."), which the screen also turns into
the couldn't-be-opened state.

The `viewfield` label and sequence maps are also loaded now (see
[`viewfield`](#viewfield--optional-labels-and-ordering-for-per-field-monographs)).
Then the reader decides between whole-monograph and per-field assembly.

### Div section parsing

A helper scans the raw HTML for opening divs with an `id` attribute:

```
(?i)<div\b[^>]*\bid\s*=\s*["']([A-Za-z0-9_-]+)["'][^>]*>
```

The id must use letters, digits, `_`, or `-` and be quoted with single or
double quotes. Each match's content runs from just after that opening tag to
just before the next matching div opening tag (or the end of the string).
Tags inside the section remain part of that section's raw HTML until
`cleanHtml` runs on it. If there are no div-id matches, the helper returns a
single synthetic `"content"` section containing the whole input (this is why
a field with no div id ends up with a fallback label derived from
`content`).

### Mode 1: whole-monograph layout

Whole mode runs when the first `fieldtype_id = 14` row longer than 2,000
characters yields more than one div section. (If the type-14 row is 2,000
characters or shorter, or contains only zero/one id-bearing div, whole mode
does not trigger and the per-field path below runs instead.)

For each parsed div section, in document order:

- Clean its HTML. Skip the section if the cleaned body is blank.
- If the div id is `nam` and the cleaned body equals the title (ignoring
  case), skip it — the title is already in the header.
- Label comes from the built-in `drugFieldLabels` map keyed by div id. If the
  id is not in that map, generate a label with `labelFor(divId)`: replace
  `-` and `_` with spaces, trim, drop a trailing `list` (case-insensitive),
  split on spaces, and capitalise the first character of each word.
- Sort order comes from the built-in `drugFieldSequence` map. Unknown ids
  keep their position after all known ids using `500 + index`, where `index`
  is the zero-based index of the div section in the parsed list (including
  any later-skipped blank sections, because the index is assigned before
  filtering). Equal order values retain input order.

`viewfield` does **not** affect whole mode: labels and ordering come only
from the built-in maps. The built-in maps live in
`PackRepository.kt` (`drugFieldLabels` and `drugFieldSequence`). Common ids
include:

| Div id | Built-in label | Order |
|---|---|---|
| `nam` | Drug Name | 0 |
| `synlist` | Synonyms | 1 |
| `pro` | Pronunciation | 2 |
| `fbnlist` | Brand Names: US | 3 |
| `black-box-warn` | ALERT: US Boxed Warning | 8 |
| `use` | Use: Labeled Indications | 9 |
| `doa` | Dosing: Adult | 15 |
| `dop` | Dosing: Pediatric | 17 |
| `coi` | Contraindications | 25 |
| `war` | Warnings/Precautions | 26 |
| `aor` | Administration: Oral | 33 |
| `rfs` | Storage/Stability | 60 |
| `pha` | Mechanism of Action | 67 |
| `phk` | Pharmacokinetics (Adult Data Unless Noted) | 68 |
| `mop` | Monitoring Parameters | 70 |
| `adr` | Adverse Reactions | 83 |
| `pai` | Patient Counseling Points | 87 |
| `spg` | Pregnancy Considerations | 91 |
| `aptlist` | Related Drugs | 106 |
| `pri` | Pricing | 110 |

The full set covers many routes of administration, dosing adjustments,
interaction sections, pregnancy/lactation notes, REMS, and references. For
new content that is not based on Lexi's div-id vocabulary, use the per-field
layout with `viewfield`, or use div ids that exist in the built-in maps.

### Mode 2: per-field layout

This path runs for every monograph that did not trigger whole mode — for
example when each section is its own row, when the type-14 row is short, or
when the type-14 row has only zero or one id-bearing div.

The reader walks the field rows in the order they were read
(`ORDER BY fieldtype_id`) and, for each one:

1. Clean the raw content. Skip the field if cleaned text is blank.
2. Find the first div id in the raw content using the div parser above. If
   the parser found none, that id is the synthetic `content`.
3. Determine the label:
   - Use the first non-blank `viewfield` label for that `fieldtype_id`, if
     any.
   - Otherwise, if the div id is in the built-in `drugFieldLabels` map, use
     that label.
   - Otherwise generate a label from the div id with `labelFor` (for a field
     with no id-bearing div, this yields `Content`).
4. Skip a `fieldtype_id = 14` field when its cleaned text equals the title
   ignoring case. (Other field types are never skipped as title repeats.)
5. Determine the sort order:
   - first `viewfield.sequence` for that `fieldtype_id`, if present;
   - else the built-in `drugFieldSequence` entry for the div id, if present;
   - else `500 + fieldtype_id`.
6. Add the section and, after all fields, sort ascending by order. Sorting
   is stable, so equal order values keep the `fieldtype_id`-then-row order
   they were read in.

Notes for per-field builders:

- The label always appears above the field body (the section card renders
  the label separately, and the body is cleaned text). If you particularly
  want no heading, a blank/missing label still results in a generated label
  in this path, so make the generated or `viewfield` label meaningful.
- To avoid relying on div-id maps, give each `fieldtype_id` a single
  `viewfield` row with `label` and `sequence`.
- Because reading orders by `fieldtype_id`, every distinct section type needs
  its own `fieldtype_id`; two rows with the same `fieldtype_id` are both
  added, with their mutual order depending on SQLite's row order for equal
  sort keys.
- A single field whose body begins with a div id (for example
  `<div id="doa">...</div>`) can pick up that id's built-in label/order when
  no `viewfield` row overrides it.

### Final result

Sections with equal sort order keep their input order, then are mapped to
their `DrugSection(label, body)` values in sorted order. The monograph
screen shows the title and, when non-blank, the chapter name, a section
count, and each section as a collapsible card. The first section starts
expanded; collapsed cards preview the first non-blank body line. An empty
section list shows "This monograph has no text the app can read."

## Generic-library fallback

If `chapter`, `document`, or `field` is missing, `isLexiDatabase` returns
false and the drug entry point opens the generic `LibraryScreen` instead. In
that mode:

- browse lists every `document` row sorted by title (or `Docs`, etc.) as
  described in [Article Library Schema](schema-article.md);
- opening a document uses the `document` + `field` article fallback, which
  reads `viewfield` labels ordered by `sequence` and fields ordered with
  `fieldtype_id = 14` first and then `id` — different from the drug
  monograph reader's `ORDER BY fieldtype_id` and mode selection.

Build against `chapter` + `document` + `field` if you want the drug-specific
browse, A–Z letters, index-term search, and monograph UI.

## Minimum viable database

```sql
CREATE TABLE chapter (
  id INTEGER PRIMARY KEY,
  title TEXT
);

CREATE TABLE document (
  id INTEGER PRIMARY KEY,
  chapter_id INTEGER,
  title TEXT
);

CREATE TABLE field (
  id INTEGER PRIMARY KEY,
  document_id INTEGER,
  fieldtype_id INTEGER,
  content TEXT
);

CREATE TABLE viewfield (
  fieldtype_id INTEGER,
  label TEXT,
  sequence INTEGER
);

CREATE TABLE indexitem (
  id INTEGER PRIMARY KEY,
  name TEXT
);

CREATE TABLE indexitem_document (
  indexitem_id INTEGER,
  document_id INTEGER
);

INSERT INTO chapter (id, title) VALUES (1, 'Drugs');

INSERT INTO document (id, chapter_id, title) VALUES
  (100, 1, 'Aspirin'),
  (101, 1, 'Atorvastatin'),
  (102, 1, 'Metformin');

-- Per-field layout: labels and order come from viewfield.
INSERT INTO viewfield (fieldtype_id, label, sequence) VALUES
  (10, 'Indications', 1),
  (11, 'Dosing: Adult', 2),
  (12, 'Contraindications', 3);

INSERT INTO field (id, document_id, fieldtype_id, content) VALUES
  (1, 100, 10, '<p>Antiplatelet and analgesic use.</p>'),
  (2, 100, 11, '<p>81–325 mg orally once daily.</p>'),
  (3, 100, 12, '<p>Active bleeding.</p>');

INSERT INTO indexitem (id, name) VALUES
  (1, 'NSAID'),
  (2, 'Antiplatelet');

INSERT INTO indexitem_document (indexitem_id, document_id) VALUES
  (1, 100),
  (2, 100);
```

With this data, browsing chapter `1` with letter `A` shows Aspirin and
Atorvastatin in case-insensitive order; searching `asp` returns Aspirin as a
title-prefix hit (limit 80 on the drug screen); searching `nsaid` returns
Aspirin through its index term; opening Aspirin shows three labelled
sections in `viewfield.sequence` order.

## Verify

```sql
-- Chapters and their counts:
SELECT c.id, c.title,
       (SELECT COUNT(*) FROM document d WHERE d.chapter_id = c.id) AS docs
  FROM chapter c
 ORDER BY docs DESC, c.id;

-- Documents whose chapter id does not exist (they will still appear in
-- search, but not under any chapter browse list):
SELECT d.id, d.title, d.chapter_id
  FROM document d
 WHERE d.chapter_id NOT IN (SELECT id FROM chapter);

-- Sample A-Z list for a chapter:
SELECT id, title FROM document
 WHERE chapter_id = 1 AND (title LIKE 'A%' OR title LIKE 'a%')
 ORDER BY title COLLATE NOCASE;

-- Search smoke tests:
SELECT DISTINCT d.id, d.title
  FROM document d
  LEFT JOIN indexitem_document l ON l.document_id = d.id
  LEFT JOIN indexitem i ON i.id = l.indexitem_id
 WHERE d.title LIKE '%asp%' OR i.name LIKE '%asp%';

-- Monograph fields and their viewfield labels/order:
SELECT f.fieldtype_id, f.id, v.label, v.sequence, length(f.content) AS chars
  FROM field f
  LEFT JOIN viewfield v ON v.fieldtype_id = f.fieldtype_id
 WHERE f.document_id = 100
 ORDER BY v.sequence, f.fieldtype_id;
```

Also inspect any whole-monograph `fieldtype_id = 14` row longer than 2,000
characters: count its id-bearing `<div id="...">` sections and confirm the
ids are in the built-in maps or check the generated labels. After import,
confirm the pack appears in Clinical as a drug library (not as a generic
library), chapter tabs and A–Z pills work, a search of two or more
characters returns expected hits across chapters, and a monograph renders
named sections with the first expanded.
