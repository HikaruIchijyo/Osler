#!/usr/bin/env python3
"""Build the Doctordle offline SQLite asset from JSON source-of-truth files.

Usage:
  python3 tools/doctordle/build_db.py

Reads:
  tools/doctordle/diagnoses.json
  tools/doctordle/cases.jsonl

Writes:
  app/src/main/assets/doctordle/doctordle.db
"""
from __future__ import annotations

import json
import os
import re
import sqlite3
import sys
from datetime import datetime, timezone

ROOT = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(ROOT, "..", ".."))
DIAG_PATH = os.path.join(ROOT, "diagnoses.json")
CASES_PATH = os.path.join(ROOT, "cases.jsonl")
OUT_PATH = os.path.join(REPO, "app", "src", "main", "assets", "doctordle", "doctordle.db")
SCHEMA_VERSION = 2


def norm(s: str) -> str:
    s = (s or "").lower().strip()
    s = re.sub(r"[^a-z0-9]+", " ", s)
    return re.sub(r"\s+", " ", s).strip()


def load_diagnoses():
    data = json.load(open(DIAG_PATH, "r", encoding="utf-8"))
    if not isinstance(data, list):
        raise SystemExit("diagnoses.json must be a JSON array")
    out = []
    seen = set()
    for i, r in enumerate(data):
        if not isinstance(r, dict):
            raise SystemExit(f"diagnoses[{i}] must be an object")
        did = str(r.get("diagnosisId") or "").strip()
        name = " ".join(str(r.get("name") or "").split()).strip()
        if not did or not name:
            raise SystemExit(f"diagnoses[{i}] missing diagnosisId/name")
        if did in seen:
            raise SystemExit(f"duplicate diagnosisId: {did}")
        seen.add(did)
        aliases = r.get("aliases") or []
        tags = r.get("tags") or []
        if not isinstance(aliases, list) or not isinstance(tags, list):
            raise SystemExit(f"diagnoses[{i}] aliases/tags must be lists")
        aliases = [" ".join(str(a).split()).strip() for a in aliases if str(a).strip()]
        tags = [" ".join(str(t).split()).strip() for t in tags if str(t).strip()]
        source = str(r.get("source") or "doctordle").strip() or "doctordle"
        out.append({
            "diagnosisId": did,
            "name": name,
            "nameNorm": norm(name),
            "aliases": aliases,
            "tags": tags,
            "source": source,
        })
    out.sort(key=lambda x: (x["name"].lower(), x["diagnosisId"]))
    return out


def load_cases(diag_ids):
    cases = []
    seen = set()
    with open(CASES_PATH, "r", encoding="utf-8") as f:
        for line_no, line in enumerate(f, 1):
            line = line.strip()
            if not line:
                continue
            try:
                r = json.loads(line)
            except Exception as e:
                raise SystemExit(f"cases.jsonl line {line_no}: invalid JSON: {e}")
            if not isinstance(r, dict):
                raise SystemExit(f"cases.jsonl line {line_no}: must be an object")
            sv = r.get("schemaVersion")
            if sv != SCHEMA_VERSION:
                raise SystemExit(f"cases.jsonl line {line_no}: unsupported schemaVersion {sv!r}")
            case_id = str(r.get("caseId") or "").strip()
            source = str(r.get("source") or "").strip()
            source_id = str(r.get("sourceId") or "").strip()
            diag_id = str(r.get("diagnosisId") or "").strip()
            diagnosis = " ".join(str(r.get("diagnosis") or "").split()).strip()
            raw_clues = r.get("clues")
            if raw_clues is None:
                raw_clues = [r.get("clue") or ""]
            if not isinstance(raw_clues, list):
                raise SystemExit(f"cases.jsonl line {line_no}: clues must be list")
            clues = [" ".join(str(x or "").split()).strip() for x in raw_clues]
            clues = [x for x in clues if x]
            clue = clues[0] if clues else ""
            description = " ".join(str(r.get("description") or "").split()).strip()
            if not all([case_id, source, source_id, diag_id, diagnosis, clue]):
                raise SystemExit(f"cases.jsonl line {line_no}: missing required field")
            if case_id in seen:
                raise SystemExit(f"duplicate caseId: {case_id}")
            seen.add(case_id)
            if diag_id not in diag_ids:
                raise SystemExit(f"cases.jsonl line {line_no}: unknown diagnosisId {diag_id}")
            difficulty = str(r.get("difficulty") or "").strip()
            tags = r.get("tags") or []
            metadata = r.get("metadata") or {}
            if not isinstance(tags, list):
                raise SystemExit(f"cases.jsonl line {line_no}: tags must be list")
            if not isinstance(metadata, dict):
                raise SystemExit(f"cases.jsonl line {line_no}: metadata must be object")
            tags = [" ".join(str(t).split()).strip() for t in tags if str(t).strip()]
            cases.append({
                "caseId": case_id,
                "source": source,
                "sourceId": source_id,
                "diagnosisId": diag_id,
                "diagnosis": diagnosis,
                "clue": clue,
                "clues": clues,
                "clueNorm": norm(" ".join(clues)),
                "description": description,
                "difficulty": difficulty,
                "tags": tags,
                "metadata": metadata,
            })
    return cases


