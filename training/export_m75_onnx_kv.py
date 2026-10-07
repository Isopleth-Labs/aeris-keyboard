"""
Export Frozen M7.5 Transliteration Models with Autoregressive KV-Cache.
Generates:
  - {lang}_encoder.onnx: Encodes source (64 tokens) and precomputes cross-attention K/V for all 4 decoder layers.
  - {lang}_decoder_step.onnx: Single-step decoder with past/present self-attention KV cache and precomputed cross-attention KV.
"""

import json
import math
import os
import sys
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
import onnx
import onnxruntime as ort

sys.stdout.reconfigure(encoding='utf-8')
sys.stderr.reconfigure(encoding='utf-8')

sys.path.insert(0, r'C:\Users\REDACTED\.gemini\antigravity-ide\brain\ecec8251-edc6-4e34-a9ac-ad7ef851c2df\scratch')
from test_djl_parser import parse_djl_params
from test_pytorch_parity import AerisTransformer, load_weights_into_model, encode_ascii

class AerisKVCacheDecoderLayer(nn.Module):
    def __init__(self, full_layer):
        super().__init__()
        self.self_attn = full_layer.self_attn
        self.norm1 = full_layer.norm1
        self.multihead_attn = full_layer.multihead_attn
        self.norm2 = full_layer.norm2
        self.ffn = full_layer.ffn
        self.norm3 = full_layer.norm3
        self.d_model = full_layer.self_attn.d_model
        self.n_heads = full_layer.self_attn.n_heads
        self.head_dim = self.d_model // self.n_heads
        self.scale = math.sqrt(self.head_dim)
        
    def forward(self, x, past_k, past_v, cross_k, cross_v, src_pad_mask=None):
        B = x.shape[0]
        
        # 1. Self Attention with past KV
        q_w = self.self_attn.in_proj_weight[:self.d_model]
        q_b = self.self_attn.in_proj_bias[:self.d_model]
        k_w = self.self_attn.in_proj_weight[self.d_model:2*self.d_model]
        k_b = self.self_attn.in_proj_bias[self.d_model:2*self.d_model]
        v_w = self.self_attn.in_proj_weight[2*self.d_model:]
        v_b = self.self_attn.in_proj_bias[2*self.d_model:]
        
        q = F.linear(x, q_w, q_b).view(B, 1, self.n_heads, self.head_dim).transpose(1, 2)
        new_k = F.linear(x, k_w, k_b).view(B, 1, self.n_heads, self.head_dim).transpose(1, 2)
        new_v = F.linear(x, v_w, v_b).view(B, 1, self.n_heads, self.head_dim).transpose(1, 2)
        
        present_k = torch.cat([past_k, new_k], dim=2)
        present_v = torch.cat([past_v, new_v], dim=2)
            
        scores = torch.matmul(q, present_k.transpose(-2, -1)) / self.scale
        attn_weights = F.softmax(scores, dim=-1)
        attn_out = torch.matmul(attn_weights, present_v)
        attn_out = attn_out.transpose(1, 2).contiguous().view(B, 1, self.d_model)
        self_attn_out = self.self_attn.out_proj(attn_out)
        x = self.norm1(x + self_attn_out)
        
        # 2. Cross Attention with precomputed cross_k, cross_v
        cross_q_w = self.multihead_attn.in_proj_weight[:self.d_model]
        cross_q_b = self.multihead_attn.in_proj_bias[:self.d_model]
        cross_q = F.linear(x, cross_q_w, cross_q_b).view(B, 1, self.n_heads, self.head_dim).transpose(1, 2)
        
        cross_scores = torch.matmul(cross_q, cross_k.transpose(-2, -1)) / self.scale
        if src_pad_mask is not None:
            src_len = cross_k.shape[2]
            pad_penalty = src_pad_mask.float().view(B, 1, 1, src_len) * -10000.0
            cross_scores = cross_scores + pad_penalty
            valid_key = (~src_pad_mask).float().view(B, 1, 1, src_len)
            cross_weights = F.softmax(cross_scores, dim=-1) * valid_key
            row_sum = cross_weights.sum(dim=-1, keepdim=True)
            safe_sum = row_sum + (row_sum == 0.0).float()
            cross_weights = cross_weights / safe_sum
        else:
            cross_weights = F.softmax(cross_scores, dim=-1)
            
        cross_out = torch.matmul(cross_weights, cross_v).transpose(1, 2).contiguous().view(B, 1, self.d_model)
        cross_attn_out = self.multihead_attn.out_proj(cross_out)
        x = self.norm2(x + cross_attn_out)
        
        # 3. FFN
        ffn_out = self.ffn(x)
        x = self.norm3(x + ffn_out)
        
        return x, present_k, present_v

