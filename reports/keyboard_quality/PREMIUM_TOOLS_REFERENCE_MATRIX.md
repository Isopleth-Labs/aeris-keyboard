# Competitor Tools & Settings Architecture Reference Matrix

**Status**: ACTIVE EVIDENCE ANALYSIS (F2.17)  
**Methodology**: SCREENSHOT-DERIVED ONLY (from provided device captures)  
**Devices Analyzed**:
1. **Google Gboard** (Android 14/15, Nothing Phone Reference Capture)
2. **Microsoft SwiftKey** (Android 14/15, Nothing Phone Reference Capture)
3. **Aeris F2.17** (Nothing Phone 3 / A024)

---

## 1. Feature Surface & Tools Hierarchy Comparison

| Metric / Dimension | Google Gboard (Screenshot-Derived) | Microsoft SwiftKey (Screenshot-Derived) | Aeris F2.17 (Prototypes P1/P2/P3) |
| :--- | :--- | :--- | :--- |
| **Idle Rail Affordances** | 4-5 static icons (Grid, Stickers, GIF, Settings, Palette) | 7+ compact icons (Tasks, Stickers, Clipboard, Translate, Mic, Search, Overflow) | **1 Affordance (`[::]`) + Quiet Space + Mic** (Calm uncluttered hierarchy) |
| **Typing State Rail** | Chevron / Grid icon + Candidate strip | Down chevron + 3 Dominant candidates | **`[::]` (one tap away) + 3 Dominant candidates** |
| **Tools Access Distance** | 1 tap on 4-square grid icon | 1 tap on `...` overflow icon | **1 tap on `[::]` icon** |
| **Settings Reach Distance** | 1 tap from idle rail (if visible) or 1 tap inside tools | 2-3 taps (Toolbar $\rightarrow$ `...` $\rightarrow$ Settings) | **1 tap inside Tools header (`Tools -> [⚙]`)** in fixed invariant top-right |
| **Tools Open Layout Model** | 2-column rounded pill grid (Text editing, Translate, Floating, Feedback, Share, Undo) | Dense multi-row ribbon + popover panels | **3 User-Selectable Models**: P1 Quiet Grid (3-col), P2 Premium Cards (2-col), P3 Hybrid Reach |
| **First-Level Shipping Tools** | 6 pill tiles + 4 header utilities | 7 ribbon utilities + Copilot tooltip | **6 Functional Shipping Tools** (Clipboard, Text editing, Emoji, Theme, Language, Resize) |
| **Unimplemented / Dead Tiles** | None observed | "Ask Copilot" floating tooltip | **Strict Zero Dead Tiles Policy** |
| **Visible Icon Size** | $\sim 22\text{–}24\text{ dp}$ | $\sim 20\text{–}22\text{ dp}$ | **$24\text{ dp}$ standard ($22\text{ dp}$ headers)** |
| **Touch Target Area** | $48 \times 48\text{ dp}$ nominal | $\sim 36\text{–}40\text{ dp}$ (Dense ribbon) | **$\ge 48 \times 48\text{ dp}$ permanent invariant** |
| **Panel Height Bounds** | Replaces keybed ($100\%$ keyboard height) | Overlays candidate strip or slides up | **Replaces keybed strictly within keyboard bounds** (Zero IME window reflow) |
| **Visual Character** | Rounded pill containers, Material You dynamic | Microsoft Fluent, blue tooltips, dense icons | **Pixel-calm warm charcoal / sage**, restrained contrast, zero neon |
| **Thumb Reach Optimization** | Equal grid, some tools push higher | Horizontal ribbon at top (harder thumb reach) | **P3 Hybrid prioritizes top-4 frequent tools in primary reach zone** |

---

## 2. Screenshot-Derived Visual Analysis

### Google Gboard Reference Observations
- **Strengths**: Clear 2-column rounded card pills with leading icon + trailing chevrons. Direct Settings access in header.
- **Weaknesses**: Idle rail carries 5 competing utility icons when typing is inactive, creating visual noise.

### Microsoft SwiftKey Reference Observations
- **Strengths**: High utility density, extensive direct shortcuts.
- **Weaknesses**: Cluttered top ribbon with 7 competing icons; intrusive tooltips ("Tap here to ask Copilot for help when you need it"); small touch targets on top row.

### Aeris F2.17 Design Resolution
- Aeris adopts the **spatial discipline of Apple** (restraint, alignment, calm negative space), the **clear tool hierarchy of Gboard** (direct settings, organized cards), and the **Emil Kowalski motion & performance principles** (zero typing latency, dormant utility code, responsive ease-out transitions).
