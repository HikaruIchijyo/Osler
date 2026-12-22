# DESIGN.md — shared design language

Read this file BEFORE adding or changing any UI. It is the common design language for all of this
developer's apps. Osler is the reference implementation (`app/src/main/java/com/osler/app/ui`).
Other apps copy the tokens and rules; only names/palette accents may differ.

## 1. Principles
1. **Calm, dense, readable.** Dark-first, big display titles, quiet surfaces, one accent.
2. **One accent for everything interactive or stateful** (selected, progress, primary action, highlight).
3. **Identity colour is decoration only.** Per-subject/bank/book colours go on small tiles, dots and
   covers (`LocalOsler.current.tints`, `tones`), never on bars, buttons or selection.
4. **Coral = attention.** Wrong answers, "review needed", destructive. No yellow/amber except warnings.
5. **Never hand-roll a card.** Use the shared components below so Classic, Osler UI and Glass all work.

## 2. Styles (Settings → Appearance)
| Setting | Values | Notes |
|---|---|---|
| Interface style | Osler UI (default) / Classic | `LocalOsler.current.oslerUi` |
| Theme | Light / Dark / System / AMOLED | **Classic only.** Osler UI renders Dark with glass always on; Light is hidden while glass is on |
| Glass | on / off | **Classic only.** Always on in Osler UI; glass surfaces are dark-only |
| Dynamic colour | on / off | Android 12+: accent, containers, tiles and decorative tones come from the wallpaper |
| Accent | Pandan lime (Osler UI default), Teal (Classic default), others | `Accents`; hidden while dynamic colour is on |

Every new screen MUST look right in: Classic + Osler UI, Light + Dark + AMOLED, Glass on + off.

## 3. Tokens (never hard-code colours, sizes or fonts in screens)
- **Colour**: `MaterialTheme.colorScheme` only. Osler UI dark = Ink (`#0B0C0F`, text `#F5F1E8`),
  light = ivory (`#F5F1E8`). Tinted tiles: `LocalOsler.current.tints.bg(i)/fg(i)`.
  Status tones: `LocalOsler.current.tones` (`rose` = coral in Osler UI).
- **Type**: Classic = Inter. Osler UI = Figtree (UI) + Bricolage Grotesque (display: `displaySmall`,
  `headlineMedium/Small`, `titleLarge`). Reader/question stems = Merriweather (`StemStyle`).
  Always use `MaterialTheme.typography.*`, never raw `fontSize` (except decorative initials).
- **Shape**: use `MaterialTheme.shapes.*` (Osler UI: 8/12/18/24/32). Buttons: `btnShape()`
  (pill in Osler UI). Circles/pills for icon buttons, chips, tabs, dock.
- **Spacing**: screen side padding 20–24dp; vertical rhythm 10–12dp between cards; card padding 16dp;
  list row padding 14–16dp; bottom inset = `LocalDockInset.current + 24.dp` on dock screens.
- **Touch**: min 44dp targets; every icon has a `contentDescription`.
- **Icons**: `OslerIcons` resolves the family from Settings › Appearance. Rounded/Outlined/Filled/Sharp
  are Material, Lucide is the 24 pt line set under `ui/icons`, Line is Baton's single 2 dp round
  stroke drawn over the current silhouette, Glyph is Sleeve's thin `‹ ✓ ✕ + −` vocabulary. All
  families share the 24 pt grid and optical size, so layout never shifts with the style.

## 4. Glass rules (important)
Glass = translucent `surfaceContainerLow` / `surfaceContainerHighest` + lit gradient border over a
glow backdrop (`Modifier.oslerGround()`, `glowBackdrop`).
- **Never** `copy(alpha = …)` on `surfaceContainer*` or `outlineVariant` — they are already translucent
  and the override makes them opaque white. Use `.fade(f)` (multiplies alpha).
- Cards/rows: `HairlineCard` (uses `cardBorder()`), never `Surface` with a custom border colour.
- Menus, dialogs, sheets use the opaque tokens (`surfaceContainer`, `surfaceContainerHigh`).
  Do not use those two for ordinary cards (they will look flat/opaque in glass).
- Floating bars (dock, start bar) must stay mostly opaque so scrolled text never shows through
  (glass dock sits on the translucent glass token, with a faint `primary` gradient at the top).