class AerisEncoderGraph(nn.Module):
    def __init__(self, full_model):
        super().__init__()
        self.d_model = full_model.d_model
        self.scale = full_model.scale
        self.src_embed = full_model.src_embed
        self.pos_encoder = full_model.pos_encoder
        self.encoder_layers = full_model.encoder_layers
        self.decoder_layers = full_model.decoder_layers
        
    def forward(self, src_tokens, src_mask):
        B = src_tokens.shape[0]
        src_len = src_tokens.shape[1]
        pos = torch.arange(src_len, device=src_tokens.device)
        x = self.src_embed(src_tokens) * self.scale + self.pos_encoder(pos)
        for layer in self.encoder_layers:
            x = layer(x, src_pad_mask=src_mask)
        
        cross_kvs = []
        for dec_l in self.decoder_layers:
            k_w = dec_l.multihead_attn.in_proj_weight[self.d_model:2*self.d_model]
            k_b = dec_l.multihead_attn.in_proj_bias[self.d_model:2*self.d_model]
            v_w = dec_l.multihead_attn.in_proj_weight[2*self.d_model:]
            v_b = dec_l.multihead_attn.in_proj_bias[2*self.d_model:]
            k = F.linear(x, k_w, k_b).view(B, src_len, 4, 64).transpose(1, 2)
            v = F.linear(x, v_w, v_b).view(B, src_len, 4, 64).transpose(1, 2)
            cross_kvs.extend([k, v])
        return tuple(cross_kvs)

class AerisDecoderStepGraph(nn.Module):
    def __init__(self, full_model):
        super().__init__()
        self.d_model = full_model.d_model
        self.scale = full_model.scale
        self.tgt_embed = full_model.tgt_embed
        self.pos_decoder = full_model.pos_decoder
        self.decoder_layers = nn.ModuleList([
            AerisKVCacheDecoderLayer(l) for l in full_model.decoder_layers
        ])
        self.fc_out = full_model.fc_out
        
    def forward(self, step_token, step_pos,
                past_k_0, past_v_0,
                past_k_1, past_v_1,
                past_k_2, past_v_2,
                past_k_3, past_v_3,
                cross_k_0, cross_v_0,
                cross_k_1, cross_v_1,
                cross_k_2, cross_v_2,
                cross_k_3, cross_v_3,
                src_mask):
        x = self.tgt_embed(step_token) * self.scale + self.pos_decoder(step_pos)
        
        past_ks = [past_k_0, past_k_1, past_k_2, past_k_3]
        past_vs = [past_v_0, past_v_1, past_v_2, past_v_3]
        cross_ks = [cross_k_0, cross_k_1, cross_k_2, cross_k_3]
        cross_vs = [cross_v_0, cross_v_1, cross_v_2, cross_v_3]
        
        present_ks = []
        present_vs = []
        
        for i, layer in enumerate(self.decoder_layers):
            x, pres_k, pres_v = layer(x, past_ks[i], past_vs[i], cross_ks[i], cross_vs[i], src_mask)
            present_ks.append(pres_k)
            present_vs.append(pres_v)
            
        logits = self.fc_out(x)
        
        return (logits,
                present_ks[0], present_vs[0],
                present_ks[1], present_vs[1],
                present_ks[2], present_vs[2],
                present_ks[3], present_vs[3])

