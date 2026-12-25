# WINDOW_SURFACE_AUTHORITY.md — Authoritative Window & Surface Mapping

**Device**: Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37)  
**Display Specification**: $1260 \times 2800\text{ px}$ @ 480 dpi (`density = 3.0`), 120Hz OLED  
**Process Name**: `com.aeris.keyboard` (PID: 25046)  
**Target Phase**: Fast Track F2.17.5  

---

## 1. Authoritative Window & Surface Registry

| Logical Window Name | Window Manager Token / ID | SurfaceFlinger Surface Name | ViewRootImpl Identifier | Process | What UI It Renders |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`InputMethod`** | `Window{ca50a6f u0 InputMethod}` | `VRI-InputMethod#34183`<br>`ca50a6f InputMethod#34136` | `InputMethod/android.view.ViewRootImpl@d891cd6`<br>`(visibility=0)` | `com.aeris.keyboard` | **Unified IME Root Surface**:<br>1. **`AerisSuggestionStrip`**: 44dp toolbar (calm `[::]` tool affordance when idle; 3-candidate prediction strip when typing).<br>2. **`AerisKeyboardSurface`**: Single unified hardware-accelerated Canvas rendering 4 key rows (keys, labels, Shift icon, Backspace icon, Spacebar, Enter icon).<br>3. **`InKeyboardToolsPanel` (P2 Cards)**: Slide/fade animated panel replacing key surface when `[::]` is expanded (Header with `[X]` Close, "Tools", `[⚙]` Settings, and 6 tool cards: Clipboard, Text Editing, Emoji, Theme, Language, Resize).<br>4. **Bottom Chin Safe Area**: 48dp bottom clearance matching Android system navigation bar. |
| **`MainActivity`** | `Window{3004c64 u0 com.aeris.keyboard/com.aeris.app.MainActivity}` | `VRI-com.aeris.keyboard/com.aeris.app.MainActivity#34175` | `com.aeris.keyboard/com.aeris.app.MainActivity/android.view.ViewRootImpl@f968813`<br>`(visibility=0)` | `com.aeris.keyboard` | **Host Application Window**:<br>1. Companion settings UI (`HomeScreen`, `AppearanceScreen`, `SoundAndHapticsScreen`, etc.).<br>2. Onboarding setup flow (`OnboardingScreen`).<br>3. Diagnostic test harnesses (`TestInputHarnessScreen` with 11 `OutlinedTextField` editors, `HumanTouchCalibrationScreen`, `IconAuditScreen`).<br>*Note: When typing, this window recomposes and layouts the active `OutlinedTextField` on every key commit.* |

---

## 2. In-IME Component Hierarchy (Single Window Topology)

```mermaid
graph TD
    VRI["ViewRootImpl: InputMethod (VRI-InputMethod#34183)"] --> Decor["DecorView / SoftInputWindow"]
    Decor --> ComposeRoot["ComposeView (AerisKeyboardRoot)"]
    ComposeRoot --> SuggestionStrip["AerisSuggestionStrip (44dp Toolbar)"]
    SuggestionStrip --> ToolIcon["[::] Tools Affordance"]
    SuggestionStrip --> Candidates["Prediction Candidates (3-zone)"]
    ComposeRoot --> ContentBox["Box (258dp Matrix Area)"]
    ContentBox --> CanvasSurface["AerisKeyboardSurface (Hardware Canvas)"]
    ContentBox --> ToolsPanel["InKeyboardToolsPanel (P2 Cards, AnimatedVisibility)"]
    ToolsPanel --> ToolsHeader["Header: [X] Close (48dp) | 'Tools' | [⚙] Settings (48dp)"]
    ToolsPanel --> ToolsGrid["2x3 Grid (Clipboard, Edit, Emoji, Theme, Lang, Resize)"]
    ComposeRoot --> Chin["Bottom Chin (48dp Safe Area)"]
```

### Critical Architectural Finding
- **Zero Window Fragmentation**: In-IME Tools and Suggestion Strips do **NOT** spawn secondary Android Windows or detached Surfaces. 
- All keyboard matrix rendering, toolbar transitions, and P2 Tools panel animations occur strictly within the single `VRI-InputMethod` surface.
- Any frame rendered by the keyboard or tools panel increments the frame counter in `Window: InputMethod`.
- The companion app window `com.aeris.keyboard/com.aeris.app.MainActivity` is an independent window on SurfaceFlinger, rendering the host text field.
