# Architecture Documentation Index

This directory provides the index of authoritative architectural specifications and design decisions for Aeris Keyboard.

## Fast two-thumb typing

The [input contracts](../agent/ARCHITECTURE_CONTRACTS.md#invariant-12-contact-response-vs-semantic-commit-isolation) cover pointer feedback, ordered edits and spatial candidates. The [A024 comparison](../../reports/keyboard_quality/a024-delivery-spatial/README.md) separates physical contact, app rendering, display presentation and external editor output. See [current state](../agent/CURRENT_STATE.md) for the physical verdict and [next task](../agent/NEXT_TASK.md) for the outstanding checks.

---

## Architectural Source of Truth

- **Reference Design Architecture**: [02-reference-design-architecture.md](file:///docs/02-reference-design-architecture.md) — Source of truth for visual identity, key geometry, and tokens.
- **System Architecture Specification**: [03-architecture-specification.md](file:///docs/03-architecture-specification.md) — Source of truth for engine boundaries, module responsibilities, and system contracts.
- **Data Storage Specification**: [07-data-storage-specification.md](file:///docs/07-data-storage-specification.md)
- **API & Interface Specification**: [08-api-interface-specification.md](file:///docs/08-api-interface-specification.md)
- **Test & QA Specification**: [09-test-qa-specification.md](file:///docs/09-test-qa-specification.md)
- **Architecture Decision Records (ADRs)**: [10-architecture-decision-records.md](file:///docs/10-architecture-decision-records.md)
- **Custom Layout System**: [13-custom-layout-system-specification.md](file:///docs/13-custom-layout-system-specification.md)
- **Language Source Policy & Provenance Framework**: [24-language-source-policy-and-provenance-framework.md](file:///docs/24-language-source-policy-and-provenance-framework.md)
- **Language Model Packaging Strategy**: [30-aeris-language-model-packaging-strategy.md](file:///docs/30-aeris-language-model-packaging-strategy.md)

---

## Core Engine Modules

- **`touch-engine`**: Hit testing, touch boundary arbitration (`visualBounds != touchBounds`), and spatial likelihood.
- **`gesture-engine`**: Swipe gesture tracking, trajectory segmentation, and bounding box scoring.
- **`layout-engine`**: Keypad geometry calculation, BIS IS 16350:2016 InScript, Phonetic ITRANS, KrutiDev, and Remington Gail.
- **`prediction-engine`**: Next-word prediction, autocorrect transaction rollback, and spatial decoder.
- **`transliteration-runtime-android`**: Quantized ONNX neural transliteration runtime for Indic scripts.
- **`ime`**: Android `InputMethodService`, unified canvas rendering (`AerisKeyboardSurface`), and haptic actuation.
- **`app`**: Companion settings and layout management application.