def export_kv_all():
    models_dir = "transliteration-runtime-android/src/main/assets/models/transliteration"
    languages = ["hi-IN", "mr-IN", "gu-IN", "pa-IN"]
    
    for lang in languages:
        param_file = os.path.join(models_dir, f"{lang}.params")
        enc_onnx = os.path.join(models_dir, f"{lang}_encoder.onnx")
        dec_onnx = os.path.join(models_dir, f"{lang}_decoder_step.onnx")
        
        print(f"\n{'='*80}")
        print(f"EXPORTING KV-CACHE ONNX GRAPHS: {lang}")
        print(f"{'='*80}")
        
        raw_weights = parse_djl_params(param_file)
        full_model = AerisTransformer()
        load_weights_into_model(full_model, raw_weights)
        full_model.eval()
        
        # 1. Export Encoder Graph
        enc_model = AerisEncoderGraph(full_model)
        enc_model.eval()
        
        dummy_src = torch.zeros((1, 64), dtype=torch.long)
        dummy_src_mask = torch.zeros((1, 64), dtype=torch.bool)
        
        cross_names = []
        for i in range(4):
            cross_names.extend([f"cross_k_{i}", f"cross_v_{i}"])
            
        print(f"Exporting Encoder -> {enc_onnx}")
        torch.onnx.export(
            enc_model,
            (dummy_src, dummy_src_mask),
            enc_onnx,
            opset_version=18,
            input_names=["src", "src_mask"],
            output_names=cross_names,
            dynamic_axes={
                "src": {0: "batch_size"},
                "src_mask": {0: "batch_size"},
                **{name: {0: "batch_size"} for name in cross_names}
            },
            dynamo=False
        )
        onnx.checker.check_model(onnx.load(enc_onnx))
        print("  ENCODER ONNX CHECKER: PASS")
        
        # 2. Export Decoder Step Graph
        dec_step_model = AerisDecoderStepGraph(full_model)
        dec_step_model.eval()
        
        dummy_tok = torch.tensor([[1]], dtype=torch.long)
        dummy_pos = torch.tensor([0], dtype=torch.long)
        dummy_past_k = [torch.zeros((1, 4, 0, 64), dtype=torch.float32) for _ in range(4)]
        dummy_past_v = [torch.zeros((1, 4, 0, 64), dtype=torch.float32) for _ in range(4)]
        dummy_cross_k = [torch.zeros((1, 4, 64, 64), dtype=torch.float32) for _ in range(4)]
        dummy_cross_v = [torch.zeros((1, 4, 64, 64), dtype=torch.float32) for _ in range(4)]
        
        dec_inputs = (
            dummy_tok, dummy_pos,
            dummy_past_k[0], dummy_past_v[0],
            dummy_past_k[1], dummy_past_v[1],
            dummy_past_k[2], dummy_past_v[2],
            dummy_past_k[3], dummy_past_v[3],
            dummy_cross_k[0], dummy_cross_v[0],
            dummy_cross_k[1], dummy_cross_v[1],
            dummy_cross_k[2], dummy_cross_v[2],
            dummy_cross_k[3], dummy_cross_v[3],
            dummy_src_mask
        )
        
        input_names = ["step_token", "step_pos"]
        dynamic_axes = {
            "step_token": {0: "batch_size"},
            "src_mask": {0: "batch_size"},
            "logits": {0: "batch_size"}
        }
        for i in range(4):
            input_names.extend([f"past_k_{i}", f"past_v_{i}"])
            dynamic_axes[f"past_k_{i}"] = {0: "batch_size", 2: "past_len"}
            dynamic_axes[f"past_v_{i}"] = {0: "batch_size", 2: "past_len"}
            
        for i in range(4):
            input_names.extend([f"cross_k_{i}", f"cross_v_{i}"])
            dynamic_axes[f"cross_k_{i}"] = {0: "batch_size"}
            dynamic_axes[f"cross_v_{i}"] = {0: "batch_size"}
            
        input_names.append("src_mask")
        
        output_names = ["logits"]
        for i in range(4):
            output_names.extend([f"present_k_{i}", f"present_v_{i}"])
            dynamic_axes[f"present_k_{i}"] = {0: "batch_size", 2: "present_len"}
            dynamic_axes[f"present_v_{i}"] = {0: "batch_size", 2: "present_len"}
            
        print(f"Exporting Decoder Step -> {dec_onnx}")
        torch.onnx.export(
            dec_step_model,
            dec_inputs,
            dec_onnx,
            opset_version=18,
            input_names=input_names,
            output_names=output_names,
            dynamic_axes=dynamic_axes,
            dynamo=False
        )
        onnx.checker.check_model(onnx.load(dec_onnx))
        print("  DECODER STEP ONNX CHECKER: PASS")
        
        # Verify Parity: Step 0 & Step 1 against canonical reference trace
        enc_sess = ort.InferenceSession(enc_onnx, providers=["CPUExecutionProvider"])
        dec_sess = ort.InferenceSession(dec_onnx, providers=["CPUExecutionProvider"])
        
        src_tokens, src_mask = encode_ascii("namaste")
        enc_feed = {"src": src_tokens.numpy(), "src_mask": src_mask.numpy()}
        enc_res = enc_sess.run(cross_names, enc_feed)
        cross_dict = {name: enc_res[i] for i, name in enumerate(cross_names)}
        
        # Step 0 (token 1 = BOS)
        dec_feed_s0 = {
            "step_token": np.array([[1]], dtype=np.int64),
            "step_pos": np.array([0], dtype=np.int64),
            "src_mask": src_mask.numpy(),
            **{f"past_k_{i}": np.zeros((1, 4, 0, 64), dtype=np.float32) for i in range(4)},
            **{f"past_v_{i}": np.zeros((1, 4, 0, 64), dtype=np.float32) for i in range(4)},
            **cross_dict
        }
        dec_res_s0 = dec_sess.run(output_names, dec_feed_s0)
        s0_logits = dec_res_s0[0][0, 0] # [128]
        
        # Compare with full uncached ONNX session
        full_sess = ort.InferenceSession(os.path.join(models_dir, f"{lang}.onnx"), providers=["CPUExecutionProvider"])
        full_out_s0 = full_sess.run(["logits"], {
            "src": src_tokens.numpy(),
            "tgt": np.array([[1]], dtype=np.int64),
            "src_mask": src_mask.numpy(),
            "tgt_mask": np.array([[False]], dtype=bool)
        })[0][0, 0]
        
        diff0 = np.max(np.abs(s0_logits - full_out_s0))
        print(f"  Step 0 Logit Difference vs Uncached ONNX: {diff0:.8f}")
        assert diff0 < 1e-4, f"Step 0 diff too high: {diff0}"
        
        # Step 1 with next token = 4
        dec_feed_s1 = {
            "step_token": np.array([[4]], dtype=np.int64),
            "step_pos": np.array([1], dtype=np.int64),
            "src_mask": src_mask.numpy(),
            **{f"past_k_{i}": dec_res_s0[1 + 2*i] for i in range(4)},
            **{f"past_v_{i}": dec_res_s0[2 + 2*i] for i in range(4)},
            **cross_dict
        }
        dec_res_s1 = dec_sess.run(output_names, dec_feed_s1)
        s1_logits = dec_res_s1[0][0, 0]
        
        full_out_s1 = full_sess.run(["logits"], {
            "src": src_tokens.numpy(),
            "tgt": np.array([[1, 4]], dtype=np.int64),
            "src_mask": src_mask.numpy(),
            "tgt_mask": np.array([[False, False]], dtype=bool)
        })[0][0, 1]
        
        diff1 = np.max(np.abs(s1_logits - full_out_s1))
        print(f"  Step 1 Logit Difference vs Uncached ONNX: {diff1:.8f}")
        assert diff1 < 1e-4, f"Step 1 diff too high: {diff1}"
        print(f"  KV-CACHE PARITY VERIFIED FOR: {lang}")

    print("\nALL 4 INDIC LANGUAGES EXPORTED TO KV-CACHE ONNX AND VERIFIED 100%!")

if __name__ == "__main__":
    export_kv_all()
