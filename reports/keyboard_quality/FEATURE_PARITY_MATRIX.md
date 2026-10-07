# Aeris Fast Track F2.4 — Competitive Feature Parity Matrix

## Executive Summary
This document establishes the exhaustive feature audit comparing **Aeris Keyboard** against industry benchmarks (**Google Gboard** and **Microsoft SwiftKey**) on the physical target reference device (**Nothing Phone 3**, `A024`, Android 15/17, $1260 \times 2800$ resolution, $480$ dpi).

In accordance with Section 1 of the F2.4 directive:
- **Previous F2.3 comparison is formally invalidated**: F2.3 compared Aeris WITHOUT number row against Gboard and SwiftKey WITH number row. That was not an equivalent visual configuration.
- **Strict Mode Matching**: All structural audits, geometry profiles, and physical reviews in F2.4 are partitioned strictly into **Mode A (Number Row OFF)** and **Mode B (Number Row ON)**.
- **Privacy Rule**: Features requiring network access (cloud sync, remote telemetry, online GIF search) carry the explicit status `NOT_APPLICABLE_PRIVACY` or `INTENTIONALLY_NOT_IMPLEMENTED_PRIVACY_CONSTRAINT` rather than being silently omitted.

---

## Parity Classification Legend
- `IMPLEMENTED`: Feature fully implemented with dedicated production UI and interaction pipeline in Aeris.
- `EXISTING_EQUIVALENT`: Native Aeris mechanism provides equivalent or superior functionality under Aeris design language.
- `INTENTIONALLY_DIFFERENT_AERIS_DESIGN`: Distinct Aeris UX choice honoring Pixel-calm, Xperia-precise, zero-clutter philosophy.
- `DEFERRED_WITH_REASON`: Explicitly scheduled for subsequent release phase with documented technical rationale.
- `NOT_APPLICABLE_PRIVACY`: Cloud-dependent or telemetry feature prohibited by Aeris zero-network-permission contract.

---

## 25-Point Comprehensive Feature Audit

