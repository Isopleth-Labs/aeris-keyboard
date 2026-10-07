#!/usr/bin/env python3
"""
Unit Tests for Distillation Vocabulary Compatibility & Sequence-Level Logit Alignment
Verifies:
  1. Special tokens (BOS, EOS, PAD, UNK) mapping correctness
  2. Character alignment under Unicode NFC normalization
  3. Logit projection exactness (values match mapped indices)
  4. Mathematically correct renormalization: projected probabilities sum to 1.0, no NaN/Inf
  5. Target PAD masking: PAD positions contribute strictly zero KL loss
  6. Independent tokenization and semantic alignment (teacherDecoded == studentDecoded == nativeTarget)
  7. Full training union target vocabulary zero-UNK guarantee
  8. SHA-256 reproducibility of teacher and student target vocabularies
"""

import unittest
import os
import sys
import torch
import torch.nn.functional as F
import unicodedata

sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from vocab_compatibility import (
    load_teacher_target_vocab,
    build_student_target_vocab,
    compute_vocab_sha256,
    TeacherToStudentLogitProjection,
    renormalize_projected_teacher_distribution,
    compute_masked_distillation_kl_loss,
    tokenize_teacher_target,
    decode_teacher_target,
    tokenize_student_target,
    decode_student_target,
    audit_training_union_target_vocabulary,
    get_verified_vocabulary_metadata
)

