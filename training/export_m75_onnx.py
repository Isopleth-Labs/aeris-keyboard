"""
Export Frozen M7.5 Transliteration Models to ONNX FP32.
OPSET: 18 (Full CPU & XNNPACK compatibility)
AUTHORITY: Exact parameter mapping from DJL/PyTorch weights (7,487,616 parameters per language).
"""

import json
import math
import os
import struct
import sys
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
import onnx
import onnxruntime as ort

sys.stdout.reconfigure(encoding='utf-8')
sys.stderr.reconfigure(encoding='utf-8')

# ─────────────────────────────────────────────────────────────────────────────
# 1. DJL BINARY PARAMS PARSER
# ─────────────────────────────────────────────────────────────────────────────

def read_utf(f):
    length = struct.unpack('>H', f.read(2))[0]
    return f.read(length).decode('utf-8')

def parse_djl_params(file_path):
    with open(file_path, 'rb') as f:
        magic = f.read(4)
        assert magic == b'DJL@', f"Invalid magic header: {magic}"
        
        struct.unpack('>i', f.read(4))  # Consume model version.
        read_utf(f)  # Consume model name.
        read_utf(f)  # Consume data type.
        
        input_data_size = struct.unpack('>i', f.read(4))[0]
        for _ in range(input_data_size):
            read_utf(f)
            shape_len = struct.unpack('>i', f.read(4))[0]
            f.seek(shape_len * 8, 1)
            layout_len = struct.unpack('>i', f.read(4))[0]
            f.seek(layout_len * 2, 1)
            
        prop_size = struct.unpack('>i', f.read(4))[0]
        for _ in range(prop_size):
            read_utf(f)
            read_utf(f)
            
        struct.unpack('>b', f.read(1))  # Consume block version.
        in_shapes_count = struct.unpack('>i', f.read(4))[0]
        for _ in range(in_shapes_count):
            dims_count = struct.unpack('>i', f.read(4))[0]
            f.seek(dims_count * 8, 1)
            layout_len = struct.unpack('>i', f.read(4))[0]
            f.seek(layout_len * 2, 1)
            
        weights = {}
        while True:
            char_bytes = f.read(2)
            if not char_bytes or len(char_bytes) < 2:
                break
            p_magic = struct.unpack('>H', char_bytes)[0]
            if p_magic == ord('N'):
                continue
            if p_magic != ord('P'):
                break
                
            struct.unpack('>b', f.read(1))  # Consume parameter version.
            p_name = read_utf(f)
            
            read_utf(f)  # Consume NDArray header.
            arr_ver = struct.unpack('>i', f.read(4))[0]
            if arr_ver > 1:
                flag = struct.unpack('>b', f.read(1))[0]
                if flag == 1:
                    read_utf(f)
            read_utf(f) # sparseFormat
            read_utf(f) # dataType
            
            shape_dims = struct.unpack('>i', f.read(4))[0]
            shape = []
            for _ in range(shape_dims):
                shape.append(struct.unpack('>q', f.read(8))[0])
            layout_len = struct.unpack('>i', f.read(4))[0]
            f.seek(layout_len * 2, 1)
            
            order_byte = struct.unpack('>b', f.read(1))[0]
            is_little_endian = (chr(order_byte) == '<')
            data_byte_len = struct.unpack('>i', f.read(4))[0]
            raw_bytes = f.read(data_byte_len)
            
            dtype = np.float32
            if not is_little_endian:
                dtype = dtype.newbyteorder('>')
            arr = np.frombuffer(raw_bytes, dtype=dtype).copy()
            arr = arr.reshape(shape)
            weights[p_name] = arr
            
    return weights

# ─────────────────────────────────────────────────────────────────────────────
# 2. PYTORCH MODEL ARCHITECTURE (M7.5 100% DJL PARITY)
# ─────────────────────────────────────────────────────────────────────────────

