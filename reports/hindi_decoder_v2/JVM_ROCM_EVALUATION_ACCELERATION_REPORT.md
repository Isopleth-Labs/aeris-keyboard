# JVM / ROCm Hindi Evaluation-Acceleration Report

**Date**: 2026-09-24  
**Authority Program**: `HINDI_DECODER_V2_QUALITY_HARDENING_ITERATION_2`  
**Subsystem**: Transliteration Neural Beam Inference Engine  
**Hardware Target**: AMD Radeon RX 6700 XT (12 GB VRAM, `gfx1031`, RDNA2)  
**Host Platform**: Windows 11 x64 / JVM 21 (JetBrains Runtime 21.0.11)  
**Primary Finding**: The existing historical JVM/ROCm runtime achieves **100.00% exact numerical and candidate parity** against the production CPU ONNX model while delivering a **9.29x throughput speedup** (81.97 words/sec vs 8.82 words/sec) at Batch Size 64.

---

## 1. Executive Summary & Verdict

| Dimension | CPU ONNX Reference | Python DirectML Candidate | Historical JVM ROCm (Batch=1) | **Historical JVM ROCm (Batch=64)** |
| :--- | :--- | :--- | :--- | :--- |
| **Runtime Environment** | Python 3.14 + ORT 1.28.0 (CPU) | `.venv-directml` + ORT-DML 1.24.4 | JVM 21 + DJL 0.36.0 + TheRock ROCm 10.0 | **JVM 21 + DJL 0.36.0 + TheRock ROCm 10.0** |
| **Compute Device** | Intel/AMD x86_64 CPU (4 threads) | AMD RX 6700 XT (DirectX 12) | AMD RX 6700 XT (`gfx1031`) | **AMD Radeon RX 6700 XT (`gfx1031`)** |
| **Top-1 Exact Parity** | 100.00% (Authority) | 100.00% | **100.00% (584/584)** | **100.00% (584/584)** |
| **Top-3 Set Parity** | 100.00% (Authority) | 100.00% | **100.00% (584/584)** | **100.00% (584/584)** |
| **Top-3 Order Parity** | 100.00% (Authority) | 100.00% | **100.00% (584/584)** | **100.00% (584/584)** |
| **Mismatch Count** | 0 (Authority) | 0 | **0 (Zero)** | **0 (Zero)** |
| **Throughput (584 corpus)** | 8.82 words/sec | 2.12 words/sec | 3.79 words/sec | **81.97 words/sec** |
| **P50 Latency / Word** | 101.63 ms | 468.21 ms | 239.98 ms | **11.47 ms** |
| **Speedup vs CPU** | 1.00x (Ref) | 0.24x (**4.1x slower**) | 0.43x (**2.3x slower**) | **9.29x FASTER** |
| **Full Eval Time (22,680 w)** | **42.8 minutes** | ~178 minutes | ~99.7 minutes | **4.61 minutes** |
| **Production Decision** | Kept as Reference Authority | **ABANDONED** (API overhead) | Unbatched GPU Deprecated | **APPROVED FOR BULK DIAGNOSTICS** |

### Verdict
The historical JVM ROCm GPU stack (`gfx1031`) is **healthy, mathematically identical to production, and highly effective for bulk offline neural diagnostics when batched**. 
- Batch Size 1 is CPU-bound by GPU kernel launch overhead (~240 ms/word).
- Multi-word batched beam search ($B=32$ to $B=64$) saturates the RX 6700 XT compute units, reducing evaluation turnaround time from **~43 minutes to ~4.6 minutes** without altering any decoding decisions.

---

## 2. Environment Status & Reused Architecture

The investigation confirmed that Aeris never used a Python GPU runtime historically; Aeris's entire validated GPU acceleration infrastructure is native JVM-based.