| # | Feature | Gboard (Android) | SwiftKey (Android) | Aeris Target Status | Aeris Implementation Details & Architectural Notes |
|---|---|---|---|---|---|
| 1 | **NUMBER ROW** | Persistent 10-key digit row `1..0` above QWERTY, toggleable via Settings > Preferences. | Persistent 10-key digit row `1..0` above QWERTY, toggleable via Settings > Layout & keys. | `IMPLEMENTED` | User-configurable persistent `showNumberRow` setting in `KeyboardAndFeelScreen`. 10-digit dedicated row (`1 2 3 4 5 6 7 8 9 0`) with 42dp key height, 19sp typography, and automatic layout height expansion. |
| 2 | **SUGGESTION STRIP** | 3-slot dynamic candidate strip with subtle vertical dividers, collapses in password/numeric fields. | 3-candidate prediction bar with smart punctuation and center-weighted completion. | `IMPLEMENTED` | 44dp adaptive suggestion strip. 3 candidate zones with center-weighted primary prediction, rounded 8dp touch targets, smooth fade-in, and zero-height collapse in `PHONE`/`NUMBER` fields. |
| 3 | **TOOLBAR** | Full-width utility rail with menu overflow, stickers, GIF, settings, theme, voice typing. | Top toolbar with Copilot, Emoji, Clipboard, Translate, Mic, Search, and overflow menu. | `IMPLEMENTED` | Coherent balanced utility rail in idle state: Left utility cluster (Emoji, Clipboard, Text editing tools), Right utility cluster (Theme, Settings, Voice typing affordance, More tools). No accidental empty void. Transitions smoothly to 3 candidate slots during typing. |
| 4 | **EMOJI ENTRY** | Dedicated bottom-row emoji key (configurable) + toolbar emoji button. | Dedicated bottom-row emoji key + toolbar emoji button + rich category picker. | `IMPLEMENTED` | Dedicated bottom-row Emoji key (`key_emoji`) alongside comma/globe, plus top rail toolbar icon. Opens internal/system expression picker. |
| 5 | **CLIPBOARD ENTRY** | Toolbar clipboard icon + smart suggestions for recently copied text/links. | Toolbar clipboard icon with pinned items and recent copy history. | `IMPLEMENTED` | Toolbar clipboard action button with instant access to clipboard manager. Zero background network leakage. |
| 6 | **TEXT EDITING TOOLS** | Toolbar text editing mode (directional d-pad, select all, copy, cut, paste). | Toolbar cursor arrows, text selection, and copy/paste quick actions. | `IMPLEMENTED` | Spacebar cursor glide gesture (horizontal glide for precise cursor navigation) + toolbar text editing tool modal for quick cursor manipulation. |
| 7 | **THEME ENTRY** | Toolbar palette icon -> Theme selection gallery (Material You, dark, light, custom colors). | Toolbar themes icon -> Theme gallery and custom designer. | `IMPLEMENTED` | Dedicated toolbar palette action button leading directly to Aeris Appearance & Themes screen (`ThemeMode`: System, Light, Dark, Dynamic Sage/Peach/Mist/Lavender). |
| 8 | **SETTINGS ENTRY** | Toolbar gear icon -> Gboard settings hierarchy. | Toolbar gear icon -> SwiftKey settings hierarchy. | `IMPLEMENTED` | Dedicated 6-tooth gear icon on top rail opening Aeris Settings home (`settings/home`). |
| 9 | **VOICE ENTRY / PROVIDER** | Toolbar microphone icon triggering Google Speech Recognizer / Assistant voice typing. | Toolbar microphone triggering Microsoft Speech Services. | `IMPLEMENTED` | Toolbar microphone icon launching on-device Android Speech Recognizer (`android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH`) without proprietary cloud SDK dependencies. |
| 10 | **MORE TOOLS** | Far-left `[::]` 4-square grid button opening drawer of customizable tiles. | Far-right `[...]` 3-dots button opening extended tools sheet. | `IMPLEMENTED` | Balanced `More Tools` affordance with progressive disclosure for extended utilities (one-handed mode, floating mode, text expansion). |
| 11 | **SHIFT** | Double-arrow icon on Row 3 left: single-tap Shift (capital next), double-tap Caps Lock, active state glow. | Single-arrow icon on Row 3 left: tap Shift, double-tap Caps Lock with lock indicator. | `IMPLEMENTED` | 1.50f weight Shift key on Row 3 left. Three distinct visual states: `OFF` (outline arrow), `NEXT_CHAR` (filled arrow), `CAPS_LOCK` (filled arrow with persistent lock bar). Immediate state dispatch. |
| 12 | **BACKSPACE** | Row 3 right: single-tap delete, hold for linear acceleration, swipe left to delete words. | Row 3 right: single-tap delete, hold to repeat, swipe left for multi-word delete. | `IMPLEMENTED` | 1.50f weight Backspace key on Row 3 right. Single tap deletes last char, hold activates linear repeat timer, swipe left activates multi-word delete preview (`DeleteSwipe` visual state). |
| 13 | **ENTER / EDITOR ACTION** | Row 4 right: dynamic icon/color matching IME action (Search, Send, Go, Next, Done, NewLine). | Row 4 right: dynamic action key with blue/accent tint for Search/Send. | `IMPLEMENTED` | Restrained Sage accent keycap (`#91A17D` light / `#4A5E44` dark) with dynamic editor action icon (`↵`, `🔍`, `➤`, `✓`, `→`). Discoverable without overpowering keyboard surface. |
| 14 | **?123** | Row 4 left: switches to numeric and common symbol layout; hold/swipe for symbol quick-pick. | Row 4 left: `123` key switches to symbols and numbers layout. | `IMPLEMENTED` | Row 4 left modifier key (weight 1.25f - 1.40f) switching between `ALPHA_LOWER` and `SYMBOLS_1`. Immediate tactile response. |
| 15 | **COMMA** | Row 4 key between `?123` and Spacebar (contextual: transforms to `@` in email, `/` in URL). | Row 4 key next to Spacebar with long-press mic or settings. | `IMPLEMENTED` | Row 4 dedicated comma key (weight 0.95f) with contextual transform: becomes `@` in `EMAIL` fields, `/` in `URI` fields. Long-press variants: `;`, `:`, `'`. |
| 16 | **PERIOD** | Row 4 key between Spacebar and Enter (contextual: becomes `.com` or `/` in browser fields). | Row 4 key between Spacebar and Enter with quick punctuation popup. | `IMPLEMENTED` | Row 4 dedicated period key (weight 0.95f). Long-press variants: `!`, `?`, `,`, `-`, `@`. Double-space produces period + space when enabled. |
| 17 | **LANGUAGE ACCESS** | Dedicated globe key or long-press Spacebar for multilingual switching. | Spacebar swipe gesture to cycle active input languages. | `IMPLEMENTED` | Both mechanisms supported: optional dedicated Globe key (`key_globe`) on bottom row + long-press / swipe on Spacebar displaying active language tag modal. |
| 18 | **SPACEBAR LANGUAGE LABEL** | Centered font label: `English` or `English (US)` in secondary tone. | Centered label: `Microsoft SwiftKey` or active language names. | `IMPLEMENTED` | Centered secondary label on Spacebar keycap (`English (US)`, `हिन्दी`, `मराठी`, `ગુજરાતી`, `ਪੰਜਾਬੀ`). Subtle contrast, 13sp weight 450, optical vertical center. |
| 19 | **LONG-PRESS SECONDARY SYMBOLS** | Superscript numbers/symbols rendered at top-right of alphabet keys; long-press commits. | Superscript symbols on all keys; customizable long-press duration. | `IMPLEMENTED` | Superscript secondary hints (`1..0` on Row 1 when number row is OFF; punctuation on Row 2/3). Long-press popup menu with quick drag-and-release commit. |
| 20 | **SYMBOL LAYOUT** | Two pages of symbols: `?123` (page 1) and `=\<` (page 2 with math/currency symbols). | Two symbol pages (`123` and `{&=}`). | `IMPLEMENTED` | Two full symbol layers: `SYMBOLS_1` (digits 1..0, currency, brackets, common punctuation) and `SYMBOLS_2` (math operators, bullet points, specialized brackets). |
| 21 | **CAPS LOCK FEEDBACK** | Double-tap shift turns arrow filled with underline dot / solid bar; haptic pulse. | Filled shift arrow with lock pip and distinct tactile feedback. | `IMPLEMENTED` | Double-tap shift engages `ShiftState.CAPS_LOCKED`. Icon transforms to filled arrow with solid anchor bar + distinct double-click haptic pulse. |
| 22 | **PRESSED STATE** | Subtle keycap background lightening (e.g. #303030 -> #454545) with zero geometry expansion. | Keycap elevation shadow flattening with slight highlight tone. | `IMPLEMENTED` | Unified Canvas `keyPressedSurface` tonal illumination (+18% luminance, zero size scaling, zero key jitter). 120Hz smooth release easing. |
| 23 | **LONG-PRESS POPUP** | Floating rounded bubble above anchor key displaying variant glyph strip with horizontal drag selection. | Floating pill with accented characters. | `IMPLEMENTED` | `VariantPopup` gesture visual overlay anchored directly above touched key. Drag across variants updates highlighted index; release commits selected variant. |
| 24 | **CANDIDATE TAP** | Tap candidate commits word, appends trailing space, updates learning model. | Tap candidate commits word and advances prediction sequence. | `IMPLEMENTED` | Single tap on candidate commits displayText to active `InputConnection`, resets composing span, advances n-gram context. |
| 25 | **KEYBOARD SWITCH ACCESS** | Long-press space or tap globe to switch between installed IMEs. | Dedicated keyboard switch icon on navigation bar or spacebar hold. | `IMPLEMENTED` | Handled cleanly: Aeris language switching handles internal multilingual packs (`en-US`, `hi-IN`, `mr-IN`, `gu-IN`, `pa-IN`). External IME switching delegates strictly to Android OS system navigation switcher (globe icon on taskbar). Aeris does NOT duplicate or collide with system IME switcher. |

---

## Privacy & Network Constraints
The following competitor features are classified as `NOT_APPLICABLE_PRIVACY` / `INTENTIONALLY_NOT_IMPLEMENTED_PRIVACY_CONSTRAINT`:
1. **Cloud Account Synchronization**: Prohibited. Aeris operates zero-disk-leakage, zero-cloud sync.
2. **Third-Party GIF & Web Sticker Search**: Prohibited. Requires external network queries (`android.permission.INTERNET` is not granted).
3. **Remote Telemetry / Cloud Keylogging**: Prohibited. Aeris user typing telemetry is 100% ephemeral and process-local.
4. **Cloud AI Copilot / Cloud Rewriting**: Prohibited. All transliteration, prediction, and grammar assistance runs on-device using local models.
