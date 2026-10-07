# Aeris Transliteration GPU Training Execution Guide

This document provides exact, reproducible CLI commands for executing Student S and Student M training, distillation, evaluation, export, and empirical comparison on dedicated GPU infrastructure.

> [!IMPORTANT]
> **GPU Infrastructure Requirement**: Do NOT execute GPU-dependent training commands in IDE / CPU-only environments. Run `verify_training_environment.py` on the GPU node prior to launching training runs.

---

## 1. Environment Verification (Pre-Flight Check)

Run this pre-flight verification on the GPU node to confirm CUDA availability, config schemas, dataset integrity, and ONNX pipelines:

```bash
python training/verify_training_environment.py
```

---

## 2. Student S Candidate Training

Trains the candidate Small model (`d_model=128, heads=4, d_ff=512, 3 enc / 3 dec layers`, ~2.1M parameters):

```bash
python training/train_student.py \
  --config training/configs/student_s.yaml \
  --mixture training/configs/data_mixture.yaml \
  --output-dir checkpoints/student_s \
  --device cuda \
  --epochs 30 \
  --batch-size 256
```

---

## 3. Student M Candidate Training

Trains the candidate Medium model (`d_model=256, heads=4, d_ff=1024, 4 enc / 4 dec layers`, ~7.2M parameters):

```bash
python training/train_student.py \
  --config training/configs/student_m.yaml \
  --mixture training/configs/data_mixture.yaml \
  --output-dir checkpoints/student_m \
  --device cuda \
  --epochs 35 \
  --batch-size 256
```

---

## 4. Resume Training from Checkpoint

To resume an interrupted training run from an existing checkpoint:

```bash
python training/train_student.py \
  --config training/configs/student_s.yaml \
  --mixture training/configs/data_mixture.yaml \
  --output-dir checkpoints/student_s \
  --resume-checkpoint checkpoints/student_s/checkpoint_step_15000.pt \
  --device cuda
```

---

## 5. Teacher-to-Student Distillation

Distills knowledge from the pinned IndicXlit teacher into Student S or Student M using soft/hard target mixtures:

```bash
python training/distill_student.py \
  --student-config training/configs/student_s.yaml \
  --distillation-config training/configs/distillation.yaml \
  --mixture training/configs/data_mixture.yaml \
  --output-dir checkpoints/distilled_student_s \
  --device cuda
```

For Student M:

```bash
python training/distill_student.py \
  --student-config training/configs/student_m.yaml \
  --distillation-config training/configs/distillation.yaml \
  --mixture training/configs/data_mixture.yaml \
  --output-dir checkpoints/distilled_student_m \
  --device cuda
```

---

## 6. Full Benchmark Evaluation (With Curated Seen/Unseen Splits)

Evaluates a checkpoint across all 4 frozen benchmarks, outputting detailed accuracy and partition metrics:

```bash
python training/evaluate_student.py \
  --checkpoint checkpoints/student_s/best_student_model.pt \
  --output results/student_s_eval.json \
  --device cuda
```

For Student M:

```bash
python training/evaluate_student.py \
  --checkpoint checkpoints/student_m/best_student_model.pt \
  --output results/student_m_eval.json \
  --device cuda
```

---

## 7. Model Export (FP32 ONNX & INT8 Quantization)

Exports the trained PyTorch checkpoint to FP32 ONNX and dynamic INT8 ONNX, verifying artifact bytes against theoretical weights-only estimates:

```bash
python training/export_student.py \
  --config training/configs/student_s.yaml \
  --checkpoint checkpoints/student_s/best_student_model.pt \
  --output-dir exported_models/student_s
```

For Student M:

```bash
python training/export_student.py \
  --config training/configs/student_m.yaml \
  --checkpoint checkpoints/student_m/best_student_model.pt \
  --output-dir exported_models/student_m
```

---

## 8. Student Comparison Authority

Compares the IndicXlit Teacher against Student S and Student M across all 4 frozen benchmarks and quality gates:

```bash
python training/compare_students.py \
  --student-s-eval results/student_s_eval.json \
  --student-m-eval results/student_m_eval.json \
  --output results/STUDENT_COMPARISON_AUTHORITY_REPORT.json
```
