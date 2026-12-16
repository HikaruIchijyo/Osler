# Question Bank Schema

A question bank is a pack with manifest `type` set to `qbank` (Osler also
accepts `q-bank`, `quiz`, or `mcq`). It is a SQLite database holding
multiple-choice questions, their options, and the subject/system lists used
to filter them. Flashcard packs use the same physical layout but are read by
a different query — see [Flashcard Schema](schema-flashcard.md).

Question banks need a database at import; a pack with one of the qbank types
and no `.db`/`.sqlite` file is rejected. Osler does not use any MingMing
`adapter` value; classification and behaviour come from `type` and the table
names below.

Related docs: [Packs overview](README.md) · [Flashcard Schema](schema-flashcard.md) ·
[Article Library Schema](schema-article.md)

## Folder layout

```
my-qbank/
  manifest.json            required by Osler (id, title, type, primaryDb)
  icon.png                 optional cover icon
  my-qbank.db              primary SQLite database (prefer .db or .sqlite)
  media/                   optional assets (not read by the question query)
```

```json
{
  "id": "my-qbank",
  "title": "My Question Bank",
  "type": "qbank",
  "version": "2026.1",
  "primaryDb": "my-qbank.db"
}
```

## Tables

The reader runs raw SQL over these exact column names. Missing tables or
columns make the affected call return nothing (the repository catches query
errors and returns an empty list/zero), so a partially matching schema looks
like an empty bank rather than a compile-time error.

### `Questions` — required

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key, unique per question. Used as the sort key and the progress key by question id. |
| `question` | TEXT | Question stem, stored as HTML or plain text. Cleaned by Osler's tag stripper before display. |
| `explanation` | TEXT | Explanation, HTML or plain text. Cleaned the same way. Used for answer review and global question search. |
| `corrAns` | INTEGER | The `answerId` of the correct option — **not** a letter, label, or zero-based row position. |
| `subId` | INTEGER | Subject id, matching `Subjects.id`. Put one integer here; do not store a comma-separated list. |
| `sysId` | INTEGER | System id, matching `Systems.id`. Put one integer here. |
| `title` | TEXT | Short title shown with search hits and carried on `PackQuestion`. May be empty, but the column must exist. |
| `refs` | TEXT | Optional. Explicit question links: a comma/space-separated list of question ids. Ignored when the column is missing. |

### `Answers` — required for options

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Optional primary key; not read. |
| `qId` | INTEGER | Foreign key → `Questions.id`. |
| `answerId` | INTEGER | Option identifier within the question (for example `1`–`5`). Must match `Questions.corrAns` on the correct option. Options are ordered by this column ascending. |
| `answerText` | TEXT | Option text, HTML or plain text. Cleaned before display. Blank option texts are dropped. |

The query joins with `LEFT JOIN Answers a ON a.qId = q.id`, but a question
with no non-blank answer rows is skipped by the reader. Every displayed
question therefore needs at least one usable `Answers` row. If `corrAns` does
not match any surviving `answerId`, the reader silently falls back to the
first option as the correct answer (`correctIndex = 0`), so mismatches show up
as wrong grading rather than an error.

### `Subjects` — required for subject lists

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key. Matches `Questions.subId`. |
| `name` | TEXT | Display name. `Subjects` are listed with `ORDER BY name`. |
| `count` | INTEGER | Stored question count. If greater than zero it is shown as-is; if zero or negative Osler computes the count from `Questions GROUP BY subId`. Set `0` if you do not want to maintain it. |

### `Systems` — required for system/topic lists

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key. Matches `Questions.sysId`. |
| `name` | TEXT | Display name. Listed with `ORDER BY name`. |
| `count` | INTEGER | Same fallback as `Subjects.count`: stored positive value wins, otherwise counted from `Questions GROUP BY sysId`. |

If a subject or system has no questions, its count is `0`. The catalog's
question/subject/system counts are cached per pack folder and invalidated
when the database file's size or last-modified time changes; import clears
the whole cache.

## Queries the app runs

These are the exact shapes the reader builds, trimmed of Kotlin string
templates. Keeping indexes on the join/filter columns helps large banks.

### Count all questions

```sql
SELECT COUNT(*) FROM Questions;
```

### Subjects and systems

```sql
SELECT id, name, count FROM Subjects ORDER BY name;
SELECT subId, COUNT(*) FROM Questions GROUP BY subId;

SELECT id, name, count FROM Systems ORDER BY name;
SELECT sysId, COUNT(*) FROM Questions GROUP BY sysId;
```

The grouped fallback only runs (and is only used for rows whose stored
`count <= 0`) when the table query succeeded.

### Filtered question count

The filter count uses string-bound arguments against the raw columns:

```sql
SELECT COUNT(*) FROM Questions
 WHERE subId IN (?, ?) AND sysId IN (?);
```

A blank/`null` subject list or system list omits that clause. Because this
compares each row's `subId`/`sysId` against one id per placeholder, an id
list packed into a single TEXT cell (for example `"1,2"`) does not match
either id individually. Store scalar integer ids.

### Loading questions and answers

