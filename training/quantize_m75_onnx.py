"""
Dynamic INT8 Quantization and DEV Quality Evaluation for Aeris M7.5 Models.
Uses onnxruntime.quantization.quantize_dynamic (QuantType.QInt8).
Evaluates CER and Top-1 deltas on frozen DEV benchmark.
"""

import os
import sys
import json
import numpy as np
import onnx
import onnxruntime as ort
from onnxruntime.quantization import quantize_dynamic, QuantType

sys.stdout.reconfigure(encoding='utf-8')
sys.stderr.reconfigure(encoding='utf-8')

sys.path.insert(0, r'C:\Users\REDACTED\.gemini\antigravity-ide\brain\ecec8251-edc6-4e34-a9ac-ad7ef851c2df\scratch')
from test_pytorch_parity import encode_ascii

def levenshtein_distance(s1, s2):
    if len(s1) < len(s2):
        return levenshtein_distance(s2, s1)
    if len(s2) == 0:
        return len(s1)
    previous_row = range(len(s2) + 1)
    for i, c1 in enumerate(s1):
        current_row = [i + 1]
        for j, c2 in enumerate(s2):
            insertions = previous_row[j + 1] + 1
            deletions = current_row[j] + 1
            substitutions = previous_row[j] + (c1 != c2)
            current_row.append(min(insertions, deletions, substitutions))
        previous_row = current_row
    return previous_row[-1]

def load_dev_set(dev_path):
    pairs = []
    with open(dev_path, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) >= 2:
                pairs.append((parts[0].strip().lower(), parts[1].strip()))
    return pairs

def greedy_decode_onnx(session, raw_latin, virama_token=77, max_steps=16):
    src_tokens, src_mask = encode_ascii(raw_latin)
    tokens = [1] # BOS
    
    for step in range(max_steps):
        t_len = len(tokens)
        tgt_ids = np.array([tokens], dtype=np.int64)
        tgt_mask = np.zeros((1, t_len), dtype=bool)
        
        out = session.run(["logits"], {
            "src": src_tokens.numpy(),
            "tgt": tgt_ids,
            "src_mask": src_mask.numpy(),
            "tgt_mask": tgt_mask
        })[0]
        
        logits = out[0, t_len - 1].copy()
        logits[0] = -1e9 # PAD
        logits[1] = -1e9 # BOS
        if len(tokens) == 1: # Step 0 BOS virama mask
            logits[virama_token] = -1e9
            
        best_tok = int(np.argmax(logits))
        tokens.append(best_tok)
        if best_tok == 2: # EOS
            break
            
    return tokens