- Cross-platform (KMP/iOS) apps can use https://github.com/Majid460/glasskit for the native
  Liquid Glass tab bar on iOS. Osler is Android-only and uses its own dock.

## 5. Components (use these, in `ui/components` and `ui/screens/Common.kt`)
| Need | Use |
|---|---|
| Screen with big title + list | `TopLevelScreen(title, subtitle) { items }` |
| Secondary screen header | `BackBar(title, onBack, trailing)` (round back + display title in Osler UI) |
| Card / list row container | `HairlineCard(onClick)` |
| Section heading | `SectionLabel` / `SectionHeader` (heading in Osler UI, boxed label in Classic) |
| Primary / secondary action | `PillButton`, Material `Button` with `shape = btnShape()` |
| Icon button | `RoundIconButton` |
| Icons | `OslerIcons` — style from Settings › Appearance: Rounded, Outlined, Filled, Sharp, Lucide, Line, Glyph |
| Tabs / filters | `Segmented` (2–4 short options), `FilterPill` rows (scrollable, 4+) |
| Exact-selection highlights | `HighlightableText(text, marks, editing, style, activeColorId, onActiveColorChange, onMarks)` (edit mode, palette row) / `OslerSelectableText(text, style, marks, onSearch, onHighlight)` (read mode) + `data/HighlightMark` |
| Settings choice row | `Segmented` / `FilterPill`; imported content fonts use a radio row with a delete action |
| Note images | `NoteImageControls` (add/paste/remove thumbnails in an editor) / `NoteDisplay` (plain text + up to 3 thumbnails) + `data/NoteImages` (`noteEditorText`, `noteEdited`, `sanitizeNoteText`) |
| Leading tile | `InitialsChip` (letters), `IconChip` (icon) |
| Progress | `ProgressRing`, `ProgressHairline` (accent colour) |
| Navigation row | `NavRow` |
| Hub tiles (Clinical, Study, More) | `HubGrid(entries) { HubTile }` — two per row, last odd tile stays half-width |
| Empty/loading | centered `CircularProgressIndicator` or icon chip + title + body |
| Bottom nav | `OslerDock` (2–5 destinations; contents and edge from Settings › Navigation; icon-only lime circle in Osler UI) |
| Hero (Home, bank page) | glow backdrop + `displaySmall` title + one lime pill CTA |

### Bottom sheets
- Use Material 3 `ModalBottomSheet` for contextual actions/pickers (module actions, bank group picker).
- `rememberModalBottomSheetState(skipPartiallyExpanded = true)`; set `containerColor = MaterialTheme.colorScheme.surfaceContainer` and `contentColor = MaterialTheme.colorScheme.onSurface` so sheets stay readable in Glass mode.
- Content: 20dp horizontal padding, clear title (`titleSmall`/`titleMedium`) + muted helper text, action rows/switches/dividers with >=44dp touch targets; dismiss on selection when appropriate.
- Prefer inline cards for persistent controls (e.g. export scope); use sheets for secondary/contextual actions.
- **Module save/share format chooser**: when saving/sharing a module, show a small `AlertDialog` with `Osler pack` / `Mingming style` choices (confirm/dismiss actions) before launching the document picker/share sheet.

## 6. Screen recipes
- **List screen** (library TOC, drugs, tools): `BackBar`/`TopLevelScreen` → search field (pill) →
  optional `FilterPill` row → `HairlineCard` rows: `InitialsChip` + title (`titleMedium`) +
  meta (`bodySmall`, `onSurfaceVariant`) + chevron. Count/heading via `SectionLabel`.
- **Detail / reader / monograph**: `BackBar` with bookmark trailing; header `HairlineCard`; one
  `HairlineCard` per section, section title in `primary`, body in reader style.
- **Calculator**: inputs card (labelled fields, unit suffix) → result card (label `labelSmall`,
  value `headlineMedium`, interpretation in accent/coral) → muted disclaimer. Disclaimer is the only
  amber text.
- **Quiz**: stem card → tools row (`FilterPill`-like chips) → options → floating Cancel + Submit pills.
- **Settings**: a `NavRow` category list (`Appearance`, `Navigation`, `Question bank`, `Reader`,
  `Behaviour`, `Library`, `Study data`, `About`); each opens a `BackBar` sub-page of grouped
  `HairlineCard`s, 12–14dp between controls, every option with a one-line `bodySmall` description.
  System back closes the sub-page. `Appearance` shows the theme (Light/Dark/System/AMOLED) and
  glass controls only in Classic: Osler UI is always dark with glass, so it shows a one-line note
  instead. `Navigation` holds the dock position `Segmented` and one `DockRow` per slot (move up /
  down, remove) plus a `DockAddRow` per unused screen; Home is locked and the bar needs 2–5 items.
  New settings must apply to both styles.
