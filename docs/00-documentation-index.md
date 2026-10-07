# Aeris Keyboard — Documentation Index

> **Calm. Precise. Private.**
>
> A keyboard that helps you think, express, and stay in control.

---

## Documentation Package

| #  | Document                                                                          | Purpose                                                    | Status      |
|----|-----------------------------------------------------------------------------------|------------------------------------------------------------|-------------|
| 01 | [Product Requirements Document](./01-product-requirements-document.md)            | What Aeris must do and why                                 | ✅ Complete  |
| 02 | [Reference Design Architecture](./02-reference-design-architecture.md)            | High-level reference architecture and design rules         | ✅ Complete  |
| 03 | [Architecture Specification](./03-architecture-specification.md)                  | How the application will actually be built                 | ✅ Complete  |
| 04 | [Security & Privacy Specification](./04-security-privacy-specification.md)        | Threat model, data boundaries, permissions, telemetry      | ✅ Complete  |
| 05 | [UI/UX Specification](./05-ui-ux-specification.md)                                | Pixel experience, layouts, interactions, motion design     | ✅ Complete  |
| 06 | [Feature Specification](./06-feature-specification.md)                            | All features with behavior and acceptance criteria         | ✅ Complete  |
| 07 | [Data & Storage Specification](./07-data-storage-specification.md)                | Local storage, encryption, backup, data lifecycle          | ✅ Complete  |
| 08 | [API & Interface Specification](./08-api-interface-specification.md)              | Internal APIs, engine interfaces, extension points         | ✅ Complete  |
| 09 | [Test & QA Specification](./09-test-qa-specification.md)                          | Functional, performance, security and IME edge cases       | ✅ Complete  |
| 10 | [Architecture Decision Records](./10-architecture-decision-records.md)            | Key technical decisions with context and rationale         | ✅ Complete  |
| 11 | [Development Roadmap](./11-development-roadmap.md)                                | Development phases, milestones, and dependencies           | ✅ Complete  |
| 12 | [Feature Ticket Backlog](./12-feature-ticket-backlog.md)                          | Prioritized feature tickets for implementation             | ✅ Complete  |
| 13 | [Custom Layout System](./13-custom-layout-system-specification.md)                | Layout categories, editor, presets, per-language binding    | ✅ Complete  |
| 14 | [Gboard Functional Parity Audit](./14-gboard-functional-parity-audit.md)          | Gboard physical benchmarks and parity metrics              | ✅ Complete  |
| 15 | [Aeris Live Feature Verification](./15-aeris-live-feature-verification.md)        | IME on-device interactive feature matrix                   | ✅ Complete  |
| 16 | [Gesture Engine Verification](./16-gesture-engine-verification.md)                | Space glide and backspace delete gestures                  | ✅ Complete  |
| 17 | [Gboard Gesture Baseline](./17-gboard-gesture-physical-baseline.md)               | Physical gesture comparison against Gboard                 | ✅ Complete  |
| 18 | [Aeris vs Gboard Verification](./18-aeris-vs-gboard-gesture-verification.md)       | Head-to-head gesture comparison audit                      | ✅ Complete  |
| 19 | [English Prediction Core Verification](./19-english-prediction-core-verification.md) | Phase 2A prediction, autocorrect & undo verification      | ✅ Complete  |
| 20 | [English Prediction Quality Gate](./20-english-prediction-quality-gate.md)         | Phase 2A.1 quality gate audit, OOV & production readiness  | ✅ Complete  |
| 21 | [Hindi Prediction Core Verification](./21-hindi-prediction-core-verification.md)     | Phase 2B.1 Indic script core, InScript layout & benchmarks | ✅ Complete  |
| 22 | [Editor Layout Precedence Verification](./22-editor-layout-precedence-verification.md) | Invariant enforcement: Editor layout mode precedence       | ✅ Complete  |
| 23 | [Hindi Keyboard UX & Mapping Audit](./23-hindi-keyboard-ux-audit.md)               | Enhanced InScript mapping traceability, Unicode test suite | ✅ Complete  |
| 24 | [Language Source Policy & Provenance](./24-language-source-policy-and-provenance-framework.md) | Authoritative source hierarchy, SPDX license & provenance | ✅ Complete  |
| 25 | [Hindi InScript Source Audit & Freeze](./25-hindi-enhanced-inscript-source-audit.md) | Authoritative BIS IS 16350 audit, mapping traceability & freeze | ✅ Complete  |
| 26 | [Hindi Prediction Core Report](./26-hindi-prediction-core.md)                       | Phase 2B.1b prediction core, quality gate & provenance verification | ✅ Complete  |

---

## Reading Order

```
RDA (02)  ──►  Architecture Spec (03)  ──►  Security (04)
   │                  │
   ▼                  ├──► Custom Layout System (13)
 PRD (01)             ▼
   │           Data & Storage (07)  ──►  API/Interface (08)
   ▼
Feature Spec (06)  ──►  UI/UX (05)
   │
   ▼
Test & QA (09)  ──►  ADRs (10)  ──►  Roadmap (11)  ──►  Backlog (12)
```

### Recommended sequence for new team members:
1. **RDA** — Understand the governing principles before anything else
2. **Architecture Specification** — Learn the component structure
3. **PRD** — Understand what we're building and why
4. **Security & Privacy** — Privacy is a core product promise
5. **Everything else** — Based on role and need

---

## Document Conventions

- **MUST / SHALL** — Non-negotiable requirement
- **SHOULD** — Strongly recommended, deviation requires ADR
- **MAY** — Optional, team discretion
- **Engine** — A self-contained processing module with defined interfaces
- **Layer** — A logical grouping of related engines
- **Secure Typing Mode** — Privacy mode that disables learning and prediction in sensitive fields

---

## Version History

| Version | Date       | Author | Changes                          |
|---------|------------|--------|----------------------------------|
| 0.1     | 2026-08-31 | —      | Initial documentation framework  |
