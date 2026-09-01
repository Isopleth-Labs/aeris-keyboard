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