def main():
    diagnoses = load_diagnoses()
    diag_ids = {d["diagnosisId"] for d in diagnoses}
    cases = load_cases(diag_ids)

    os.makedirs(os.path.dirname(OUT_PATH), exist_ok=True)
    if os.path.exists(OUT_PATH):
        os.remove(OUT_PATH)
    conn = sqlite3.connect(OUT_PATH)
    try:
        cur = conn.cursor()
        cur.execute("PRAGMA journal_mode=OFF")
        cur.execute("PRAGMA synchronous=OFF")
        cur.executescript(
            """
            CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT NOT NULL);
            CREATE TABLE diagnoses(
                diagnosisId TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                nameNorm TEXT NOT NULL,
                aliases TEXT NOT NULL,
                tags TEXT NOT NULL,
                source TEXT NOT NULL
            );
            CREATE TABLE cases(
                caseId TEXT PRIMARY KEY,
                source TEXT NOT NULL,
                sourceId TEXT NOT NULL,
                diagnosisId TEXT NOT NULL,
                diagnosis TEXT NOT NULL,
                clue TEXT NOT NULL,
                clues TEXT NOT NULL,
                clueNorm TEXT NOT NULL,
                description TEXT NOT NULL,
                difficulty TEXT NOT NULL,
                tags TEXT NOT NULL,
                metadata TEXT NOT NULL,
                FOREIGN KEY(diagnosisId) REFERENCES diagnoses(diagnosisId)
            );
            CREATE INDEX idx_diagnoses_nameNorm ON diagnoses(nameNorm);
            CREATE INDEX idx_cases_diagnosisId ON cases(diagnosisId);
            CREATE INDEX idx_cases_source ON cases(source);
            """
        )
        for d in diagnoses:
            cur.execute(
                "INSERT INTO diagnoses(diagnosisId,name,nameNorm,aliases,tags,source) VALUES(?,?,?,?,?,?)",
                (d["diagnosisId"], d["name"], d["nameNorm"], json.dumps(d["aliases"], ensure_ascii=False), json.dumps(d["tags"], ensure_ascii=False), d["source"]),
            )
        for c in cases:
            cur.execute(
                "INSERT INTO cases(caseId,source,sourceId,diagnosisId,diagnosis,clue,clues,clueNorm,description,difficulty,tags,metadata) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                (c["caseId"], c["source"], c["sourceId"], c["diagnosisId"], c["diagnosis"], c["clue"], json.dumps(c["clues"], ensure_ascii=False), c["clueNorm"], c["description"], c["difficulty"], json.dumps(c["tags"], ensure_ascii=False), json.dumps(c["metadata"], ensure_ascii=False)),
            )
        meta = {
            "schemaVersion": str(SCHEMA_VERSION),
            "builtAt": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z"),
            "source": "masmacer/-doctordle (verbatim)",
            "diagnosisCount": str(len(diagnoses)),
            "caseCount": str(len(cases)),
        }
        for k, v in meta.items():
            cur.execute("INSERT INTO meta(key,value) VALUES(?,?)", (k, v))
        conn.commit()
    finally:
        conn.close()
    size = os.path.getsize(OUT_PATH)
    print(f"built {OUT_PATH}")
    print(f"diagnoses={len(diagnoses)} cases={len(cases)} size={size} bytes")


if __name__ == "__main__":
    main()