class AerisMultiheadAttention(nn.Module):
    def __init__(self, d_model=256, n_heads=4):
        super().__init__()
        self.d_model = d_model
        self.n_heads = n_heads
        self.head_dim = d_model // n_heads
        self.scale = math.sqrt(self.head_dim)
        
        self.in_proj_weight = nn.Parameter(torch.empty(3 * d_model, d_model))
        self.in_proj_bias = nn.Parameter(torch.empty(3 * d_model))
        self.out_proj = nn.Linear(d_model, d_model)
        
    def forward(self, query, key, value, key_padding_mask=None, attn_mask=None):
        B = query.shape[0]
        tgt_len = query.shape[1]
        src_len = key.shape[1]
        
        q_w = self.in_proj_weight[:self.d_model]
        q_b = self.in_proj_bias[:self.d_model]
        k_w = self.in_proj_weight[self.d_model:2*self.d_model]
        k_b = self.in_proj_bias[self.d_model:2*self.d_model]
        v_w = self.in_proj_weight[2*self.d_model:]
        v_b = self.in_proj_bias[2*self.d_model:]
        
        q = F.linear(query, q_w, q_b)
        k = F.linear(key, k_w, k_b)
        v = F.linear(value, v_w, v_b)
        
        q = q.view(B, tgt_len, self.n_heads, self.head_dim).transpose(1, 2)
        k = k.view(B, src_len, self.n_heads, self.head_dim).transpose(1, 2)
        v = v.view(B, src_len, self.n_heads, self.head_dim).transpose(1, 2)
        
        scores = torch.matmul(q, k.transpose(-2, -1)) / self.scale
        
        valid_mask = None
        if attn_mask is not None:
            scores = scores + attn_mask
            valid_mask = (attn_mask == 0.0).float().view(1, 1, tgt_len, src_len)
            
        if key_padding_mask is not None:
            pad_penalty = key_padding_mask.float().view(B, 1, 1, src_len) * -10000.0
            scores = scores + pad_penalty
            valid_key = (~key_padding_mask).float().view(B, 1, 1, src_len)
            if valid_mask is not None:
                valid_mask = valid_mask * valid_key
            else:
                valid_mask = valid_key
                
        attn_weights = F.softmax(scores, dim=-1)
        if valid_mask is not None:
            attn_weights = attn_weights * valid_mask
            row_sum = attn_weights.sum(dim=-1, keepdim=True)
            safe_sum = row_sum + (row_sum == 0.0).float()
            attn_weights = attn_weights / safe_sum
            
        attn_out = torch.matmul(attn_weights, v)
        attn_out = attn_out.transpose(1, 2).contiguous().view(B, tgt_len, self.d_model)
        return self.out_proj(attn_out)

class AerisEncoderLayer(nn.Module):
    def __init__(self, d_model=256, n_heads=4, d_ff=1024):
        super().__init__()
        self.self_attn = AerisMultiheadAttention(d_model, n_heads)
        self.norm1 = nn.LayerNorm(d_model, eps=1e-5)
        self.ffn = nn.Sequential(
            nn.Linear(d_model, d_ff),
            nn.ReLU(),
            nn.Linear(d_ff, d_model)
        )
        self.norm2 = nn.LayerNorm(d_model, eps=1e-5)
        
    def forward(self, x, src_pad_mask=None):
        attn_out = self.self_attn(x, x, x, key_padding_mask=src_pad_mask)
        x = self.norm1(x + attn_out)
        ffn_out = self.ffn(x)
        x = self.norm2(x + ffn_out)
        return x

class AerisDecoderLayer(nn.Module):
    def __init__(self, d_model=256, n_heads=4, d_ff=1024):
        super().__init__()
        self.self_attn = AerisMultiheadAttention(d_model, n_heads)
        self.norm1 = nn.LayerNorm(d_model, eps=1e-5)
        self.multihead_attn = AerisMultiheadAttention(d_model, n_heads)
        self.norm2 = nn.LayerNorm(d_model, eps=1e-5)
        self.ffn = nn.Sequential(
            nn.Linear(d_model, d_ff),
            nn.ReLU(),
            nn.Linear(d_ff, d_model)
        )
        self.norm3 = nn.LayerNorm(d_model, eps=1e-5)
        
    def forward(self, x, memory, causal_mask=None, tgt_pad_mask=None, src_pad_mask=None):
        self_attn_out = self.self_attn(x, x, x, key_padding_mask=tgt_pad_mask, attn_mask=causal_mask)
        x = self.norm1(x + self_attn_out)
        cross_attn_out = self.multihead_attn(x, memory, memory, key_padding_mask=src_pad_mask)
        x = self.norm2(x + cross_attn_out)
        ffn_out = self.ffn(x)
        x = self.norm3(x + ffn_out)
        return x

