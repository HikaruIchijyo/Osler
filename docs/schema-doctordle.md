# Doctordle / diagnosis-game schema

This schema defines the offline content used by Osler's **Doctordle** (diagnosis-guess) module.
It is designed so you can scrape or curate content from different sites and feed the same format
into the app.

The app ships a prebuilt read-only SQLite asset (`app/src/main/assets/doctordle/doctordle.db`)
generated from the JSON source-of-truth files in `tools/doctordle/`. Runtime never downloads
content.

## Files (source of truth, in repo)

```
tools/doctordle/
  diagnoses.json      # diagnosis master list (required)
  cases.jsonl         # one case per line (required; may be empty but file must exist)
  build_db.py         # generates app/src/main/assets/doctordle/doctordle.db
```

## 1) Diagnosis master list — `diagnoses.json`

A JSON array. Each entry is one diagnosis the player can guess.

```json
[
  {
    "diagnosisId": "51",
    "name": "1st Degree AV Block",
    "aliases": ["First degree AV block", "AV block I"],
    "tags": ["cardiology", "arrhythmia"],
    "source": "doctordle"
  }
]
```

| Field | Type | Required | Notes |
|---|---|---|---|
| `diagnosisId` | string | yes | Stable unique id (string; digits ok). Never reused. |
| `name` | string | yes | Display name shown to the player. |
| `aliases` | string[] | no | Alternate names/spellings used for matching/typeahead. |
| `tags` | string[] | no | Optional system/specialty tags. |
| `source` | string | no | Origin of the record (e.g. `doctordle`). |

Validation: `diagnosisId` and `name` non-empty; `diagnosisId` unique; names trimmed; no HTML.

## 2) Cases — `cases.jsonl`

One JSON object per line (JSON Lines). Each record is one playable puzzle.

```json
{"schemaVersion":2,"caseId":"general:1","dataset":"general","source":"doctordle-games","sourceId":"1","diagnosisId":"1492","diagnosis":"Ulcerative colitis","clues":["A 26-year-old man reports several months of crampy lower abdominal pain with frequent loose stools.","He now has urgency, tenesmus, and intermittent passage of blood and mucus in the stool.","He has lost 5 lb and says symptoms improve only briefly between flares.","Exam shows mild diffuse lower abdominal tenderness without guarding, and labs show elevated ESR and CRP.","Colonoscopy demonstrates continuous erythematous friable mucosa beginning in the rectum and extending proximally.","Biopsy shows crypt abscesses with inflammation limited to the mucosa and submucosa."],"description":"Ulcerative colitis is an inflammatory bowel disease with continuous colonic inflammation that always involves the rectum. ...","difficulty":"","tags":["general"],"metadata":{"sourceRepo":"masmacer/-doctordle","dataset":"general","sourceId":"1","answerMatchedDictionary":true}}
```

| Field | Type | Required | Notes |
|---|---|---|---|
| `schemaVersion` | int | yes | Schema version. Current: `2`. |
| `caseId` | string | yes | Stable unique id, recommended `source:sourceId` / `dataset:sourceId`. |
| `dataset` | string | no | Specialty set when merging multiple datasets (`general`, `emergency`, …). |
| `source` | string | yes | Source site/name (e.g. `doctordle-games`, `doctordle`). |
| `sourceId` | string | yes | Stable id within the source. |
| `diagnosisId` | string | yes | Must resolve to a diagnosis in `diagnoses.json`. |
| `diagnosis` | string | yes | Verbatim display name from the source. |
| `clues` | string[] | yes* | The 6 verbatim clinical clues shown to the player (plain text). |
| `clue` | string | no | Legacy single clue; derived from `clues[0]` by the builder. |
| `description` | string | no | Verbatim teaching explanation from the source (shown after reveal). |
| `difficulty` | string | no | e.g. `easy`, `medium`, `hard`. |
| `tags` | string[] | no | Optional tags/specialties. |
| `metadata` | object | no | Free-form source extras (repo, dataset, url, `scrapedAt`, raw fields). Not required for gameplay. |

\* `clues` is required for v2; a single `clue` is accepted by the builder as a one-element list for compatibility.