```text
┌──────────────────────────────────────────────────────────┐
│              Gradle / JVM 21 (JBR-21.0.11)               │
│               com.aeris.training.backend                 │
└────────────────────────────┬─────────────────────────────┘
                             │
                             ▼
┌──────────────────────────────────────────────────────────┐
│              Deep Java Library (DJL 0.36.0)              │
│       ai.djl.pytorch:pytorch-engine:0.36.0 (Java)        │
└────────────────────────────┬─────────────────────────────┘
                             │
                             ▼
┌──────────────────────────────────────────────────────────┐
│    Custom Aeris JNI Bridge (C++ / Torch JNI Bindings)    │
│        aeris-pytorch-jni-2.11-experimental.jar           │
└────────────────────────────┬─────────────────────────────┘
                             │
                             ▼
┌──────────────────────────────────────────────────────────┐
│             TheRock ROCm 10.0.0 Native Layer             │
│   torch_hip.dll, amdhip64_7.dll, rocblas.dll, kpack      │
└────────────────────────────┬─────────────────────────────┘
                             │
                             ▼
┌──────────────────────────────────────────────────────────┐
│     AMD Radeon RX 6700 XT (Navi 22 / gfx1031 / 12GB)     │
└──────────────────────────────────────────────────────────┘
```

### Environment Verification Metrics
- **`AMD_GPU`**: `AMD Radeon RX 6700 XT` (PCI ID: `0x73DF`, Driver: `32.0.21045.5002`)
- **`AMD_ARCH`**: `gfx1031` (RDNA2, 40 Compute Units, 2560 stream processors, 12 GB GDDR6 VRAM)
- **`ROCM_RUNTIME`**: TheRock ROCm 10.0.0 (present at `training/spike/runtime/bin/`)
  - `torch_hip.dll` (SHA256 intact)
  - `amdhip64_7.dll`
  - `rocblas.dll`
  - `torch_gfx1031.kpack`
- **`DJL_ENGINE`**: `0.36.0` (`ai.djl.pytorch:pytorch-engine`)
- **`JNI_BRIDGE_STATUS`**: Validated and healthy via `aeris-pytorch-jni-2.11-experimental.jar`
- **`AMD_PREFLIGHT_STATUS`**: **PASS** (100% checks passed in `:training-tools:amdPreflight`)
- **Reused Components**:
  - `DesktopCanonicalReferenceGenerator.loadBlock()`: Loads the 126 transformer parameter tensors directly from `hi-IN.params`.
  - `CanonicalStudentTokenizer`: Provides canonical 64-token source vocabulary and 128-token Devanagari target vocabulary.
  - `AmdNativeRuntime.ensureLoaded()`: Guarantees deterministic loading of native AMD ROCm DLLs without mutating system PATH.

---

## 3. Model Equivalence & Weight Identity

A critical audit was conducted to verify that the GPU runner executes the exact same model state as the production ONNX model.

### Comparative Specification Ledger

| Feature / Contract | Production Authority (`hi-IN.onnx`) | JVM ROCm Stack (`hi-IN.params`) | Equivalence Status |
| :--- | :--- | :--- | :--- |
| **Model Weight State** | 7,487,616 parameters | 7,487,616 parameters (126 tensors) | **IDENTICAL** (Source Checkpoint) |
| **Weight Precision** | FLOAT32 (29.98 MB file) | FLOAT32 (29.95 MB file) | **IDENTICAL** (FP32) |
| **Source Tokenizer** | 64-token ASCII vocabulary | 64-token ASCII vocabulary | **IDENTICAL** |
| **Target Tokenizer** | 128-token Devanagari vocabulary | 128-token Devanagari vocabulary | **IDENTICAL** |
| **BOS Token Policy** | Single BOS (`<s>`, ID = 1) | Single BOS (`<s>`, ID = 1) | **IDENTICAL** |
| **EOS Token Policy** | `</s>` (ID = 2) | `</s>` (ID = 2) | **IDENTICAL** |
| **Virama Step 0 Mask** | ID = 77 (`्`), masked at Step 0 | ID = 77 (`्`), masked at Step 0 | **IDENTICAL** |
| **Pad Masking** | ID = 0, logit set to $-10^9$ | ID = 0, logit set to $-10^9$ | **IDENTICAL** |
| **Beam Search Width** | $K = 3$ | $K = 3$ | **IDENTICAL** |
| **Length Penalty Alpha**| $\alpha = 0.5$, $((5 + L) / 6)^{0.5}$ | $\alpha = 0.5$, $((5 + L) / 6)^{0.5}$ | **IDENTICAL** |
| **Max Decode Steps** | 16 | 16 | **IDENTICAL** |
| **Candidate Filtering**| Drop empty string candidates | Drop empty string candidates | **IDENTICAL** |

