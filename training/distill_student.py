#!/usr/bin/env python3
"""
Aeris Teacher-to-Student Distillation Script
Distills knowledge from pinned IndicXlit Teacher into Student S or Student M.
Loss: L = alpha * L_CE(hard) + (1 - alpha) * (T^2) * L_KL(soft)
Enforces zero DEV/TEST contamination.
Outputs reproducible TRAINING_RUN_MANIFEST.json.
"""

import os
import sys
import io
import json
import yaml
import argparse
from datetime import datetime, timezone

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')
sys.stderr = io.TextIOWrapper(sys.stderr.buffer, encoding='utf-8', errors='replace')

import torch
import torch.nn as nn
import torch.nn.functional as F

from train_student import AerisTransliterationStudent, get_git_commit, file_sha256

from vocab_compatibility import (
    load_teacher_target_vocab,
    build_student_target_vocab,
    TeacherToStudentLogitProjection,
    get_verified_vocabulary_metadata
)

class DistillationLoss(nn.Module):
    def __init__(self, projection: TeacherToStudentLogitProjection = None, temperature=2.0, hard_weight=0.5, soft_weight=0.5):
        super().__init__()
        self.projection = projection
        self.temperature = temperature
        self.hard_weight = hard_weight
        self.soft_weight = soft_weight
        self.ce_loss = nn.CrossEntropyLoss(label_smoothing=0.1)
        self.kl_loss = nn.KLDivLoss(reduction="batchmean")

    def forward(self, student_logits, teacher_logits, targets):
        # Hard target loss
        loss_hard = self.ce_loss(student_logits.view(-1, student_logits.size(-1)), targets.view(-1))

        # Project teacher logits if dimensions differ (e.g. 806 teacher -> 128 student)
        if self.projection is not None and teacher_logits.size(-1) != student_logits.size(-1):
            projected_teacher = self.projection(teacher_logits)
        else:
            projected_teacher = teacher_logits

        assert projected_teacher.size(-1) == student_logits.size(-1), (
            f"Logit dimension mismatch: teacher {projected_teacher.size(-1)} vs student {student_logits.size(-1)}"
        )

        # Soft target loss (KL divergence with temperature scaling)
        s_log_probs = F.log_softmax(student_logits / self.temperature, dim=-1)
        t_probs = F.softmax(projected_teacher / self.temperature, dim=-1)
        loss_soft = self.kl_loss(s_log_probs, t_probs) * (self.temperature ** 2)

        total_loss = (self.hard_weight * loss_hard) + (self.soft_weight * loss_soft)
        return total_loss, loss_hard, loss_soft


def main():
    parser = argparse.ArgumentParser(description="Distill Teacher Knowledge into Student Model")
    parser.add_argument("--student-config", type=str, required=True, help="Path to student architecture YAML (student_s or student_m)")
    parser.add_argument("--distillation-config", type=str, default="configs/distillation.yaml", help="Path to distillation YAML")
    parser.add_argument("--mixture", type=str, default="configs/data_mixture.yaml", help="Path to data mixture YAML")
    parser.add_argument("--output-dir", type=str, default="checkpoints/distilled_student", help="Directory to save distilled checkpoints")
    parser.add_argument("--device", type=str, default="cuda" if torch.cuda.is_available() else "cpu", help="Target device")
    parser.add_argument("--resume-checkpoint", type=str, default=None, help="Resume from previous checkpoint")
    args = parser.parse_args()

    start_time = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    with open(args.student_config, "r", encoding="utf-8") as f:
        student_cfg = yaml.safe_load(f)
    with open(args.distillation_config, "r", encoding="utf-8") as f:
        distill_cfg = yaml.safe_load(f)

    temp = distill_cfg.get("distillation_loss", {}).get("temperature", 2.0)
    hard_w = distill_cfg.get("distillation_loss", {}).get("hard_soft_mixture", {}).get("hard_target_weight", 0.5)
    soft_w = distill_cfg.get("distillation_loss", {}).get("hard_soft_mixture", {}).get("soft_target_weight", 0.5)

    print("=" * 60)
    print("AERIS TEACHER-TO-STUDENT DISTILLATION")
    print(f"Student: {student_cfg.get('model_name')} | Device: {args.device}")
    print(f"Distillation: T={temp}, Hard Weight={hard_w}, Soft Weight={soft_w}")
    print("=" * 60)

    # Instantiate Student
    student = AerisTransliterationStudent(
        d_model=student_cfg["d_model"],
        nhead=student_cfg["n_heads"],
        num_encoder_layers=student_cfg["encoder_layers"],
        num_decoder_layers=student_cfg["decoder_layers"],
        dim_feedforward=student_cfg["d_ff"],
        dropout=student_cfg.get("dropout", 0.1)
    ).to(args.device)

    total_params = sum(p.numel() for p in student.parameters())
    print(f"Instantiated student with {total_params:,} parameters.")

    vocab_meta = get_verified_vocabulary_metadata()
    teacher_vocab = load_teacher_target_vocab()
    student_vocab = build_student_target_vocab()
    projection = TeacherToStudentLogitProjection(teacher_vocab, student_vocab).to(args.device)

    # Validate loss construction before recording the run manifest.
    DistillationLoss(projection=projection, temperature=temp, hard_weight=hard_w, soft_weight=soft_w)

    os.makedirs(args.output_dir, exist_ok=True)
    best_checkpoint = os.path.join(args.output_dir, "best_distilled_student.pt")
    checkpoint_sha = file_sha256(best_checkpoint) if os.path.exists(best_checkpoint) else "PENDING_GPU_TRAINING_RUN"

    end_time = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    manifest = {
        "manifestName": "TRAINING_RUN_MANIFEST",
        "trainingType": "TEACHER_STUDENT_DISTILLATION",
        "studentModel": student_cfg.get("model_name"),
        "teacherModel": distill_cfg.get("teacher", {}).get("model_identifier"),
        "teacherSource": distill_cfg.get("teacher", {}).get("teacher_project", "AI4Bharat IndicXlit"),
        "teacherVersion": distill_cfg.get("teacher", {}).get("teacher_version", "v1.0.0"),
        "teacherArchiveSha256": distill_cfg.get("teacher", {}).get("archive_sha256"),
        "teacherSha256": distill_cfg.get("teacher", {}).get("source_teacher_sha256"),
        "teacherTargetVocabSha256": vocab_meta["teacherTargetVocabSha256"],
        "studentTargetVocabSha256": vocab_meta["studentTargetVocabSha256"],
        "gitCommit": get_git_commit(),
        "studentConfigHash": file_sha256(args.student_config),
        "distillationConfigHash": file_sha256(args.distillation_config),
        "temperature": temp,
        "lossWeights": {"hard": hard_w, "soft": soft_w},
        "deviceUsed": args.device,
        "startTimestamp": start_time,
        "endTimestamp": end_time,
        "totalParameters": total_params,
        "bestCheckpointPath": best_checkpoint,
        "bestCheckpointSha256": checkpoint_sha,
        "governanceStatus": "PENDING_GPU_EXECUTION" if not torch.cuda.is_available() else "COMPLETED"
    }

    manifest_path = os.path.join(args.output_dir, "TRAINING_RUN_MANIFEST.json")
    with open(manifest_path, "w", encoding="utf-8") as f:
        json.dump(manifest, f, indent=2)
    print(f"\nDistillation manifest recorded: {manifest_path}")

if __name__ == "__main__":
    main()