Validation: required fields present; unique `caseId`; `diagnosisId` exists in master list;
`clues`/`diagnosis` non-empty plain text; unknown fields tolerated; unknown `schemaVersion` rejected
by the generator. Bundled data must be verbatim from its source — no invented or sample cases.

## 3) Scraper contract

A scraper for any site should emit:

1. Diagnosis rows matching the **diagnoses** schema (or map to existing `diagnosisId`s).
2. Case rows matching the **cases** schema.

Recommended scraper output:

```
out/
  diagnoses.json
  cases.jsonl
```

Then merge/dedupe into `tools/doctordle/` and rebuild the DB:

```bash
python3 tools/doctordle/build_db.py
```

The builder validates records, normalizes names (trim/collapse whitespace), rejects unresolved
diagnoses/duplicate ids, and writes `app/src/main/assets/doctordle/doctordle.db`.

## 4) Generated SQLite asset (`doctordle.db`)

Read-only at runtime. Opened from assets (copied to app files on first use if needed).

Tables (base/source-of-truth):

- `meta(key TEXT PRIMARY KEY, value TEXT)` — `schemaVersion`, `builtAt`, `source`, `diagnosisCount`, `caseCount`.
- `diagnoses(diagnosisId TEXT PRIMARY KEY, name TEXT NOT NULL, nameNorm TEXT NOT NULL, aliases TEXT NOT NULL, tags TEXT NOT NULL, source TEXT NOT NULL)`
- `cases(caseId TEXT PRIMARY KEY, source TEXT NOT NULL, sourceId TEXT NOT NULL, diagnosisId TEXT NOT NULL, diagnosis TEXT NOT NULL, clue TEXT NOT NULL, clues TEXT NOT NULL, clueNorm TEXT NOT NULL, description TEXT NOT NULL, difficulty TEXT NOT NULL, tags TEXT NOT NULL, metadata TEXT NOT NULL)`
- Indexes: `diagnoses(nameNorm)`, `cases(diagnosisId)`, `cases(source)`.

`nameNorm`/`clueNorm` are lowercased, punctuation/whitespace-normalized forms used for offline
matching and typeahead ranking. `aliases`/`tags`/`metadata` are JSON-encoded strings.

### FTS (full-text search) — for all searchable schemas

FTS5 is created for **every searchable content table** (all content schemas), so search works the
same way across the whole pack. Base tables remain the source of truth; FTS rows are rebuilt by
`build_db.py` from base rows (deterministic, no manual edits).

- `diagnoses_fts` (FTS5): `diagnosisId UNINDEXED, name, aliases, nameNorm UNINDEXED` — diagnosis
  typeahead / smart search.
- `cases_fts` (FTS5): `caseId UNINDEXED, diagnosis, clueNorm, tags` — case/clue search.

Rule for future schemas: any new searchable content table gets a matching `*_fts` FTS5 table indexed
over its user-visible text fields, with the stable id unindexed and a BM25-ranked query.

Example queries (parameterized; never string-build user input into SQL):

```sql
-- Diagnosis typeahead (prefix + BM25 rank)
SELECT d.diagnosisId, d.name
FROM diagnoses_fts f JOIN diagnoses d ON d.diagnosisId = f.diagnosisId
WHERE diagnoses_fts MATCH ?
ORDER BY bm25(diagnoses_fts, 1.0, 2.0, 1.5, 1.0)
LIMIT 25;
-- bind ? as a safe prefix query, e.g. "pneu*" (normalize/lowercase first)

-- Case/clue search
SELECT c.caseId, c.diagnosis, c.clue
FROM cases_fts f JOIN cases c ON c.caseId = f.caseId
WHERE cases_fts MATCH ?
ORDER BY bm25(cases_fts)
LIMIT 25;
```

`manifest.json` / `report.json` (generated next to the source by `build_db.py`) record counts,
per-source totals, dedupe result, and FTS table row counts so a consumer can verify search is ready.

## 5) Privacy / safety

- Bundled content is static and offline; the game never downloads cases.
- Clue text is rendered as plain text (no HTML/JS).
- Content is treated as data, not instructions.
- Do not put personal data in cases/metadata.