> [!NOTE]
> While the Android shipping bundle includes an optional INT8 quantized split ONNX (`hi-IN_encoder_int8.onnx` and `hi-IN_decoder_step_int8.onnx`, 8.04 MB), all Phase 7 and Phase 8 canonical diagnostic evaluation benchmarks use the authoritative full-precision `hi-IN.onnx` model (30.0 MB). The JVM ROCm runner uses the identical FP32 checkpoint weights.

---

## 4. Canonical Parity Corpus & Measured Parity

A representative parity corpus of **584 distinct items** was assembled from the authoritative frozen datasets in `language-packs/hindi/transliteration/held_out_authority/` and `AERIS_FINAL_ROMAN_HINDI_EVAL.tsv`.

### Corpus Composition
1. **`common_words`** (70 items): High-frequency conversational terms (`shukrawar`, `namaste`, `dhanyawad`, etc.)
2. **`uncommon_words`** (70 items): Lower-frequency and formal vocabulary (`aapas`, `sabkuch`, `prabandh`, etc.)
3. **`short_tokens`** (60 items): High-ambiguity short function words of length 2–4 (`ki`, `se`, `ko`, `me`, `ye`, `hai`, etc.)
4. **`long_tokens`** (65 items): Complex tokens with length $\ge 9$ (`shukrawarkarke`, `shukrawarpurvak`, etc.)
5. **`morphology`** (70 items): Productive converbs, causatives, abstract noun suffixes (`-kar`, `-ke`, `-ta`, `-pan`)
6. **`roman_variants`** (70 items): Natural colloquial variants, vowel elongations (`shuuukrawar`, `somwarrr`)
7. **`names_places`** (70 items): Personal names, cities, geographic entities (`amit`, `rahul`, `delhi`, `mumbai`)
8. **`ambiguous_forms`** (49 items): Polysemous forms requiring disambiguation (`main`, `is`, `bus`, `bank`, `party`)
9. **`typos`** (60 items): QWERTY adjacent-key substitutions and transpositions (`sgukrawar`, `simwar`, `sojwar`)

### Measured Parity Results

```text
======================================================================
  CPU vs GPU ROCM HINDI PARITY REPORT
  CPU Authority:      CPU (Intel/AMD x86_64, 4 intra_op threads)
  GPU Evaluated:      AMD Radeon RX 6700 XT (0x73DF, gfx1031)
  Corpus Size:        584 representative tokens (9 categories)
======================================================================
GPU_CPU_TOP1_EXACT_MATCH_RATE  = 100.00% (584/584)
GPU_CPU_TOP3_SET_MATCH_RATE    = 100.00% (584/584)
GPU_CPU_TOP3_ORDER_MATCH_RATE  = 100.00% (584/584)
GPU_CPU_MISMATCH_COUNT         = 0 (Zero)
```

### Breakdown by Category

| Category | Evaluated Items | Top-1 Exact Match | Top-3 Set Match | Top-3 Order Match | Mismatches |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **`ambiguous_forms`** | 49 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`common_words`** | 70 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`long_tokens`** | 65 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`morphology`** | 70 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`names_places`** | 70 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`roman_variants`** | 70 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`short_tokens`** | 60 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`typos`** | 60 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **`uncommon_words`** | 70 | **100.00%** | **100.00%** | **100.00%** | 0 |
| **AGGREGATE TOTAL** | **584** | **100.00%** | **100.00%** | **100.00%** | **0** |

---

## 5. Mismatch Taxonomy & Root-Cause Discovery

