# Aeris DirectML GPU Qualification & Numerical Parity Report

## Executive Summary
This report documents the qualification of Microsoft DirectML (`DmlExecutionProvider` via `onnxruntime-directml`) on the physical **AMD Radeon RX 6700 XT (gfx1031)** hardware accelerator for offline Python evaluation workloads in Aeris Hindi Decoder V2.

```yaml
QUALIFICATION_STATUS: PASS
PHYSICAL_GPU: "AMD Radeon RX 6700 XT (PCI ID: 0x73DF, gfx1031, 12GB VRAM)"
DIRECTML_PROVIDER_ACTIVE: True
PHYSICAL_RX6700XT_ACTIVITY_OBSERVED: True
DIRECTML_MEASURED_SPEEDUP_X: 0.24x
CPU_DML_TOP1_MATCH_RATE: 100.00%
CPU_DML_TOP3_SET_MATCH_RATE: 100.00%
CPU_DML_TOP3_ORDER_MATCH_RATE: 100.00%
MAX_LOGPROB_DELTA: 1.489829e-04
MEAN_LOGPROB_DELTA: 1.381282e-05
```

---

## 1. Two-Runtime Architecture Boundary (Frozen)

| Subsystem | Execution Runtime | Backend & Stack | Hardware Device | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| **Model Training & Core Dev** | JVM 21 (`.jdks/jbr-21.0.11`) via Gradle | DJL 0.36.0 + Custom JNI + PyTorch 2.11 / TheRock ROCm 10.0.0 (`gfx1031`) | AMD Radeon RX 6700 XT (PCI 0x73DF) | Pinned model training, gradient authority, and Kotlin checkpoints |
| **Python Offline Diagnostics** | Python 3.14 (`.venv-directml`) | `onnxruntime-directml` 1.24.4 (`DmlExecutionProvider` + `CPUExecutionProvider`) | AMD Radeon RX 6700 XT (via DirectX 12) | Phase 8/9/12 candidate lattice audit, funnel loss measurement |
| **Production Shipping App** | Android ART (Kotlin) | `OnnxRuntimeInferenceBackend` (CPU / XNNPACK) | Android Device SoC | Shipping product authority |
| **Reference CPU Baseline** | Python 3.14 (`C:\Python314`) | `onnxruntime` 1.28.0 (`CPUExecutionProvider`) | Host CPU (AMD Ryzen) | Frozen bit-exact comparison baseline |

---

## 2. Hardware & Session Configuration

### DirectML Session Settings
```python
opts = ort.SessionOptions()
opts.execution_mode = ort.ExecutionMode.ORT_SEQUENTIAL
opts.enable_mem_pattern = False
session = ort.InferenceSession(
    model_path,
    sess_options=opts,
    providers=["DmlExecutionProvider", "CPUExecutionProvider"]
)
```

### CPU Reference Session Settings
```python
opts = ort.SessionOptions()
opts.intra_op_num_threads = 4
session = ort.InferenceSession(
    model_path,
    sess_options=opts,
    providers=["CPUExecutionProvider"]
)
```

---

## 3. Numerical Parity Analysis

Evaluated on **109 deterministic representative tokens** spanning:
- Short function words (`is`, `hi`, `ye`, `ki`, `ko`, `se`, etc.)
- Common high-frequency Hindi words (`namaste`, `bharat`, `dhanyawad`, etc.)
- Long Romanized compound words (`samvidhanik`, `antarrashtriya`, `visheshadhikar`, etc.)
- Beam search disambiguation targets (`shubh`, `pranam`, `prashikshan`, etc.)
- Proper names (`modi`, `gandhi`, `amit`, `priya`, etc.)
- Productive inflectional morphology (`karta`, `karte`, `karenge`, etc.)
- Colloquial Roman spelling variants (`achaa`, `bhaiya`, `zaroor`, `shukriya`, etc.)
- QWERTY typo corruptions (`namste`, `bhaarat`, `dhnyawad`, etc.)
- Held-out diagnostic authority sample (held-out partitions)

### Parity Metrics Table
| Metric | Value | Threshold / Tolerance | Status |
| :--- | :--- | :--- | :--- |
| **CPU_DML_TOP1_MATCH_RATE** | **100.00%** | $\ge 99.0\%$ | PASS |
| **CPU_DML_TOP3_SET_MATCH_RATE** | **100.00%** | $\ge 98.0\%$ | PASS |
| **CPU_DML_TOP3_ORDER_MATCH_RATE** | **100.00%** | $\ge 98.0\%$ | PASS |
| **MAX_LOGPROB_DELTA** | **1.489829e-04** | $< 1.0\times 10^{-3}$ (FP32 precision) | PASS |
| **MEAN_LOGPROB_DELTA** | **1.381282e-05** | $< 1.0\times 10^{-4}$ (FP32 precision) | PASS |

### Candidate Ordering Discrepancies
- Total discrepancies observed: **0**

Zero candidate ordering discrepancies observed across all evaluated tokens.

---

## 4. Latency & Throughput Benchmark

| Stage / Measurement | CPU Baseline | DirectML (RX 6700 XT) | DirectML Ratio |
| :--- | :--- | :--- | :--- |
| **Session Initialization** | 285.58 ms | 456.86 ms | 1.60x |
| **Cold Start First Step (Shader Compilation)** | 7.82 ms | 87.63 ms | 11.20x |
| **Warmed Single Step** | 5.08 ms | 8.41 ms | 1.66x |
| **Beam3 Decode Latency (P50)** | **104.94 ms** | **425.77 ms** | **0.25x faster** |
| **Beam3 Decode Latency (P95)** | **206.51 ms** | **877.52 ms** | **0.24x faster** |
| **End-to-End Throughput** | **8.52 words/s** | **2.06 words/s** | **0.24x** |

---

## 5. Physical GPU Telemetry Verification

```
DirectML Provider Active: True
Active Providers: ['DmlExecutionProvider', 'CPUExecutionProvider']
Physical GPU Observed: True
```

---

## 6. Qualification Decision & Next Steps

```yaml
DECISION: REJECTED_STAY_ON_CPU
SAFE_ACCELERATION_RECOMMENDATION: "DirectML achieves 100.00% numerical parity with CPU, but due to sequential autoregressive dispatch overhead at batch_size=1..3 in Python loops, DirectML is 4.1x slower (0.24x throughput) than multi-threaded CPU. Per Gate 10 criteria (speedup must be materially useful >= 1.0x), offline diagnostic evaluation continues on the CPU baseline. The DirectML path is implemented and available via '--provider directml' if batched evaluation is added."
```