- **Hub screen** (Clinical, Study, More): `TopLevelScreen` → `SectionLabel` per group → `HubGrid` of
  `HubEntry` tiles (`IconChip` + title + one-line meta). Two per row; an odd last tile stays
  half-width. These are root destinations, so the dock stays visible, and every hub screen keeps a
  tile on More so it stays reachable when unpinned. Dock taps are history: opening Clinical from
  More and swiping back returns to More, not to Home.
- **Notebook** (Library → Notes): `BackBar` → search field (pill) → one `HairlineCard` per pack,
  a `SectionLabel` per topic, then note rows (`titleMedium` item title, `bodyMedium` note,
  `bodySmall` pack · topic · `#tag`). Tap opens the item; long-press offers Edit/Delete. Empty
  state = `IconChip` + title + one-line body. Notes in the reader and quiz use the same
  `HighlightableText` per-mark highlight colours. A note may hold up to six inline JPEG images as
  bounded `[[osler-img:data:image/jpeg;base64,…]]` tokens: editors use `NoteImageControls` and show
  `noteEditorText`/`noteEdited` so raw tokens never appear, lists use `NoteDisplay`, and
  `StudyStore.setNote` re-sanitizes on every write. Images are re-encoded on insert (EXIF stripped),
  capped at 700 KB each, and live inside the note string so a backup carries them with no file paths.
- **About**: `HairlineCard` with `BrandMark`, version, a one-line description, then either a
  "Version x is available" line with *Release notes* / *Later* pills, or a `labelLarge` primary
  text action to check again.
- **Hero page**: full-bleed glow, round back button (secondary pages), big title, meta, lime CTA.
- **Export card** (bank page, after the subject/system lists): `HairlineCard` with `IconChip` +
  title + live count meta, an optional `FilterPill` (*Wrong answers only*), then two `PillButton`s
  side by side (primary PDF, `tonal` Anki), a muted footer hint and an inline status line in
  `primary`. Never a sheet: scope and count stay visible, and the card disables itself when the
  filtered pool is empty.

- **Search results grouped by source**: `TopLevelScreen("Search")` with a pill `OutlinedTextField`
  (52dp min height, leading search icon, trailing clear 44dp icon when non-empty, `ImeAction.Search`,
  focus on open). Below it, horizontal `FilterPill` scope chips (All + kinds present in cached
  results) with counts; chips filter cached results only (no rerun). A summary line shows
  `"N results in M sources"` plus an `Expand all` / `Collapse all` text action. Results are grouped
  into collapsible `HairlineCard` source groups: 40dp tinted `IconChip` (kind tone), pack name,
  match count, chevron (`expandVertically + fadeIn`). Each group shows up to 3 hit rows; hits use
  case-insensitive `Regex.escape` query highlighting via `AnnotatedString` with
  `primary.fade(.30f)` background. `"Show all N"` opens the full source-results view. First 2
  groups expanded by default; expanded/show-all state is `rememberSaveable`. Empty-query state shows
  last 8 recent searches (tap reruns, long-press/X removes, Clear action) and "Search in" chips;
  no-results state shows a calm `HairlineCard` message. `LazyColumn` stable keys, no nested
  vertical scroll, IME-safe layout, bottom spacer respects dock inset; qbank/question results are
  excluded from global search.
- **Bookmarks** (Study → Bookmarks): `BackBar` → search field (pill) → `HairlineCard` rows with
  `IconChip` + title + meta (`type · pack`). Tap opens a detail `HairlineCard` with Open/Remove
  actions; Open routes to the saved question/article/drug/flashcard target. Empty state uses the
  shared calm icon+title+body pattern. Bookmark toggles across question/reader/drug/flashcard show a
  short toast for saved/removed feedback. The saved state is shown by tint on a single bookmark
  icon: accent colour when saved, neutral tint when not.