class AerisTransformer(nn.Module):
    def __init__(self, src_vocab=64, tgt_vocab=128, d_model=256, n_heads=4, d_ff=1024, num_layers=4, max_len=64):
        super().__init__()
        self.d_model = d_model
        self.scale = math.sqrt(d_model)
        self.src_embed = nn.Embedding(src_vocab, d_model)
        self.tgt_embed = nn.Embedding(tgt_vocab, d_model)
        self.pos_encoder = nn.Embedding(max_len, d_model)
        self.pos_decoder = nn.Embedding(max_len, d_model)
        
        self.encoder_layers = nn.ModuleList([
            AerisEncoderLayer(d_model, n_heads, d_ff) for _ in range(num_layers)
        ])
        self.decoder_layers = nn.ModuleList([
            AerisDecoderLayer(d_model, n_heads, d_ff) for _ in range(num_layers)
        ])
        self.fc_out = nn.Linear(d_model, tgt_vocab)
        
    def encode(self, src_tokens, src_pad_mask=None):
        src_len = src_tokens.shape[1]
        pos = torch.arange(src_len, device=src_tokens.device)
        x = self.src_embed(src_tokens) * self.scale + self.pos_encoder(pos)
        for layer in self.encoder_layers:
            x = layer(x, src_pad_mask=src_pad_mask)
        return x
        
    def forward(self, src_tokens, tgt_tokens, src_pad_mask, tgt_pad_mask):
        memory = self.encode(src_tokens, src_pad_mask)
        tgt_len = tgt_tokens.shape[1]
        pos = torch.arange(tgt_len, device=tgt_tokens.device)
        x = self.tgt_embed(tgt_tokens) * self.scale + self.pos_decoder(pos)
        
        # Build causal mask with torch.where
        q_idx = torch.arange(tgt_len, device=tgt_tokens.device).view(-1, 1)
        k_idx = torch.arange(tgt_len, device=tgt_tokens.device).view(1, -1)
        causal_mask = torch.where(k_idx > q_idx, -10000.0, 0.0)
        
        for layer in self.decoder_layers:
            x = layer(x, memory, causal_mask=causal_mask, tgt_pad_mask=tgt_pad_mask, src_pad_mask=src_pad_mask)
            
        logits = self.fc_out(x)
        return logits

def load_weights(model, raw_weights):
    state_dict = {}
    ledger_mapping = {}
    for k, v in raw_weights.items():
        tensor = torch.from_numpy(v.copy())
        target_name = k.replace("encoder.layers.", "encoder_layers.") \
                       .replace("decoder.layers.", "decoder_layers.") \
                       .replace(".ffn.linear1.", ".ffn.0.") \
                       .replace(".ffn.linear2.", ".ffn.2.")
        state_dict[target_name] = tensor
        ledger_mapping[k] = {
            "onnx_name": target_name,
            "shape": list(tensor.shape),
            "param_count": int(tensor.numel()),
            "checksum": float(tensor.sum().item())
        }
    model.load_state_dict(state_dict, strict=True)
    return ledger_mapping

def encode_ascii(text, max_len=64):
    vocab = ["<pad>", "<s>", "</s>", "<unk>"]
    for c in range(ord('a'), ord('z') + 1):
        vocab.append(chr(c))
    for c in range(ord('0'), ord('9') + 1):
        vocab.append(chr(c))
    for p in [" ", "-", "'", ".", ",", "!", "?"]:
        if p not in vocab:
            vocab.append(p)
    while len(vocab) < 64:
        vocab.append(f"<reserved_{len(vocab)}>")
    vocab = vocab[:64]
    tok_map = {tok: i for i, tok in enumerate(vocab)}
    
    tokens = [1] + [tok_map.get(c.lower(), 3) for c in text] + [2]
    tokens = tokens[:max_len]
    pad_len = max_len - len(tokens)
    padded = tokens + [0] * pad_len
    mask = [False] * len(tokens) + [True] * pad_len
    return torch.tensor([padded], dtype=torch.long), torch.tensor([mask], dtype=torch.bool)

# ─────────────────────────────────────────────────────────────────────────────
# 3. EXPORT & VALIDATION PIPELINE
# ─────────────────────────────────────────────────────────────────────────────