class TestDistillationVocabCompatibility(unittest.TestCase):
    def setUp(self):
        self.teacher_vocab = load_teacher_target_vocab()
        self.student_vocab = build_student_target_vocab()
        self.projection = TeacherToStudentLogitProjection(self.teacher_vocab, self.student_vocab)

    def test_vocabulary_sizes(self):
        self.assertEqual(len(self.teacher_vocab), 806)
        self.assertEqual(len(self.student_vocab), 128)

    def test_special_tokens_alignment(self):
        indices = self.projection.student_to_teacher_indices.tolist()
        # Student pad=0 -> Teacher pad=1
        self.assertEqual(indices[0], 1)
        self.assertEqual(self.teacher_vocab[1], "<pad>")
        # Student bos=1 -> Teacher bos=0
        self.assertEqual(indices[1], 0)
        self.assertEqual(self.teacher_vocab[0], "<s>")
        # Student eos=2 -> Teacher eos=2
        self.assertEqual(indices[2], 2)
        self.assertEqual(self.teacher_vocab[2], "</s>")
        # Student unk=3 -> Teacher unk=3
        self.assertEqual(indices[3], 3)
        self.assertEqual(self.teacher_vocab[3], "<unk>")

    def test_unicode_normalization(self):
        # All student tokens must be NFC normalized
        for tok in self.student_vocab:
            self.assertEqual(tok, unicodedata.normalize("NFC", tok))

    def test_logit_projection_values(self):
        batch_size = 2
        seq_len = 5
        teacher_logits = torch.randn(batch_size, seq_len, 806)
        projected = self.projection(teacher_logits)

        self.assertEqual(projected.shape, (batch_size, seq_len, 128))

        indices = self.projection.student_to_teacher_indices.tolist()
        for b in range(batch_size):
            for s in range(seq_len):
                for s_id, t_id in enumerate(indices):
                    expected_val = teacher_logits[b, s, t_id].item()
                    actual_val = projected[b, s, s_id].item()
                    self.assertAlmostEqual(actual_val, expected_val, places=5)

    def test_projected_probabilities_sum_to_one(self):
        """Item 4: Projected teacher distribution must sum to 1.0 without NaN/Inf."""
        batch_size = 8
        seq_len = 16
        teacher_logits = torch.randn(batch_size, seq_len, 806)
        projected = self.projection(teacher_logits)

        for temp in [1.0, 1.5, 2.0, 5.0]:
            probs = renormalize_projected_teacher_distribution(projected, temperature=temp)
            self.assertEqual(probs.shape, (batch_size, seq_len, 128))
            self.assertFalse(torch.isnan(probs).any(), "Probabilities contain NaN!")
            self.assertFalse(torch.isinf(probs).any(), "Probabilities contain Inf!")

            sums = probs.sum(dim=-1)
            ones = torch.ones_like(sums)
            diff = (sums - ones).abs().max().item()
            self.assertLess(diff, 1e-5, f"Softmax does not sum to 1.0 (max diff: {diff})")

    def test_pad_masking_zeroes_out_kl(self):
        """Item 4 & 5: PAD positions must contribute strictly zero KL loss."""
        batch_size = 4
        seq_len = 8
        temp = 2.0

        student_logits = torch.randn(batch_size, seq_len, 128, requires_grad=True)
        teacher_logits = torch.randn(batch_size, seq_len, 806)
        projected = self.projection(teacher_logits)

        # Create a mask where the second half of every sequence is PAD (0)
        pad_mask = torch.ones(batch_size, seq_len, dtype=torch.bool)
        pad_mask[:, 4:] = False

        # If we alter teacher/student logits ONLY in the masked PAD positions:
        s_logits_mod = student_logits.clone()
        with torch.no_grad():
            s_logits_mod[:, 4:, :] += 100.0 # Huge shift on PAD positions
        proj_mod = projected.clone()
        proj_mod[:, 4:, :] -= 50.0

        loss1 = compute_masked_distillation_kl_loss(student_logits, projected, pad_mask, temp)
        loss2 = compute_masked_distillation_kl_loss(s_logits_mod, proj_mod, pad_mask, temp)

        # The loss must be EXACTLY equal because masked positions contribute zero
        self.assertAlmostEqual(loss1.item(), loss2.item(), places=5,
                               msg="Altering masked PAD positions changed the loss value!")

    def test_independent_tokenization_semantic_alignment(self):
        """Clarification 3: Teacher and student target tokenizers encode independently and decode semantically identically."""
        sample_targets = [
            "नमस्ते", "भारत", "दिल्ली", "प्रशिक्षण", "विद्यार्थी",
            "संविधान", "अंतरिक्ष", "तकनीक", "सॉफ्टवेयर", "किताब"
        ]
        for text in sample_targets:
            text_norm = unicodedata.normalize("NFC", text)
            t_ids = tokenize_teacher_target(text_norm, self.teacher_vocab)
            s_ids = tokenize_student_target(text_norm, self.student_vocab)

            t_decoded = decode_teacher_target(t_ids, self.teacher_vocab)
            s_decoded = decode_student_target(s_ids, self.student_vocab)

            self.assertEqual(t_decoded, text_norm, f"Teacher decode mismatch: {t_decoded} vs {text_norm}")
            self.assertEqual(s_decoded, text_norm, f"Student decode mismatch: {s_decoded} vs {text_norm}")
            self.assertEqual(t_decoded, s_decoded, "Teacher and student decoded sequences differ!")

    def test_full_training_union_target_vocabulary_zero_unk(self):
        """Item 1: Full training union target vocabulary must have 0 UNK."""
        report = audit_training_union_target_vocabulary()
        self.assertEqual(report["studentTokensUnmapped"], 0)
        self.assertEqual(report["unicodeCollisionCount"], 0)
        self.assertEqual(report["fullTrainingTargetUnkCount"], 0)
        self.assertEqual(report["fullTrainingTargetUnkRate"], 0.0)

    def test_sha256_reproducibility(self):
        meta = get_verified_vocabulary_metadata()
        self.assertEqual(len(meta["teacherTargetVocabSha256"]), 64)
        self.assertEqual(len(meta["studentTargetVocabSha256"]), 64)
        self.assertEqual(meta["teacherTargetVocabSha256"], compute_vocab_sha256(self.teacher_vocab))
        self.assertEqual(meta["studentTargetVocabSha256"], compute_vocab_sha256(self.student_vocab))

if __name__ == "__main__":
    unittest.main()
