#!/usr/bin/env python3
"""
Aeris Keyboard — GitHub Milestones & Issues Setup Script
Creates standard labels, 3 milestones, and 6 high-value actionable issues.
"""

import subprocess
import json
import sys

REPO = "amitkumar-bit/aeris-keyboard"

LABELS = [
    ("performance", "Touch and actuation latency, frame budget", "b60205"),
    ("typing", "Typing flow, key sequencing, stroke timing", "0e8a16"),
    ("touch", "Touch boundary, contact arbitration, hitbox geometry", "1d76db"),
    ("haptics", "Tactile feedback, vibration timing and waveforms", "5319e7"),
    ("ui", "Surface rendering, key drawing, themes, canvas", "e99695"),
    ("prediction", "Next-word suggestions, autocorrect, lexicon scoring", "fbca04"),
    ("language", "Language packs, InScript, transliteration, conjuncts", "c2e0c6"),
    ("security", "Air-gapped verification, permission audits, privacy", "000000"),
    ("release", "Release engineering, Play Store, signing, packaging", "6f42c1"),
    ("research", "Empirical benchmarking, user studies, acoustic/optical logs", "c5def5"),
    ("blocked", "Blocked by external dependency or upstream issue", "e11d21"),
    ("needs-device-test", "Requires verification on physical hardware", "f9d0c4"),
    ("P0", "Critical blocker: Must resolve before release", "b60205"),
    ("P1", "High priority: Core quality and typing feel", "d93f0b"),
    ("P2", "Medium priority: Quality polish and optimizations", "fbca04")
]

MILESTONES = [
    {
        "title": "M1 — Flagship Touch Core",
        "description": "Tactile touch-to-glyph actuation coherence, two-thumb arbitrated ordering, optical edge geometry."
    },
    {
        "title": "M2 — UI / Haptic / Prediction Polish",
        "description": "Calibrated haptic waveforms, low-latency prediction ranking, Hindi/Hinglish vocabulary tuning."
    },
    {
        "title": "M3 — Store Launch",
        "description": "Signed release artifacts, Play Console setup, privacy & data safety audit, store listing assets."
    }
]

