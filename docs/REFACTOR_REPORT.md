# Refactor report — security pass + optional AI improvements

Scope: the `hardening/2026-12-21` pass plus the requested AI improvements. No on-disk pack format
changed; backup format kept v1-compatible.

## 1. Pack access (log spam + query pruning)

- `PackCatalog.rowOf` now derives the pack kind first and only runs question/subject/system
  queries for QBank packs. Other pack kinds (library, flashcards, other) no longer produce
  "no such table" query failures.
- `PackRepository.withDb` demotes an expected "no such table" failure to a debug log instead of
  WARN, so multi-format packs no longer spam the log.
- `AiContext` no longer queries subject names for non-QBank packs and caps the built context at
  4,000 chars (was 6,000); question/explanation excerpts are capped at 1,000 / 1,600 chars.

## 2. Gemini client (token economy + model discovery + error mapping)

- `AiClient` no longer hardcodes `MODEL_OPTIONS`; models are fetched from Google's
  `GET /v1beta/models` with the same `x-goog-api-key` header (generateContent-capable models only).
- Token economy: `maxOutputTokens` 512 (was 1024), at most 6 history turns (800 chars each,
  4,000 total), answers capped at 2,400 chars (was 4,000), persona capped at 1,200 chars.
- `Result.Err` now carries a synthetic code so the UI can react: offline (-2), timeout (-3),
  network (-4), blocked (-5), parse (-6). HTTP errors keep their real code (400/401/403/429/…).
- `UnknownHostException` maps to an explicit offline message; timeouts get a distinct message.
- `systemPrompt(context, persona)` accepts a user-editable persona; the fixed security rules
  (untrusted `<<<REFERENCE>>>` data, no revealing instructions/keys, answer only the question)
  are always appended.

## 3. API keys (multi-key)

- `AiKeyStore` stores a list of keys (id, masked label, exhausted-until), each AES-GCM encrypted
  in Android Keystore with IV in preferences. The legacy single-key format migrates on first use.
- New API: `listKeys`, `loadKeys`, `loadFirstKey`, `addKey`, `removeKey`, `isExhausted`,
  `markExhausted`, `clearExhausted`.
- `Settings › AI → Keys` lists saved keys (masked), lets you remove one, and a Save key first
  verifies the key via `AiClient.testConnection` before storing it.
- `AiChatScreen` tries the saved keys in order; on a quota error (HTTP 429/403) it marks that
  key exhausted for 60 s and retries the same question with the next key, so the chat resumes
  where it stopped. A successful answer clears the exhaustion flag.

## 4. Settings / persistence

- `AppSettings` and `SettingsStore` gained `aiSystemPrompt` (empty = built-in default). The
  prompt is persisted with the other settings but never contains key material.
- Settings › AI now has tabs: Assistant (consent + instructions editor with Save/Reset),
  Model (Fetch models + picker; hidden until a key exists), Keys (key list + add; hidden until
  the AI assistant is on).

## 5. Tests

- Existing unit tests are unchanged and still pass; no new tests were added because the touched
  code paths need Android framework (Keystore, SQLite) and live Google endpoints.

## 6. Follow-up hardening pass

- `PackStore`: reject NUL/absolute/drive-letter zip entry names, cap compression ratio and manifest size, clean abandoned temp dirs, validate staged DB read-only with a quick integrity check and no trusted WAL sidecars.
- `PackRepository`: quote schema-derived SQLite identifiers via `ident()` instead of raw string interpolation.
- Lint: enabled core library desugaring for `java.time` on minSdk 24; replaced `produceState` usages flagged by lint with `LaunchedEffect` + local state (no behavior change).