- **QOTD streak report**: answered QOTD opens a `BackBar("QOTD streak")` report screen (not the quiz
  results screen). Summary `HairlineCard` shows streak + 30-day accuracy; a monthly calendar grid
  uses small day cells (`primary`/tones for correct, `rose` for incorrect/missed, muted for no data)
  with a compact legend; an Analysis `HairlineCard` gives a short plain-language summary. The
  monthly attempted count includes today's answer even before its history entry is written. A single
  QOTD question uses an `Analysis`/`Done` action (never "See results"); only bank sessions show
  results. Today's question is resolved once per day and cached, so revisiting Home doesn't re-pick
  it; the answered/unanswered display still comes live from settings.
- **Native text selection**: long-form readable text (question stem, reader body, drug section body,
  flashcard text) uses `OslerSelectableText` — a native selectable `TextView` with Android's own
  floating selection ActionMode. Long-press shows native handles with Copy / Select all / Share;
  Search and Highlight are added into that same menu where supported. Search and Highlight read the
  exact selection offsets from the view and never write to the clipboard: only Android's built-in
  Copy does. Selection highlight uses `primary.fade(.30f)`; no `copy(alpha=...)` on theme tokens.
  *Highlight* toggles: it adds the exact selected range as a highlight, or removes it when that same
  range is already marked. The visible Highlight chip in question and reader tool rows shares that
  state ("Highlight" / "Remove highlight") and is hidden when Settings → Appearance → "Highlight
  chip" is off; then the long-press tooltip is the only highlight path. The floating action mode is
  finished when the view leaves composition. Search from the tooltip opens the app's own Search
  screen seeded with the query.

- **Home sections (editable)**: Osler UI Home keeps the full-bleed Resume hero fixed. Below it render
  sections from a versioned `homeLayoutJson` setting (`HomeLayout`, ids: today/progress/categories/
  continue; default = Today, Progress, Continue visible, Categories hidden). Unknown/missing ids fall
  back to defaults; never crash. Progress is a one-line strip inside the hero
  (“N answered · X% correct · N day streak”). The “Today” row is 3 equal ~112dp tiles using
  `LocalOsler.current.tints` (Question of the day / Doctordle / Ask AI) that reuse existing state
  sources (QOTD answered/streak, Doctordle solved/guesses, AI opens chat home). A round pencil next
  to import opens an “Edit home” `ModalBottomSheet` (reorder Up/Down, Switch show/hide, Reset to
  default, Done). Persist order+visibility as one versioned JSON key; no new dependency.
- **Pinned input with upward suggestions**: For guess/search screens (Doctordle), keep the content in
  a `LazyColumn(Modifier.weight(1f))` and pin the input row to the bottom in a non-scrolling Column
  with `imePadding()` + `navigationBarsPadding()` so the field is never hidden by the keyboard.
  Show suggestions as a card directly above the field (max 5 rows, >=44dp touch targets, matched
  prefix highlighted in `primary`), opening upward; tap fills the field. Submit is a 52dp round
  accent icon button with contentDescription.

## 7. Colour usage checklist
- Selected / progress / CTA → `primary`. Text on it → `onPrimary`.
- Wrong / review / delete → `LocalOsler.current.tones.rose`.
- Correct → `primary` tint (not a separate green) in Osler UI.
- Highlights → per-mark palette background via `highlightColorFor(mark.colorId, primary)`; marks with no colour (id `-1`) fall back to `primary.fade(.28f)`. The selection preview uses the same helper at `.16f`, while the native selection toolbar keeps `primary.fade(.30f)`.
- Highlighter palette → `HighlightPalette` in `theme/Color.kt`: five fixed content hues (Yellow, Green, Blue, Pink, Purple; ids 0–4). These are content decoration like the identity tones, not theme tokens. Edit mode shows a palette row in `HighlightableText` and stores the chosen id as `c` on `HighlightMark`; read mode renders each saved mark in its own colour.

## 8. Adding a feature (checklist)
1. Reuse a recipe from §6 and components from §5. If none fits, extend a shared component, don't fork.
2. No hard-coded `Color(0x…)`, `fontSize`, `RoundedCornerShape(n)` in screens (use tokens/`btnShape`).
3. Check Classic/Osler UI × Light/Dark/AMOLED × Glass in a screenshot.
4. Respect `LocalDockInset` and `LocalDockTop`, status/navigation bar insets and the IME. A bar at
   the top pads the top of `TopLevelScreen`; a hidden bar (inset 0) leaves both system bars to the
   screen.
5. Update this file if you add a component or token.
