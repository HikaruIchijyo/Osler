# Flashcard Schema

A flashcard pack uses the same physical database layout as a question bank,
but declares a flashcard type in the manifest: `flashcard`, `flashcards`, or
`cards`. There is no separate flashcard table format. Osler reads each card
from one `Questions` row, using `question` as the front and `explanation` as
the back. `Answers` is never queried.

Flashcard packs require a database at import; a pack with one of the
flashcard types and no `.db`/`.sqlite` file is rejected. Osler ignores the
MingMing `adapter` value.

Related docs: [Packs overview](README.md) · [Question Bank Schema](schema-qbank.md) ·
[Article Library Schema](schema-article.md)

## Folder layout

```
my-flashcards/
  manifest.json            required by Osler (id, title, type, primaryDb)
  icon.png                 optional cover icon
  my-flashcards.db         primary SQLite database (prefer .db or .sqlite)
  media/                   optional assets (not read by the card query)
```

```json
{
  "id": "my-flashcards",
  "title": "My Flashcards",
  "type": "flashcard",
  "version": "2026.1",
  "primaryDb": "my-flashcards.db"
}
```

## Tables

### `Questions` — required

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key. Cards are listed in ascending `id` order and progress/bookmarks key off this id. |
| `question` | TEXT | Card front (prompt), HTML or plain text. Cleaned by Osler's tag stripper before display. |
| `explanation` | TEXT | Card back (answer), HTML or plain text. Cleaned the same way. |
| `subId` | INTEGER | Deck/subject id, matching `Subjects.id`. The column must exist even if the pack has only one deck. |
| `title` | TEXT | Optional short label shown under the card face when non-blank. Returned as stored, not HTML-cleaned. The column must still exist. |

All five columns are selected by the card query. If `Questions` is missing
any of them, the query fails and the pack appears to have no cards. Rows with
blank front/back text are still returned; the player displays "No text on
this card." for a blank face, so make sure each row has content.

### `Subjects` — optional for the card query, recommended for catalog metadata

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER | Primary key, matches `Questions.subId`. |
| `name` | TEXT | Deck name (for example `Step 1` or `Ethics`). Listed `ORDER BY name`. |
| `count` | INTEGER | Stored card count. If positive, shown as-is; otherwise Osler counts rows in `Questions GROUP BY subId`. Use `0` to let the app count. |

The catalog reads `Subjects` for pack counts and filter metadata. The
`flashcards()` query below accepts an optional list of subject ids, but the
current flashcard player calls it without a filter: it displays every card
in the pack in `id` order as one sequence. A `Subjects` table is therefore
not required to flip through cards, but include it to keep the pack
catalogue and MingMing-style deck metadata complete.

### `Answers`, `Refs`, `Tests`, `flags`, `logs`, `Search` — not read

None of these are consulted for flashcards. In particular, a card with a
front/back stored as a question and its options in `Answers` will show the
`explanation` column on the back, not the options. Put the answer text you
want revealed in `Questions.explanation`.

## Query the app runs

```sql
SELECT id, question, explanation, subId, title
  FROM Questions
 WHERE subId IN (?, ?)      -- optional; omitted when no subjectIds are passed
 ORDER BY id;
```

Reader behavior:

- No `LIMIT` and no pagination: all matching rows are loaded and kept in
  memory while the player is open. Keep decks to a reasonable size.
- `front = cleanHtml(question)`, `back = cleanHtml(explanation)`.
- `deckId = subId`; `title` is returned as stored and shown when non-blank.
- Subject filters, when supplied by a caller, bind id values as strings and
  are ANDed only among themselves (there are no system or tag filters here).
- The catalog's card count is `SELECT COUNT(*) FROM Questions` — the total
  across all decks, not the stored `Subjects.count` sum.

## HTML in card text

`question` and `explanation` go through Osler's shared cleaner: block tags
and `<br>` become line breaks, `<li>` becomes `• `, tags are stripped, and
common named and numeric entities are decoded. Inline CSS, classes, scripts,
and `<img>` tags do not survive. Write simple `<p>`, `<ul>`, `<li>`, `<br>`,
or plain-text content. See [HTML and text cleaning](README.md#html-and-text-cleaning).

## Minimum viable deck

```sql
CREATE TABLE Questions (
  id INTEGER PRIMARY KEY,
  question TEXT,
  explanation TEXT,
  subId INTEGER,
  title TEXT
);

CREATE TABLE Subjects (
  id INTEGER PRIMARY KEY,
  name TEXT,
  count INTEGER DEFAULT 0
);

INSERT INTO Subjects (id, name, count) VALUES (1, 'Ethics', 0);

INSERT INTO Questions (id, question, explanation, subId, title) VALUES
  (1, '<p>What is informed consent?</p>',
      '<p>A patient''s voluntary agreement to a procedure after understanding its risks and alternatives.</p>',
      1, 'Consent'),
  (2, '<p>Define capacity.</p>',
      '<p>The ability to understand and weigh a decision.</p>',
      1, 'Capacity');
```

## Verify

```sql
SELECT COUNT(*) FROM Questions;

-- Cards with an empty front or back (still loaded, but shown as blank):
SELECT id FROM Questions
 WHERE question IS NULL OR trim(question) = ''
    OR explanation IS NULL OR trim(explanation) = '';

-- Decks referenced by cards that have no Subjects row:
SELECT DISTINCT q.subId FROM Questions q
 WHERE q.subId NOT IN (SELECT id FROM Subjects);
```

After import, open the deck from its card and confirm the total card count,
that tapping flips front to back, that the `title` appears under a card when
present, and that Previous/Next step through cards in id order.
