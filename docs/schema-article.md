# Article Library Schema

An article or reference library is a pack with manifest `type` set to
`library` (Osler also accepts `article`, `uptodate`, `lexidocs`, `visualdx`,
or `notes` as Library-kind types). The generic library reader looks for a
table of contents and a documents table in the pack database. The primary
shape is `Docs` + `TOC`; the same reader also understands fallback tables
described under [Other library table shapes](#other-library-table-shapes).

Osler does not use a MingMing `adapter` value. A `type: "library"` pack is
classified as a Library regardless of whether its adapter says `article`,
`uptodate`, or something else, and the tables in the database decide which
browse/read/search path runs.

Related docs: [Packs overview](README.md) · [Question Bank Schema](schema-qbank.md) ·
[Lexi-Drugs Schema](schema-lexidocs.md) · [VisualDX Schema](schema-visualdx.md)

## Folder layout

```
my-library/
  manifest.json            required by Osler (id, title, type, primaryDb)
  icon.png                 optional cover icon
  my-library.db            primary SQLite database (prefer .db or .sqlite)
  Images/                  optional assets (not loaded by the Docs query)
```

```json
{
  "id": "my-library",
  "title": "My Reference Library",
  "type": "library",
  "version": "2026.1",
  "primaryDb": "my-library.db"
}
```

The database table is selected by table name, case-insensitively. `TOC` is
looked up case-insensitively; `Docs`, `document`, `Diagnoses`, `Documents`,
`Search`, and `toc_fts` are likewise found through `sqlite_master` rather
than requiring a particular filename.

## Core tables

### `Docs` — the articles

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key. Used directly as the article id in `LibraryDoc` and `Entry`. |
| `title` | TEXT | Article title. Cleaned with the HTML cleaner before display/search. |
| `doc` | TEXT | Article body, stored as HTML or plain text. Cleaned before reading, indexing-by-search, or previewing. |

Other columns such as `path` are ignored.

### `TOC` — navigation

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key, unique row id within the TOC. |
| `name` | TEXT | Section or article display label. Cleaned before display. |
| `docId` | INTEGER | Foreign key to `Docs.id` for an article entry. `NULL` or `0` marks a section/category node. Positive values are required for article entries. |
| `parentId` | INTEGER | Optional. Parent TOC row id; root entries have `parentId` `NULL` or `0`. Drives level-by-level browsing when the column exists. |
| `section` | TEXT | Optional. When present the default within-level order is `section, id`; otherwise `id`. |
| `leaf` | INTEGER | Optional and ignored. The reader decides leaf versus category from `docId`, not from `leaf`. |

`TOC` takes precedence over `Docs` for browse entries. If `TOC` is absent, or
a requested TOC level yields no rows, the reader falls back to listing all
`Docs` rows by title with each row's own id as both entry id and `docId`.

## How the TOC is browsed

`libraryEntries(pack, parentId)` runs one of these paths. Results are
returned newest call, no local filtering by the repository.

### With a `parentId` column

Root (`parentId == 0`) is loaded in two queries to avoid sorting a huge mixed
list in memory:

```sql
-- Sections first (labels with no document)
SELECT id, name, docId
  FROM "TOC"
 WHERE CAST(IFNULL(parentId, 0) AS INTEGER) = 0
   AND (docId IS NULL OR docId = 0)
 ORDER BY <order>;

-- Then article entries (positive docId), alphabetically
SELECT id, name, docId
  FROM "TOC"
 WHERE CAST(IFNULL(parentId, 0) AS INTEGER) = 0
   AND docId IS NOT NULL AND docId != 0
 ORDER BY name COLLATE NOCASE, id;
```

`<order>` is `section, id` when the `TOC` has a `section` column, else `id`.
Sections and articles are concatenated. If that combined result is empty,
the reader retries with the whole TOC in default order (no parent filter) as
a fallback.

A non-root call (`parentId != 0`) loads only the children of that entry:

```sql
SELECT id, name, docId
  FROM "TOC"
 WHERE CAST(IFNULL(parentId, 0) AS INTEGER) = CAST(? AS INTEGER)
 ORDER BY <order>;
```

The `CAST` lets integer parent ids match the string arguments bound by
Android's `rawQuery`. Article entries have `docId > 0`; category entries have
`docId` `NULL` or `0` and open the next level when tapped. A category with
no children shows an empty list.

### Without a `parentId` column

The entire `TOC` is loaded as one flat list, ordered `section, id` if a
`section` column exists, otherwise `id`. `parentId` arguments are ignored. At
the root, if that flat list holds more than 500 entries, Osler sorts it in
memory with category entries (`docId == null`) before article entries and
then alphabetically by lowercase name. A flat TOC is a single-level list;
category rows without a `docId` are not drillable into children because
there is no parent relationship to follow.

### Headers for long levels

At the UI layer, any level with more than 200 entries gets inserted header
rows: a `Sections` header before the first non-document entry, and an
`Articles A–Z` header before the first article entry, followed by `#` or
`A`–`Z` letter headers based on the first character of the cleaned article
name (non-letters group under `#`). Shorter levels are shown without these
headers.

### When `TOC` is missing or empty

If the chosen TOC path returns no entries, `libraryEntries` checks for
`Docs` and returns:

```sql
SELECT id, title FROM "Docs" ORDER BY title;
```

Every row becomes an article entry with `docId = id`. If `Docs` is absent
too, the reader can fall back to `document` (one entry per row, sorted by
title) or `Diagnoses` (one entry per diagnosis, sorted by `dName`). See
[Other library table shapes](#other-library-table-shapes).

## Reading one article

`libraryDoc(pack, docId)` is the reader used by the article screen. It
surfaces database failures instead of returning empty data:

- Missing database file:
  `This pack's database file is missing from this device.`
- Database cannot be opened:
  `This pack's database couldn't be opened.`
- Reader timeout after 20 seconds:
  `This article took too long to open. Try again.`

### `Docs` path

If a `Docs` table exists, the reader first tries a direct id lookup:

```sql
SELECT id, title, doc FROM "Docs" WHERE id = CAST(? AS INTEGER);
```

If found, the cleaned title and cleaned body are returned as a `LibraryDoc`.
`title` and `doc` pass through the shared cleaner.

If no `Docs` row has that id, the reader treats the requested id as a possible
TOC row id, provided `TOC` exists and has a `docId` column:

```sql
SELECT <name if present, else ''>, docId
  FROM "TOC" WHERE id = CAST(? AS INTEGER) LIMIT 1;
```

1. If the TOC row has a positive `docId`, load that `Docs` row.
2. If that still misses and the TOC row has a non-blank `name`, try a
   case-insensitive title match:
   `SELECT id, title, doc FROM "Docs" WHERE lower(title) = lower(?) LIMIT 1`.
   The placeholder is the trimmed TOC name.
3. On success, return the **actual** `Docs.id` from the found row, not
   necessarily the id initially passed in.

If neither route finds a doc, the article screen fails with:

```
Article #<docId> was not found in <pack title> (<count> docs available).
```

`count` is `SELECT COUNT(*) FROM Docs` (`-1` if that count query fails), and
`<pack title>` is the manifest title.

### What a missing body looks like

If `Docs` exists and a row has an empty/blank `doc`, the reader returns that
row with an empty cleaned body. The article screen then shows "This article
has no text the app can read." rather than an error. The not-found error
above is for a missing row, not an empty body.

## Search

`searchLibrary(pack, query)` is independent of the directory browsing. It
trims the query, returns nothing for fewer than two characters, and returns
at most **60 unique articles**, keyed by positive id. Results from earlier
steps win on duplicate ids (the same id is not added twice). Titles and
snippets are cleaned with `cleanHtml`.

Search runs in this order and stops early when the result cap is reached.

### 1. Shipped `Search` table

If a table named `Search` exists, the reader inspects its columns
(case-insensitive):

- text column: first present of `text`, `title`, `name`;
- id column: first present of `contentid`, `docid`, `document_id`, `id`;
  if none exists it selects `rowid`;
- body/snippet column: first present of `content`, `body`; it selects
  `substr(<body>, 1, 400)`; otherwise it selects an empty string.

If the table is an FTS virtual table (its stored `CREATE` SQL contains both
`VIRTUAL TABLE` and `USING fts`, case-insensitive) and has a text column, the
reader tries:

```sql
SELECT <id>, <text>, substr(<body>, 1, 400)
  FROM "Search"
 WHERE "Search" MATCH ?
 LIMIT 60;
```

The bound value is built from the query:

- split on whitespace, discard empty pieces, take at most the first **8**
  terms;
- wrap each term in double quotes, doubling any embedded `"`;
- append `*` after each closing quote (prefix match);
- join the terms with uppercase `AND`.

For example, `heart fail` becomes `"heart"* AND "fail"*`. A failed `MATCH`
is logged and ignored; it does not abort the import or search.

If the FTS attempt produced no rows (or the table is not FTS, or `MATCH`
failed) and a text column exists, Osler falls back to a plain scan:

```sql
SELECT <id>, <text>, substr(<body>, 1, 400)
  FROM "Search"
 WHERE "<text>" LIKE ?
 LIMIT 60;
```

with `%query%` as the bound value. All returned rows are added in order,
provided the id is greater than zero and fewer than 60 articles have been
collected so far. Rows with id `NULL`, `0`, or negative are dropped.

### 2. Shipped `toc_fts` index

If a table named `toc_fts` exists, the reader tries an FTS title search over
the TOC:

```sql
SELECT t.id, t.name, t.docId
  FROM "toc_fts" f
  JOIN "TOC" t ON t.rowid = f.rowid
 WHERE "toc_fts" MATCH ?
 ORDER BY rank
 LIMIT 60;
```

The same prefix-AND `ftsQuery` is bound. A missing `TOC`, a missing `rank`
column, a bad index, or any query failure is logged and skipped. For each
row whose `docId` is positive, the article is added with its cleaned TOC name
as the title and an **empty** snippet, until the 60-result cap is reached.
Rows with a null or non-positive `docId` are ignored.

### 3. `Docs` LIKE fallback

If fewer than 60 results are held and a `Docs` table exists, the reader
queries the remaining room:

```sql
SELECT id, title, substr(doc, 1, 400)
  FROM "Docs"
 WHERE title LIKE ? OR doc LIKE ?
 ORDER BY title
 LIMIT <60 - results already held>;
```

The bound pattern is `%query%`. Results are inserted by id, skipping ids
already present from `Search` or `toc_fts`. After this branch the reader
returns immediately — it does not proceed to `document` or `Diagnoses`.

### 4. `document` fallback

If there was no `Docs` table and a `document` table exists, the reader runs:

```sql
SELECT d.id, d.title
  FROM "document" d
 WHERE d.title LIKE ?
    OR EXISTS (
         SELECT 1 FROM "field" f
          WHERE f.document_id = d.id AND f.content LIKE ? LIMIT 1
       )
 ORDER BY d.title
 LIMIT 60;
```

If no `field` table exists, it queries only `document.title LIKE ?`. Results
are added with an empty snippet, and the reader returns. It returns 60 max
from this branch (plus anything already collected from `Search`/`toc_fts`
that shares an id; this branch does not have an explicit room subtraction,
but `add()` refuses ids once 60 are already held).

### 5. `Diagnoses` fallback

If there was no `Docs` and no `document` table but a `Diagnoses` table
exists:

```sql
SELECT id, dName FROM "Diagnoses"
 WHERE dName LIKE ?
 ORDER BY dName
 LIMIT 60;
```

Results are added with empty snippets. If none of those tables exist, the
search returns whatever (if anything) `Search`/`toc_fts` contributed.

Search matches raw stored columns (`LIKE` against HTML/text, not a cleaned
version), so terms only match if they appear literally in the stored text.
`%` and `_` in a query act as SQL wildcards. There is no on-demand FTS index
built for a plain `Docs` library: ship a `Search` table or `toc_fts` if the
database is large, or accept a full `LIKE` scan for each search of two or
more characters.

## Reader sections

The article screen splits the cleaned body into collapsible section cards
before rendering. This is presentation only; the database still stores one
body string.

- The cleaned body is split into blocks on two or more newlines.
- A block "looks like a heading" when it has a second line, its first line is
  2–80 characters long, does not end in a period (`.`), the remaining lines
  are non-blank, and the first line contains no double space. The first line
  (minus a trailing colon `:`) becomes the section heading and the rest of
  that block starts its body.
- Blocks that do not qualify are appended to the current body. If no heading
  has been seen yet and the body is empty, the heading is set to `Overview`.
- Each section is committed when the next heading starts and at the end.
- If no sections result, the whole trimmed text becomes one `Overview`
  section.
- Any section body longer than **6,000 characters** is split into chunks at a
  newline boundary near the limit where possible. Chunks after the first are
  titled `<heading> (continued)`.
- In the UI, the first section starts expanded. A section with a blank
  heading is labelled `Information`. Collapsed cards preview the first
  non-blank line of the body.

A simple, predictable way to author structured sections is:

```
Overview

The first paragraph of the overview.

Dosing

The first line is a short heading (no trailing period)
and the rest of the section follows on the next line.
```

The heading and its body must be in the same block (single newline between
them), with a blank line separating sections. Long bodies should use normal
blank-line paragraph breaks so chunking has newline boundaries to split on.

## Other library table shapes

These fallbacks let a Library-kind pack open content even when it does not
ship `Docs` + `TOC`. They are also used by other clinical readers; build new
article packs against `Docs` + `TOC` unless you are adapting an existing
database.

### `document` + `field`

If no `Docs` table exists and a `document` table exists, the article reader
assembles a body from `field` rows:

1. Read `title` from `document` for the requested id.
2. If a `field` table exists, read `viewfield` labels:
   `SELECT fieldtype_id, label FROM "viewfield" ORDER BY sequence`, keeping
   the first non-blank cleaned label per `fieldtype_id`. `viewfield` is
   optional.
3. Run:

   ```sql
   SELECT fieldtype_id, content
     FROM "field"
    WHERE document_id = ?
    ORDER BY CASE WHEN fieldtype_id = 14 THEN 0 ELSE 1 END, id;
   ```

   Each non-blank cleaned content is appended with its label (if any) on its
   own line, except `fieldtype_id = 14` is never given a label. If a type-14
   body equals the title ignoring case, it is skipped. Blank lines separate
   blocks. A non-blank assembled body is trimmed and returned with
   `docId` and the document title.
4. If no body is assembled, the reader returns a `LibraryDoc` with the
   document id, title, and an empty body (it does not raise a not-found error
   in this path when the document exists).

If a `document` table exists but has no `field` table, the body is returned
empty. If a document row's title does not exist, the title is empty but field
rows for the id may still be assembled.

### `Diagnoses` + `Documents`

If neither `Docs` nor `document` exists and both `Diagnoses` and `Documents`
tables exist, the reader treats each diagnosis as an article:

- Title comes from `Diagnoses.dName` for the requested id (cleaned).
- Module rows come from
  `SELECT dm.id, m.longName FROM DiagnosesModules dm LEFT JOIN Modules m ON m.id = dm.moduleId WHERE dm.diagnosisId = ? ORDER BY dm.id`
  when `Modules` exists, else `SELECT id, '' FROM DiagnosesModules WHERE diagnosisId = ? ORDER BY id`.
  A failed first query is ignored. If it leaves no rows, a fallback
  `SELECT id FROM DiagnosesModules WHERE diagnosisId = ? ORDER BY id LIMIT 1`
  is attempted.
- Images for those module rows are loaded from `Images`
  (`SELECT diagnosesModulesId, imageId, copyRight FROM Images WHERE diagnosesModulesId IN (...) ORDER BY imageId`)
  and formatted as `Image <imageId> (Medium/<imageId>.jpg)`, with
  ` — <copyRight>` appended when a non-blank copyright exists. Blank image ids
  are skipped.
- For each module row (in order):
  - If there are multiple modules and the joined module name is non-blank,
    a `Module: <name>` line is emitted before that module's content (a blank
    line separates later module headings from earlier content).
  - Clinical content comes from
    `SELECT fieldId, doc FROM Documents WHERE diagnosesModulesId = ? ORDER BY fieldId`.
    Each non-blank cleaned `doc` gets a label: `Fields.fieldName` for that
    `fieldId` when present, otherwise a built-in label for ids 1–11 (see
    [VisualDX Schema](schema-visualdx.md)); unknown ids get a text line only
    when a `Fields` table supplied a name.
  - The module's images, if any, are appended under an `Images` line as
    `• <formatted image line>` bullets.
- The assembled body is trimmed and returned. If no content or images were
  found, the body is empty but the diagnosis still returns a `LibraryDoc`
  rather than the "no readable article body" error below.

If none of the paths above produced a body reader — no `Docs`, no
`document`, and not both `Diagnoses` and `Documents` — the reader fails with:

```
This pack has no readable article body for #<docId> (source: <tables>).
```

`<tables>` is `Docs`, `document`, `Diagnoses`, or `none`, whichever table name
was found first in that order.

## Minimum viable library

```sql
CREATE TABLE Docs (
  id INTEGER PRIMARY KEY,
  title TEXT,
  doc TEXT
);

CREATE TABLE TOC (
  id INTEGER PRIMARY KEY,
  name TEXT,
  docId INTEGER,       -- NULL or 0 for a section, Docs.id for an article
  parentId INTEGER      -- NULL/0 at root
);

INSERT INTO Docs (id, title, doc) VALUES
  (10, 'Heart Failure',
       '<p>Overview</p><p>Heart failure is a clinical syndrome.</p><h2>Diagnosis</h2><p>History and examination come first.</p>');

INSERT INTO TOC (id, name, docId, parentId) VALUES
  (1, 'Cardiology', NULL, 0),
  (2, 'Heart Failure', 10, 1),
  (3, 'Hypertension', 11, 1);
```

When an article id is passed from the TOC as `10`, the `Docs` direct lookup
succeeds. A reader that receives TOC row id `2` can still resolve it to
`docId = 10` via the TOC fallback.

## Verify

```sql
SELECT COUNT(*) FROM Docs;

-- Every article TOC row should point to a real doc:
SELECT t.id, t.name, t.docId
  FROM TOC t
 WHERE t.docId IS NOT NULL AND t.docId > 0
   AND NOT EXISTS (SELECT 1 FROM Docs d WHERE d.id = t.docId);

-- Root and child listings:
SELECT id, name, docId FROM TOC WHERE IFNULL(parentId, 0) = 0 ORDER BY id;
SELECT id, name, docId FROM TOC WHERE parentId = ? ORDER BY id;

-- TOC rows with positive docId that also have a category-like NULL parent:
-- (fine at root; they appear under the Articles A-Z group)

-- Search smoke test (replace with a real word):
SELECT id, title FROM Docs WHERE title LIKE '%heart%' OR doc LIKE '%heart%' LIMIT 10;
```

After import, open the pack from the Clinical hub (or the relevant shelf),
confirm the top-level sections/articles render, drill into a section and open
an article, search for a two-character-or-longer term, and check the article
screen splits and scrolls without timing out. If nothing appears, first check
that the manifest `type` is `library`/`article` or that the database contains
`Docs` or `TOC`.

## Note on size

Osler loads a TOC level in one call; it does not use a keyset cursor. A
`parentId` TOC is efficient for large libraries because the root path only
queries root sections and root articles, and a child call filters by parent.
A flat TOC without `parentId` loads every row at once and sorts in memory only
when it has more than 500 rows. Keep an index on `TOC(parentId)` (and
consider `(parentId, section, id)` or `(parentId, docId, name)`) if the TOC is
large. Avoid shipping a large plain library with neither a `Search` index nor
`toc_fts` if fast search matters; fallback `LIKE` queries scan the content
columns for each search.
