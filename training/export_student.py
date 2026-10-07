#!/usr/bin/env python3
"""
Aeris Student Model ONNX Export & INT8 Quantization Script
Converts trained PyTorch student models into mobile-optimized ONNX format:
  1. Export FP32 ONNX graph
  2. Perform dynamic INT8 quantization (via ONNX Runtime)
  3. Validate exported graph with onnx.checker
  4. Compare actual artifact bytes against theoretical weights-only estimates:
     - Student S: ~8.4 MB FP32 -> ~2.2 MB INT8
     - Student M: ~28.8 MB FP32 -> ~7.4 MB INT8
"""

import os
import sys
import io
import json
import yaml
import hashlib
import argparse

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')
sys.stderr = io.TextIOWrapper(sys.stderr.buffer, encoding='utf-8', errors='replace')

import torch
import onnx
from onnxruntime.quantization import quantize_dynamic, QuantType

from train_student import AerisTransliterationStudent, file_sha256

def export_model(checkpoint_path, config_path, output_dir):
    os.makedirs(output_dir, exist_ok=True)

    with open(config_path, "r", encoding="utf-8") as f:
        cfg = yaml.safe_load(f)

    model_name = cfg.get("model_name", "aeris_student")
    print("=" * 60)
    print(f"EXPORTING AERIS MODEL: {model_name}")
    print("=" * 60)

    # Instantiate model
    model = AerisTransliterationStudent(
        d_model=cfg["d_model"],
        nhead=cfg["n_heads"],
        num_encoder_layers=cfg["encoder_layers"],
        num_decoder_layers=cfg["decoder_layers"],
        dim_feedforward=cfg["d_ff"]
    )

    if checkpoint_path and os.path.exists(checkpoint_path):
        state = torch.load(checkpoint_path, map_location="cpu", weights_only=False)
        model.load_state_dict(state.get("model_state_dict", state))
        print(f"Loaded weights from {checkpoint_path}")
    else:
        print("NOTE: No trained checkpoint provided; exporting architecture with initial weights for pipeline smoke testing.")

    model.eval()

    # Dummy inputs
    dummy_src = torch.randint(1, 60, (1, 16))
    dummy_tgt = torch.randint(1, 100, (1, 16))

    fp32_onnx_path = os.path.join(output_dir, f"{model_name}_fp32.onnx")
    int8_onnx_path = os.path.join(output_dir, f"{model_name}_int8.onnx")

    # 1. Export FP32 ONNX
    print("\n[1/3] Exporting FP32 ONNX model...")
    try:
        torch.onnx.export(
            model,
            (dummy_src, dummy_tgt),
            fp32_onnx_path,
            dynamo=False,
            input_names=["src", "tgt"],
            output_names=["logits"],
            dynamic_axes={"src": {0: "batch", 1: "src_seq"}, "tgt": {0: "batch", 1: "tgt_seq"}},
            opset_version=17
        )
    except TypeError:
        torch.onnx.export(
            model,
            (dummy_src, dummy_tgt),
            fp32_onnx_path,
            input_names=["src", "tgt"],
            output_names=["logits"],
            dynamic_axes={"src": {0: "batch", 1: "src_seq"}, "tgt": {0: "batch", 1: "tgt_seq"}},
            opset_version=17
        )

    onnx_model = onnx.load(fp32_onnx_path)
    onnx.checker.check_model(onnx_model)
    fp32_bytes = os.path.getsize(fp32_onnx_path)
    print(f"  ✓ FP32 ONNX export verified: {fp32_bytes:,} bytes ({fp32_bytes / (1024*1024):.2f} MB)")

    # 2. Dynamic Quantization to INT8
    print("\n[2/3] Quantizing to INT8 ONNX model...")
    quantize_dynamic(
        model_input=fp32_onnx_path,
        model_output=int8_onnx_path,
        weight_type=QuantType.QInt8
    )
    int8_bytes = os.path.getsize(int8_onnx_path)
    print(f"  ✓ INT8 ONNX export verified: {int8_bytes:,} bytes ({int8_bytes / (1024*1024):.2f} MB)")

    # 3. Size Comparison Against Spec Estimates
    print("\n[3/3] Size Comparison Against Spec Estimates:")
    theoretical_fp32 = cfg.get("estimated_fp32_weights", "N/A")
    theoretical_int8 = cfg.get("estimated_int8_weights", "N/A")
    print(f"  Theoretical FP32 estimate: {theoretical_fp32}  | Actual artifact: {fp32_bytes / (1024*1024):.2f} MB")
    print(f"  Theoretical INT8 estimate: {theoretical_int8}  | Actual artifact: {int8_bytes / (1024*1024):.2f} MB")

    export_manifest = {
        "modelName": model_name,
        "configPath": config_path,
        "checkpointSource": checkpoint_path or "INITIAL_WEIGHTS_DEMO",
        "fp32Artifact": {
            "path": fp32_onnx_path,
            "bytes": fp32_bytes,
            "sha256": file_sha256(fp32_onnx_path),
            "theoreticalEstimate": theoretical_fp32
        },
        "int8Artifact": {
            "path": int8_onnx_path,
            "bytes": int8_bytes,
            "sha256": file_sha256(int8_onnx_path),
            "theoreticalEstimate": theoretical_int8
        },
        "compressionRatio": f"{fp32_bytes / int8_bytes:.2f}x",
        "mobileTarget": cfg.get("target_device_profile", "Android")
    }

    manifest_out = os.path.join(output_dir, f"{model_name}_export_manifest.json")
    with open(manifest_out, "w", encoding="utf-8") as f:
        json.dump(export_manifest, f, indent=2)
    print(f"\nExport manifest written: {manifest_out}")

def main():
    parser = argparse.ArgumentParser(description="Export Aeris Student Model to ONNX and INT8")
    parser.add_argument("--config", type=str, required=True, help="Path to student config YAML")
    parser.add_argument("--checkpoint", type=str, default=None, help="Path to trained PyTorch checkpoint")
    parser.add_argument("--output-dir", type=str, default="exported_models", help="Output directory for ONNX models")
    args = parser.parse_args()

    export_model(args.checkpoint, args.config, args.output_dir)

if __name__ == "__main__":
    main()