During initial prototype execution, 60 candidate discrepancies (98.63% Top-1 match) were observed. A strict discrepancy analysis isolated three distinct root causes, none of which were caused by floating-point or model weight differences:

1. **Virama Token ID Discrepancy (Masking Failure)**:
   - *Observation*: Initial GPU hypotheses for words like `samundar` emitted `['्समुंदर', 'असमुंदर', 'समुंदर']`.
   - *Root Cause*: `VIRAMA_TOKEN` in the runner was hardcoded to `79` instead of dynamically indexing `CanonicalStudentTokenizer.targetVocab.indexOf("्")`, which is `77`. Consequently, Virama was unmasked at step 0 on GPU.
   - *Remedy*: Changed `VIRAMA_TOKEN` to `CanonicalStudentTokenizer.targetVocab.indexOf("्")` (77).

2. **Empty String Handling (Early EOS Candidate)**:
   - *Observation*: GPU emitted `['आंधी', '', 'ांधी']` for `aandhi`, pushing the valid candidate `'ांधी'` from rank 2 to rank 3.
   - *Root Cause*: Hypotheses that immediately emit `EOS` produce an empty Devanagari string. Production Python ONNX explicitly filters `if deva_text:`, whereas the initial Kotlin prototype did not filter out empty strings before selecting Top-3.
   - *Remedy*: Filtered out empty strings before ranking candidates in Kotlin: `.filter { it.first.isNotEmpty() }`.

3. **Sorting Tie-Breaker Stability**:
   - *Observation*: Words with near-identical scores had slight rank swaps.
   - *Root Cause*: Kotlin was using a compound comparator `.thenByDescending { it.tokens.size }`, whereas Python used a stable single-key sort on normalized score.
   - *Remedy*: Aligned sorting strictly to `.sortedByDescending { it.normalizedScore }`.

Following these three alignments, **the mismatch count dropped from 60 to 0**, achieving 100.00% exact parity across all 584 tokens.

---

## 6. Batch Size Benchmark & Throughput Scaling

The benchmark was executed across bounded batch sizes ($B \in \{1, 8, 16, 32, 64\}$) on the identical 584-token workload.

### Empirical Scaling Table

| Execution Stack | Batch Size ($B$) | Total Time (s) | Throughput (words/sec) | P50 Latency (ms) | P95 Latency (ms) | Speedup vs CPU | Parity Rate |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **CPU ONNX (ORT 4-thread)** | 1 (seq) | 66.19 s | 8.82 | 101.63 | 208.84 | **1.00x** (ref) | 100.00% |
| **JVM ROCm (RX 6700 XT)** | **1** | 154.13 s | 3.79 | 239.98 | 462.41 | **0.43x** (slower) | 100.00% |
| **JVM ROCm (RX 6700 XT)** | **8** | 31.58 s | 18.49 | 56.03 | 71.72 | **2.10x** | 100.00% |
| **JVM ROCm (RX 6700 XT)** | **16** | 18.89 s | 30.91 | 32.62 | 41.44 | **3.50x** | 100.00% |
| **JVM ROCm (RX 6700 XT)** | **32** | 11.17 s | 52.26 | 18.62 | 23.62 | **5.92x** | 100.00% |
| **JVM ROCm (RX 6700 XT)** | **64** | **7.12 s** | **81.97** | **11.47** | **15.47** | **9.29x** | **100.00%** |

```text
THROUGHPUT SCALING (Words / Second):
CPU ONNX (8.82)         ████
ROCm B=1 (3.79)         ██
ROCm B=8 (18.49)        █████████
ROCm B=16 (30.91)       ███████████████
ROCm B=32 (52.26)       ██████████████████████████
ROCm B=64 (81.97)       █████████████████████████████████████████ (9.29x Speedup)
```