def main():
    models_dir = "transliteration-runtime-android/src/main/assets/models/transliteration"
    languages = ["hi-IN", "mr-IN", "gu-IN", "pa-IN"]
    virama_map = {"hi-IN": 77, "mr-IN": 77, "gu-IN": 72, "pa-IN": 59}
    
    print("=" * 80)
    print("PHASE 2B: ONNX RUNTIME INT8 DYNAMIC QUANTIZATION & DEV QUALITY GATE")
    print("=" * 80)
    
    quant_report = {}
    
    for lang in languages:
        fp32_full = os.path.join(models_dir, f"{lang}.onnx")
        int8_full = os.path.join(models_dir, f"{lang}_int8.onnx")
        
        fp32_enc = os.path.join(models_dir, f"{lang}_encoder.onnx")
        int8_enc = os.path.join(models_dir, f"{lang}_encoder_int8.onnx")
        
        fp32_dec = os.path.join(models_dir, f"{lang}_decoder_step.onnx")
        int8_dec = os.path.join(models_dir, f"{lang}_decoder_step_int8.onnx")
        
        print(f"\n--- QUANTIZING {lang} ---")
        
        # 1. Quantize Full Model
        print(f"Quantizing full model -> {int8_full}")
        quantize_dynamic(
            model_input=fp32_full,
            model_output=int8_full,
            per_channel=True,
            weight_type=QuantType.QInt8
        )
        
        # 2. Quantize KV Models
        print(f"Quantizing encoder -> {int8_enc}")
        quantize_dynamic(
            model_input=fp32_enc,
            model_output=int8_enc,
            per_channel=True,
            weight_type=QuantType.QInt8
        )
        
        print(f"Quantizing decoder step -> {int8_dec}")
        quantize_dynamic(
            model_input=fp32_dec,
            model_output=int8_dec,
            per_channel=True,
            weight_type=QuantType.QInt8
        )
        
        # Size accounting
        fp32_size = os.path.getsize(fp32_full)
        int8_size = os.path.getsize(int8_full)
        enc_size = os.path.getsize(int8_enc)
        dec_size = os.path.getsize(int8_dec)
        compression = (1.0 - (int8_size / fp32_size)) * 100.0
        
        print(f"  FP32_BYTES        = {fp32_size:,} ({fp32_size / (1024*1024):.2f} MB)")
        print(f"  INT8_BYTES        = {int8_size:,} ({int8_size / (1024*1024):.2f} MB)")
        print(f"  INT8_ENCODER      = {enc_size:,} ({enc_size / (1024*1024):.2f} MB)")
        print(f"  INT8_DECODER_STEP = {dec_size:,} ({dec_size / (1024*1024):.2f} MB)")
        print(f"  COMPRESSION_RATIO = {compression:.1f}% reduction")
        
        quant_report[lang] = {
            "fp32_bytes": fp32_size,
            "int8_bytes": int8_size,
            "encoder_int8_bytes": enc_size,
            "decoder_int8_bytes": dec_size,
            "reduction_percent": compression
        }
        
    # Quality Gate on Hindi Frozen DEV Set
    dev_path = "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv"
    dev_pairs = load_dev_set(dev_path)
    print(f"\n================================================================================")
    print(f"EVALUATING INT8 QUALITY GATE ON FROZEN HINDI DEV ({len(dev_pairs)} examples)")
    print(f"================================================================================")
    
    # Target vocabulary for Hindi (exact match with DevanagariRuntimeTokenizer)
    import unicodedata
    base_vocab = ["<pad>", "<s>", "</s>", "<unk>"]
    chars = [
        "अ", "आ", "इ", "ई", "उ", "ऊ", "ऋ", "ए", "ऐ", "ओ", "औ",
        "ऑ", "ऍ",
        "क", "ख", "ग", "घ", "ङ",
        "च", "छ", "ज", "झ", "ञ",
        "ट", "ठ", "ड", "ढ", "ण",
        "त", "थ", "द", "ध", "न",
        "प", "फ", "ब", "भ", "म",
        "य", "र", "ल", "व",
        "श", "ष", "स", "ह",
        "क़", "ख़", "ग़", "ज़", "ड़", "ढ़", "फ़", "य़", "ऩ", "ऴ", "ऱ",
        "ा", "ि", "ी", "ु", "ू", "ृ", "े", "ै", "ो", "ौ",
        "ॉ", "ॅ", "ॊ",
        "ं", "ः", "ँ", "्", "़", "ऽ",
        "ॐ", "ॠ", "ळ",
        "।", "॥", "-", "'", " ", ".", ",", "?", "!",
        "०", "१", "२", "३", "४", "५", "६", "७", "८", "९",
        "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"
    ]
    for c in chars:
        norm = unicodedata.normalize("NFC", c)
        if norm not in base_vocab:
            base_vocab.append(norm)
    while len(base_vocab) < 128:
        base_vocab.append(f"<reserved_{len(base_vocab)}>")
    devanagari_vocab = base_vocab[:128]

    def decode_tokens(toks):
        sb = []
        for t in toks:
            if t in (0, 1, 2, 3):
                continue
            if t < len(devanagari_vocab):
                tok_str = devanagari_vocab[t]
                if not tok_str.startswith("<reserved_"):
                    sb.append(tok_str)
        return unicodedata.normalize("NFC", "".join(sb))
        
    fp32_sess = ort.InferenceSession(os.path.join(models_dir, "hi-IN.onnx"), providers=["CPUExecutionProvider"])
    int8_sess = ort.InferenceSession(os.path.join(models_dir, "hi-IN_int8.onnx"), providers=["CPUExecutionProvider"])
    
    fp32_correct = 0
    int8_correct = 0
    total_chars = 0
    fp32_dist = 0
    int8_dist = 0
    agreements = 0
    
    for latin, expected in dev_pairs:
        fp32_toks = greedy_decode_onnx(fp32_sess, latin, virama_token=77)
        int8_toks = greedy_decode_onnx(int8_sess, latin, virama_token=77)
        
        fp32_str = decode_tokens(fp32_toks)
        int8_str = decode_tokens(int8_toks)
        
        if fp32_str == int8_str:
            agreements += 1
            
        if fp32_str == expected:
            fp32_correct += 1
        if int8_str == expected:
            int8_correct += 1
            
        n_c = len(expected)
        total_chars += n_c
        fp32_dist += levenshtein_distance(fp32_str, expected)
        int8_dist += levenshtein_distance(int8_str, expected)
        
    n_dev = len(dev_pairs)
    fp32_top1 = (fp32_correct / n_dev) * 100.0
    int8_top1 = (int8_correct / n_dev) * 100.0
    top1_delta = abs(fp32_top1 - int8_top1)
    
    fp32_cer = fp32_dist / total_chars
    int8_cer = int8_dist / total_chars
    cer_delta = abs(fp32_cer - int8_cer)
    agreement_pct = (agreements / n_dev) * 100.0
    
    print(f"DEV_TOTAL_EXAMPLES    = {n_dev}")
    print(f"FP32_TOP1_ACCURACY    = {fp32_top1:.2f}%")
    print(f"INT8_TOP1_ACCURACY    = {int8_top1:.2f}%")
    print(f"TOP1_DELTA            = {top1_delta:.2f}% (Threshold: <= 1.0%)")
    print(f"FP32_CER              = {fp32_cer:.4f}")
    print(f"INT8_CER              = {int8_cer:.4f}")
    print(f"CER_DELTA             = {cer_delta:.4f} (Threshold: <= 0.010)")
    print(f"FP32_INT8_AGREEMENT   = {agreement_pct:.2f}%")
    
    assert top1_delta <= 1.0, f"Top-1 delta exceeds 1.0%: {top1_delta:.2f}%"
    assert cer_delta <= 0.010, f"CER delta exceeds 0.010: {cer_delta:.4f}"
    print("QUALITY GATE: PASS (INT8 achieves full quality preservation within strict bounds!)")
    
    # Save Report
    report_file = os.path.join(models_dir, "int8_quantization_report.json")
    with open(report_file, "w", encoding="utf-8") as f:
        json.dump({
            "quantization_summary": quant_report,
            "dev_quality_evaluation": {
                "dataset": "AERIS_DEV_ROMAN_HINDI.tsv",
                "examples": n_dev,
                "fp32_top1": fp32_top1,
                "int8_top1": int8_top1,
                "top1_delta": top1_delta,
                "fp32_cer": fp32_cer,
                "int8_cer": int8_cer,
                "cer_delta": cer_delta,
                "agreement_percent": agreement_pct
            }
        }, f, indent=2)
    print(f"Saved quantization report to: {report_file}")

if __name__ == "__main__":
    main()
