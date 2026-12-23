# Refactor / cleanup report (rolling)

## 2026-12-23

### Behavior-preserving cleanup done
- Removed `plans.md` after merge into `PLAN.md`.
- Deduped `StatRow` / `LegendDot` UI components into `ui/components/ReportComponents.kt`.
- Renamed Stream UI to Osler UI across app code.
- Doctordle/QOTD/AI small-flow fixes (suggestion close/caret, QOTD direct open/done state, AI chat rename/stop).

### Data/storage refactors
- Added `OslerDb` (`osler.db`) as versioned local DB for Doctordle runs, QOTD history, achievements, achievement progress, index state.
- Added encrypted `.zip` backup/restore including `osler.db` with checksum/size bound and atomic rollback.
- QOTD report reads history/streak from DB first (settings fallback). Doctordle report merges daily history from DB.
- Added `OslerDb` v3 `module_search` unified offline index (question/flashcard/library/drug rows, tags/specialty, per-pack marker/row-count in `index_state`); index rebuilds on import/update and removes on pack delete.

### Search / ranking
- Search screen now includes QBank questions and uses unified DB-ranked results (token + specialty/tag prior) with existing per-pack deep search fallback.

### Tests added
- `StudyInsightsTest`: pure streak-from-history cases.

### Remaining (not done)
- Finish DB as sole source for durable QOTD/Doctordle reads/writes (settings still dual-written in some flows).
- Broader dedup inventory (jscpd/detekt/manual) and more pure-helper extraction/tests.
- Full Phase 4 hardening audit and fixes (WebView/sanitization/network logging/supply-chain/runtime verification).