def export_all():
    models_dir = "transliteration-runtime-android/src/main/assets/models/transliteration"
    canonical_traces_file = os.path.join(models_dir, "canonical_reference_traces.json")
    with open(canonical_traces_file, "r", encoding="utf-8") as f:
        traces_data = json.load(f)["traces"]
        
    traces_by_lang = {}
    for t in traces_data:
        traces_by_lang.setdefault(t["language"], []).append(t)
        
    languages = ["hi-IN", "mr-IN", "gu-IN", "pa-IN"]
    master_ledger = {}
    
    for lang in languages:
        param_file = os.path.join(models_dir, f"{lang}.params")
        onnx_file = os.path.join(models_dir, f"{lang}.onnx")
        
        print(f"\n{'='*80}")
        print(f"PROCESSING LANGUAGE: {lang}")
        print(f"{'='*80}")
        
        assert os.path.exists(param_file), f"Missing params: {param_file}"
        raw_weights = parse_djl_params(param_file)
        
        source_param_count = sum(arr.size for arr in raw_weights.values())
        print(f"SOURCE_TENSOR_COUNT    = {len(raw_weights)}")
        print(f"SOURCE_PARAMETER_COUNT = {source_param_count}")
        assert len(raw_weights) == 126, f"Expected 126 tensors, got {len(raw_weights)}"
        assert source_param_count == 7487616, f"Expected 7487616 params, got {source_param_count}"
        
        model = AerisTransformer()
        ledger = load_weights(model, raw_weights)
        model.eval()
        
        master_ledger[lang] = {
            "source_tensor_count": len(raw_weights),
            "source_parameter_count": source_param_count,
            "tensors": ledger
        }
        
        dummy_src = torch.zeros((1, 64), dtype=torch.long)
        dummy_tgt = torch.tensor([[1]], dtype=torch.long)
        dummy_src_mask = torch.zeros((1, 64), dtype=torch.bool)
        dummy_tgt_mask = torch.zeros((1, 1), dtype=torch.bool)
        
        print(f"Exporting to: {onnx_file}")
        torch.onnx.export(
            model,
            (dummy_src, dummy_tgt, dummy_src_mask, dummy_tgt_mask),
            onnx_file,
            opset_version=18,
            input_names=["src", "tgt", "src_mask", "tgt_mask"],
            output_names=["logits"],
            dynamic_axes={
                "src": {0: "batch_size"},
                "tgt": {0: "batch_size", 1: "tgt_len"},
                "src_mask": {0: "batch_size"},
                "tgt_mask": {0: "batch_size", 1: "tgt_len"},
                "logits": {0: "batch_size", 1: "tgt_len"}
            },
            dynamo=False
        )
        
        # Verify ONNX model integrity
        onnx_model = onnx.load(onnx_file)
        onnx.checker.check_model(onnx_model)
        print("ONNX CHECKER: PASS")
        
        onnx_init_params = sum(np.prod(init.dims) for init in onnx_model.graph.initializer)
        print(f"ONNX_INITIALIZER_PARAMS = {onnx_init_params}")
        assert onnx_init_params == 7487616, f"Expected 7487616 onnx init params, got {onnx_init_params}"
        
        # Verify Numerical Parity against Canonical Desktop Reference Traces
        session = ort.InferenceSession(onnx_file, providers=["CPUExecutionProvider"])
        lang_traces = traces_by_lang.get(lang, [])
        max_err = 0.0
        for trace in lang_traces:
            word = trace["word"]
            src_tokens, src_mask = encode_ascii(word)
            
            # Step 1
            tgt_tokens = np.array([[1]], dtype=np.int64)
            tgt_mask = np.array([[False]], dtype=bool)
            out = session.run(["logits"], {
                "src": src_tokens.numpy(),
                "tgt": tgt_tokens,
                "src_mask": src_mask.numpy(),
                "tgt_mask": tgt_mask
            })[0]
            step1_ort = out[0, 0]
            expected_step1 = np.array(trace["step1Logits"], dtype=np.float32)
            diff1 = np.abs(step1_ort - expected_step1)
            max_err = max(max_err, float(np.max(diff1)))
            
            # Step 2
            tgt_tokens_s2 = np.array([[1, 4]], dtype=np.int64)
            tgt_mask_s2 = np.array([[False, False]], dtype=bool)
            out_s2 = session.run(["logits"], {
                "src": src_tokens.numpy(),
                "tgt": tgt_tokens_s2,
                "src_mask": src_mask.numpy(),
                "tgt_mask": tgt_mask_s2
            })[0]
            step2_ort = out_s2[0, 1]
            expected_step2 = np.array(trace["step2LogitsPrefix14"], dtype=np.float32)
            diff2 = np.abs(step2_ort - expected_step2)
            max_err = max(max_err, float(np.max(diff2)))
            
        print(f"CANONICAL PARITY MAX ABS LOGIT ERROR = {max_err:.6f}")
        assert max_err < 1e-4, f"Parity error too high: {max_err}"
        print(f"PARITY GATE: PASS (100% matched within < 1e-4)")
        
    ledger_path = os.path.join(models_dir, "onnx_parameter_ledger.json")
    with open(ledger_path, "w", encoding="utf-8") as f:
        json.dump(master_ledger, f, indent=2)
    print(f"\nSaved parameter ledger to: {ledger_path}")
    print("\nALL 4 ONNX FP32 MODELS EXPORTED AND VERIFIED SUCCESSFULLY!")

if __name__ == "__main__":
    export_all()
