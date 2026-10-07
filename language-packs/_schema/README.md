# Language Packs Schema & Governance

This directory defines the machine-readable schema and validation contracts for Aeris language source manifests.

## Key Rules
1. **Never write "latest"**: `unicodeVersion`, `cldrVersion`, and `compilerVersion` must be explicitly pinned.
2. **SPDX License Required**: Every dataset source must have an explicit SPDX license identifier (e.g. `CC0-1.0`, `MIT`).
3. **Fail-Closed Evaluation**: Licenses not explicitly listed on the allowlist fail closed during compilation.