ISSUES = [
    {
        "title": "P0 — Contact response coherence",
        "milestone": "M1 — Flagship Touch Core",
        "labels": ["P0", "touch", "performance"],
        "body": """### Problem
When typing at rapid cadences (>40 WPM), touch contact initiation (ACTION_DOWN) and departure (ACTION_UP) events occasionally produce disjoint visual feedback states where key highlighting lags behind the physical thumb motion.

### Evidence
- Trace logs demonstrate that key un-highlight visual clearing fluctuates under multi-pointer load.
- Surface redraw requests during rapid down-up transitions occasionally batch across two display vsync periods.

### Acceptance Criteria
- Touch down to visual highlight latency strictly <= 8ms on a 120Hz display.
- Key un-highlight must commit on the immediate next display frame after pointer release without lingering.
- Zero stuck highlight states during rapid two-finger drumming on adjacent keys.

### Known Constraints
- Must render via unified AerisKeyboardSurface hardware canvas; no separate View invalidations.
- Invariant visualBounds != touchBounds separation must remain intact."""
    },
    {
        "title": "P0 — Two-thumb semantic ordering",
        "milestone": "M1 — Flagship Touch Core",
        "labels": ["P0", "typing", "touch"],
        "body": """### Problem
During fast alternating two-thumb typing, overlapping touch intervals (where Thumb B touches down a few milliseconds before Thumb A lifts) can invert the intended character order if pointer arbitration strictly relies on ACTION_UP.

### Evidence
- Typing "the" rapidly can register as "teh" or "hte" when the second thumb touches down before the first completes its upward stroke.
- Temporal overlap window spans 15ms to 45ms during continuous burst typing.

### Acceptance Criteria
- Actuation order must preserve the chronological intention determined by touch down timestamp (eventTime) and spatial confidence, not purely release timing.
- Overlapping thumb down events must correctly commit preceding keystroke before registering succeeding keystroke.
- Regression test suite covering alternating left/right thumb touch streams passes 100%.

### Known Constraints
- Touch event timestamps from MotionEvent.getEventTime() must be used rather than system wall clock time.
- Zero latency penalty added to single-finger typing."""
    },
    {
        "title": "P1 — Key geometry / optical target sizing",
        "milestone": "M1 — Flagship Touch Core",
        "labels": ["P1", "touch", "ui"],
        "body": """### Problem
Keys situated near the display edges (e.g., 'Q', 'P', 'A', 'L', and outer punctuation) exhibit a higher miss-rate than center keys due to thumb reach geometry and bezel proximity.

### Evidence
- Spatial error ellipses show outward bias on edge keys.
- Center keys have symmetric landing distributions while outer keys cluster 2-4dp inward or outward.

### Acceptance Criteria
- Implement dynamic edge-padding expansion in touch-engine hit testing without altering visible key bounding boxes.
- Effective touch hitbox for edge keys expands into keyboard horizontal margins.
- Error rate on 'Q' and 'P' in rapid typing reduced to match center row keys.

### Known Constraints
- Permanent invariant: Visual bounds (visualBounds) must remain strictly unchanged at 10dp corner radius and standard column proportions. Only touchBounds may expand."""
    },
    {
        "title": "P1 — Haptic physical quality",
        "milestone": "M2 — UI / Haptic / Prediction Polish",
        "labels": ["P1", "haptics"],
        "body": """### Problem
Default system vibration feedback produces a generic buzzy sensation on devices with advanced linear resonant actuators (LRA / haptic engines).

### Evidence
- Single generic vibration millisecond duration triggers motor spin-up lag and lingering rumble.
- Lack of amplitude modulation leads to muddy tactile sensation during fast typing bursts.

### Acceptance Criteria
- Use VibrationEffect.createPredefined(EFFECT_CLICK) or createWaveform with calibrated amplitudes on API 29+.
- Haptic impulse duration <= 12ms with sharp cutoff.
- Consecutive strokes within 50ms modulate amplitude slightly to prevent resonant motor buildup.

### Known Constraints
- Must gracefully fall back to legacy Vibrator patterns on API 26-28 devices.
- Must respect system-wide haptic feedback disabled setting and user in-app preference."""
    },
    {
        "title": "P1 — Prediction / word quality",
        "milestone": "M2 — UI / Haptic / Prediction Polish",
        "labels": ["P1", "prediction", "typing"],
        "body": """### Problem
Candidate suggestions sometimes prioritize low-frequency archaic dictionary entries over high-frequency conversational words, especially during mixed Hinglish typing.

### Evidence
- Typing conversational Hindi phrases in Roman script (e.g. "kya kar rahe ho") occasionally ranks formal dictionary unigrams above common spoken conversational phrasing.
- Bigram transitional probabilities do not sufficiently weight recent conversational context.

### Acceptance Criteria
- Frequent conversational vocabulary must rank first in top-3 suggestion rail.
- Autocorrect rollback on backspace must reliably restore the exact typed literal characters.
- In sensitive password/PIN/phone fields, suggestion rail must remain strictly collapsed at 0dp.

### Known Constraints
- Model and lexicon must execute 100% locally on-device with zero network requests.
- Vocabulary learning must remain in transient RAM and never persist sensitive data to disk."""
    },
    {
        "title": "Release — Play Store launch readiness",
        "milestone": "M3 — Store Launch",
        "labels": ["release"],
        "body": """### Problem
Final pre-launch verification required before initial Google Play Store internal track release.

### Evidence
- Fastlane lanes and release validation workflows are implemented, but manual initial Play Console app creation and API linking are pending maintainer credentials.

### Acceptance Criteria
- Signed release AAB successfully built with upload key.
- AndroidManifest.xml verified free of android.permission.INTERNET.
- Data Safety declaration confirmed: zero data collected or shared.
- Store listing metadata (en-US title, short/full descriptions) validated.
- Manual initial upload of release bundle to Play Console Internal Testing track.

### Known Constraints
- Never commit signing keystores or passwords to Git.
- Production track release requires explicit human confirmation."""
    }
]

def run_command(cmd):
    result = subprocess.run(cmd, capture_output=True, text=True)
    return result.returncode == 0, result.stdout.strip(), result.stderr.strip()

def main():
    print("Setting up GitHub Labels, Milestones, and Issues for:", REPO)
    
    # 1. Labels
    print("\n[1/3] Creating Labels...")
    for name, desc, color in LABELS:
        cmd = ["gh", "label", "create", name, "--description", desc, "--color", color, "--repo", REPO, "--force"]
        ok, out, err = run_command(cmd)
        print(f"  Label '{name}': {'OK' if ok else err}")

    # 2. Milestones
    print("\n[2/3] Creating Milestones...")
    for m in MILESTONES:
        cmd = ["gh", "api", "-X", "POST", f"/repos/{REPO}/milestones", "-f", f"title={m['title']}", "-f", f"description={m['description']}"]
        ok, out, err = run_command(cmd)
        print(f"  Milestone '{m['title']}': {'OK' if ok else err}")

    # 3. Issues
    print("\n[3/3] Creating Issues...")
    for issue in ISSUES:
        cmd = [
            "gh", "issue", "create",
            "--repo", REPO,
            "--title", issue["title"],
            "--body", issue["body"],
            "--milestone", issue["milestone"]
        ]
        for label in issue["labels"]:
            cmd.extend(["--label", label])
        ok, out, err = run_command(cmd)
        print(f"  Issue '{issue['title']}': {'OK' if ok else err}")

if __name__ == "__main__":
    main()
