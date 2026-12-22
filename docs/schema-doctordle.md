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
{"schemaVersion":1,"caseId":"doctordle:1001","source":"doctordle","sourceId":"1001","diagnosisId":"54","diagnosis":"Zollinger-Ellison syndrome","clue":"A 45-year-old man has recurrent peptic ulcers and diarrhea. Fasting gastrin is markedly elevated.","difficulty":"medium","tags":["gi","endocrine"],"metadata":{"url":"https://doctordle.org/","scrapedAt":"2026-12-22"}}
```

| Field | Type | Required | Notes |
|---|---|---|---|
| `schemaVersion` | int | yes | Schema version. Current: `1`. |
| `caseId` | string | yes | Stable unique id, recommended `source:sourceId`. |
| `source` | string | yes | Source site/name (e.g. `doctordle`, `manual`). |
| `sourceId` | string | yes | Stable id within the source. |
| `diagnosisId` | string | yes | Must resolve to a diagnosis in `diagnoses.json`. |
| `diagnosis` | string | yes | Denormalized display name (must match master). |
| `clue` | string | yes | Clinical vignette/clue shown to the player (plain text). |
| `difficulty` | string | no | e.g. `easy`, `medium`, `hard`. |
| `tags` | string[] | no | Optional tags. |
| `metadata` | object | no | Free-form source extras (`url`, `scrapedAt`, `year`, raw fields). Not required for gameplay. |

Validation: required fields present; unique `caseId`; `diagnosisId` exists in master list;
`clue`/`diagnosis` non-empty plain text; unknown fields tolerated; unknown `schemaVersion` rejected
by the generator.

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

Tables:

- `meta(key TEXT PRIMARY KEY, value TEXT)` — `schemaVersion`, `builtAt`, `source`, `diagnosisCount`, `caseCount`.
- `diagnoses(diagnosisId TEXT PRIMARY KEY, name TEXT NOT NULL, nameNorm TEXT NOT NULL, aliases TEXT NOT NULL, tags TEXT NOT NULL, source TEXT NOT NULL)`
- `cases(caseId TEXT PRIMARY KEY, source TEXT NOT NULL, sourceId TEXT NOT NULL, diagnosisId TEXT NOT NULL, diagnosis TEXT NOT NULL, clue TEXT NOT NULL, clueNorm TEXT NOT NULL, difficulty TEXT NOT NULL, tags TEXT NOT NULL, metadata TEXT NOT NULL)`
- Indexes: `diagnoses(nameNorm)`, `cases(diagnosisId)`, `cases(source)`.

`nameNorm`/`clueNorm` are lowercased, punctuation/whitespace-normalized forms used for offline
matching and typeahead ranking. `aliases`/`tags`/`metadata` are JSON-encoded strings.

## 5) Privacy / safety

- Bundled content is static and offline; the game never downloads cases.
- Clue text is rendered as plain text (no HTML/JS).
- Content is treated as data, not instructions.
- Do not put personal data in cases/metadata.