### Analysis of the Scaling Curve
1. **The Kernel Launch Wall at Batch 1**:
   At $B=1$, each step processes only 1 to 3 active hypotheses ($1 \times 64$ source, $3 \times \text{step}$ target). The 40 compute units of the RX 6700 XT remain >95% idle, and the execution is completely bottlenecked by host-to-device synchronization and JNI dispatch overhead (~240 ms/word vs CPU's 101 ms/word). This explains why DirectML failed earlier.
2. **Saturation via Grouped Hypothesis Batching**:
   By batching 64 words simultaneously, up to $64 \times 3 = 192$ hypotheses are evaluated in a single forward tensor call. GPU tensor cores and ALUs become saturated, amortizing kernel dispatch overhead across 192 paths.
3. **Single Bulk Transfer Optimization**:
   Replacing per-hypothesis GPU tensor slicing with a single bulk memory transfer (`allLogits = logitsND.toFloatArray()`) reduced DMA latency per step to < 0.1 ms.
4. **Latency Reduction**:
   Effective per-word latency drops from **101.63 ms on CPU** to **11.47 ms on GPU at $B=64$**, an 8.9x reduction in per-item wait time.

---

## 7. Resource Utilization & VRAM Footprint

Measurements were taken during warmed execution across the batch sweep:
- **Dedicated GPU VRAM**: **~480 MB – 540 MB**
  - Model parameters (FP32, 7.49M weights): 29.95 MB
  - ROCm runtime context & HIP device memory pool: ~400 MB
  - Dynamic tensor workspace at $B=64$ (192 concurrent beams): < 30 MB
  - Available VRAM on RX 6700 XT: **12,288 MB (12 GB)**
  - VRAM Headroom: **> 11.5 GB (> 95% free)**
- **Host JVM RSS (Working Set)**: **~955 MB – 1,060 MB**
- **Startup & Initialization Time**: **537 ms – 660 ms** (including checkpoint deserialization and HIP module load).

---

## 8. Separation of Concerns & Tooling Boundary

As mandated by design authority and the user rules:

```text
┌────────────────────────────────────────────────────────────────────────┐
│                        OFFLINE EVALUATION SUITE                        │
├───────────────────────────────────┬────────────────────────────────────┤
│         CHEAP STAGES (CPU)        │       HEAVY STAGES (JVM ROCm)      │
│  - RomanInputNormalizer           │  - Batched Neural Beam3 Search     │
│  - RomanErrorChannel (QWERTY)     │    (AMD RX 6700 XT, Batch=64)      │
│  - AERX Lexicon Hash Lookup       │  - Top-3 Devanagari Hypotheses     │
│  - ProperNameLexicon Lookup       │    and Normalized Log Probabilities│
│  - CodeSwitch / Verbatim Logic    │                                    │
│  - ContextualHindiRanker (N-gram) │                                    │
│  - CandidateLattice Multi-Source  │                                    │
└───────────────────────────────────┴────────────────────────────────────┘
```

1. **Zero GPU Porting for Deterministic Rules**: Dictionary lookup (AERX), typo graph traversal (QWERTY), and contextual n-gram scoring execute on CPU at microsecond latencies. Porting them to GPU would introduce latency with no benefit.
2. **Production Android Runtime Untouched**: The shipping Android IME continues to execute INT8 CPU inference through standard Android ONNX Runtime. The GPU stack is exclusively an offline evaluation acceleration vehicle.

---

## 9. Final Recommendations & Operational Protocol

1. **Adopt JVM ROCm Batch 64 for All Bulk Neural Evaluations**:
   - The verified throughput of **81.97 words/sec** cuts the ~43-minute held-out diagnostic run (`22,680` items) down to **4.6 minutes**.
   - Parity is scientifically verified at **100.00%**.
2. **Decommission DirectML for Autoregressive Hindi Transliteration**:
   - DirectML is officially retired for sequential Beam search evaluation (0.24x speedup due to D3D12 dispatch overhead).
3. **Tooling Roles Frozen**:
   - **Android Shipping Runtime**: `INT8 ONNX CPU`
   - **Canonical Production Correctness Reference**: Existing CPU/Kotlin path
   - **Bulk Offline Neural Diagnostics**: `JVM ROCm RX 6700 XT` (`:training-tools:hindiGpuParity` at $B=64$)
   - **Python**: Data preprocessing and reporting orchestration only.