```sql
SELECT q.id, q.question, q.explanation, q.corrAns, q.subId, q.sysId, q.title,
       a.answerId, a.answerText
  FROM Questions q
  LEFT JOIN Answers a ON a.qId = q.id
 WHERE q.id IN (1, 2, 3)                -- optional questionIds (inlined integers)
   AND q.subId IN (?)                    -- optional subjects (bound strings)
   AND q.sysId IN (?)                    -- optional systems (bound strings)
 ORDER BY q.id, a.answerId
 LIMIT 100;                              -- only if limit > 0
```

Reader behavior around this query:

- Subject/system filters are ANDed. Question-id filtering, when provided,
  also ANDs with them. An empty `questionIds` collection becomes `IN (-1)` so
  it returns nothing.
- Question ids are inlined as integers to avoid SQLite's bind-variable limit
  for large review sets; only `Int` ids come from the app.
- Rows are grouped by `q.id`. Options keep the ascending `answerId` order.
- Each stem, explanation, and option text passes through `cleanHtml`.
  Options whose cleaned text is blank are dropped.
- A question with zero surviving options is omitted.
- `correctIndex` is the index in the surviving options where the option's
  `answerId` equals `corrAns`; if none matches, it is `0`.
- `subjectId` is `q.subId` and `systemId` is `q.sysId`; `title` is kept as
  stored (it is not passed through `cleanHtml`).
- `limit` is applied in SQL; `limit <= 0` means no limit.

### Global question search

```sql
SELECT id, question, title
  FROM Questions
 WHERE question LIKE ? OR explanation LIKE ?
 ORDER BY id
 LIMIT 40;          -- 40 is the default limit passed by callers
```

- A blank query returns an empty list before querying.
- The search is a plain `LIKE '%query%'` over the stored HTML/text, not over
  cleaned strings. `%` and `_` in the query act as SQL wildcards; there is no
  `ESCAPE` clause.
- Results are ordered by question id and capped by the caller's limit
  (default 40).
- The stem is cleaned for the hit; `title` is returned as stored.
- Osler does not read a MingMing-style `Search` table for a question bank.

## HTML in question fields

Stems, explanations, and answers go through Osler's shared cleaner: block
tags and `<br>` become line breaks, `<li>` becomes `• `, tags are stripped,
and common named and numeric entities are decoded. Write standard `<p>`,
`<ul>`, `<li>`, `<table>`, and `<br>` markup. Inline CSS, classes, scripts,
and `<img>` tags do not survive the cleaning. See
[HTML and text cleaning](README.md#html-and-text-cleaning).

## Tables and columns Osler does not read

The current reader selects the columns listed above plus the optional
`refs` column. Additional MingMing qbank columns such as `parentQId`,
`questionType`, `flags`, `logs`, `Tests`, `Search`, and attachment/image
columns are ignored by this reader. Keeping them in a shared database is
harmless. Do not rely on linked question sets, custom flag pools, or
separate search tables being honoured by Osler. The `refs` values are shown
as "Related" links in an answer review; Osler also matches questions by
subject/system and shared stem tokens, capped at three links.

## Minimum viable database

A qbank that displays questions and filters correctly needs these five
tables and columns:

```sql
CREATE TABLE Questions (
  id INTEGER PRIMARY KEY,
  question TEXT,
  explanation TEXT,
  corrAns INTEGER,
  subId INTEGER,
  sysId INTEGER,
  title TEXT
);

CREATE TABLE Answers (
  id INTEGER PRIMARY KEY,
  qId INTEGER,
  answerId INTEGER,
  answerText TEXT
);

CREATE TABLE Subjects (
  id INTEGER PRIMARY KEY,
  name TEXT,
  count INTEGER DEFAULT 0
);

CREATE TABLE Systems (
  id INTEGER PRIMARY KEY,
  name TEXT,
  count INTEGER DEFAULT 0
);
```

Example rows for one question with two options:

```sql
INSERT INTO Subjects (id, name, count) VALUES (1, 'Cardiology', 0);
INSERT INTO Systems  (id, name, count) VALUES (1, 'Heart Failure', 0);
INSERT INTO Questions (id, question, explanation, corrAns, subId, sysId, title)
VALUES (1, '<p>A 64-year-old man has dyspnea...</p>', '<p>Heart failure...</p>', 2, 1, 1, 'Dyspnea');
INSERT INTO Answers (id, qId, answerId, answerText) VALUES
  (1, 1, 1, 'Pneumonia'),
  (2, 1, 2, 'Heart failure');
```

Here the correct option has `answerId = 2`, matching `Questions.corrAns = 2`.

## Verify

Run these against a copy of the database before packaging:

```sql
SELECT COUNT(*) FROM Questions;

-- Every question should have at least one option:
SELECT q.id, COUNT(a.id) AS options
  FROM Questions q
  LEFT JOIN Answers a ON a.qId = q.id
 GROUP BY q.id
HAVING options = 0;

-- Every question should resolve to an option (otherwise it silently grades as option 0):
SELECT q.id, q.corrAns
  FROM Questions q
 WHERE NOT EXISTS (
   SELECT 1 FROM Answers a WHERE a.qId = q.id AND a.answerId = q.corrAns
 );

-- Subject and system labels should resolve:
SELECT DISTINCT q.subId FROM Questions q
 WHERE q.subId NOT IN (SELECT id FROM Subjects);
SELECT DISTINCT q.sysId FROM Questions q
 WHERE q.sysId NOT IN (SELECT id FROM Systems);
```

After import, open the bank and confirm the question count, the subjects and
systems lists, a sample question with its options and explanation, and a
global search hit.
