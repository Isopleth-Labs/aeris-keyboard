import torch
import torch.nn as nn
import torch.nn.functional as F
import math
import sys
import unicodedata

if hasattr(sys.stdout, 'reconfigure'):
    sys.stdout.reconfigure(encoding='utf-8')

class FairseqSinusoidalPositionalEmbedding(nn.Module):
    def __init__(self, embedding_dim, padding_idx=1):
        super().__init__()
        self.embedding_dim = embedding_dim
        self.padding_idx = padding_idx
        
    def forward(self, x):
        # x shape: [batch_size, seq_len]
        seq_len = x.size(1)
        half_dim = self.embedding_dim // 2
        emb = math.log(10000) / (half_dim - 1)
        emb = torch.exp(torch.arange(half_dim, dtype=torch.float32) * -emb)
        positions = torch.arange(2, seq_len + 2, dtype=torch.float32)
        emb = positions.unsqueeze(1) * emb.unsqueeze(0)
        emb = torch.cat([torch.sin(emb), torch.cos(emb)], dim=1).view(seq_len, self.embedding_dim)
        return emb.unsqueeze(0).to(x.device)

class StandaloneTransformerEncoderLayer(nn.Module):
    def __init__(self, d_model=256, nhead=4, dim_feedforward=1024):
        super().__init__()
        self.self_attn = nn.MultiheadAttention(d_model, nhead, bias=True, batch_first=True)
        self.self_attn_layer_norm = nn.LayerNorm(d_model)
        self.fc1 = nn.Linear(d_model, dim_feedforward)
        self.fc2 = nn.Linear(dim_feedforward, d_model)
        self.final_layer_norm = nn.LayerNorm(d_model)
        
    def forward(self, x):
        # Pre-LN: x = x + attn(ln(x))
        x_norm = self.self_attn_layer_norm(x)
        attn_out, _ = self.self_attn(x_norm, x_norm, x_norm, need_weights=False)
        x = x + attn_out
        
        x_norm2 = self.final_layer_norm(x)
        ffn_out = self.fc2(F.gelu(self.fc1(x_norm2)))
        x = x + ffn_out
        return x

class StandaloneTransformerDecoderLayer(nn.Module):
    def __init__(self, d_model=256, nhead=4, dim_feedforward=1024):
        super().__init__()
        self.self_attn = nn.MultiheadAttention(d_model, nhead, bias=True, batch_first=True)
        self.self_attn_layer_norm = nn.LayerNorm(d_model)
        self.encoder_attn = nn.MultiheadAttention(d_model, nhead, bias=True, batch_first=True)
        self.encoder_attn_layer_norm = nn.LayerNorm(d_model)
        self.fc1 = nn.Linear(d_model, dim_feedforward)
        self.fc2 = nn.Linear(dim_feedforward, d_model)
        self.final_layer_norm = nn.LayerNorm(d_model)
        
    def forward(self, x, memory, tgt_mask=None, tgt_key_padding_mask=None):
        # Self attention (pre-LN)
        x_norm = self.self_attn_layer_norm(x)
        attn_out, _ = self.self_attn(x_norm, x_norm, x_norm, attn_mask=tgt_mask, key_padding_mask=tgt_key_padding_mask, need_weights=False)
        x = x + attn_out
        
        # Cross attention (pre-LN)
        x_norm2 = self.encoder_attn_layer_norm(x)
        cross_out, _ = self.encoder_attn(x_norm2, memory, memory, need_weights=False)
        x = x + cross_out
        
        # FFN (pre-LN)
        x_norm3 = self.final_layer_norm(x)
        ffn_out = self.fc2(F.gelu(self.fc1(x_norm3)))
        x = x + ffn_out
        return x

class IndicXlitStandaloneModel(nn.Module):
    def __init__(self, src_vocab_size=54, tgt_vocab_size=806, d_model=256, nhead=4, num_layers=6, dim_feedforward=1024):
        super().__init__()
        self.d_model = d_model
        self.scale = math.sqrt(d_model)
        
        # Encoder
        self.encoder_embed_tokens = nn.Embedding(src_vocab_size, d_model)
        self.encoder_embed_positions = FairseqSinusoidalPositionalEmbedding(d_model)
        self.encoder_layernorm_embedding = nn.LayerNorm(d_model)
        self.encoder_layers = nn.ModuleList([
            StandaloneTransformerEncoderLayer(d_model, nhead, dim_feedforward) for _ in range(num_layers)
        ])
        self.encoder_layer_norm = nn.LayerNorm(d_model)
        
        # Decoder
        self.decoder_embed_tokens = nn.Embedding(tgt_vocab_size, d_model)
        self.decoder_embed_positions = FairseqSinusoidalPositionalEmbedding(d_model)
        self.decoder_layernorm_embedding = nn.LayerNorm(d_model)
        self.decoder_layers = nn.ModuleList([
            StandaloneTransformerDecoderLayer(d_model, nhead, dim_feedforward) for _ in range(num_layers)
        ])
        self.decoder_layer_norm = nn.LayerNorm(d_model)
        self.output_projection = nn.Linear(d_model, tgt_vocab_size, bias=False)

    def encode(self, src_tokens):
        x = self.encoder_embed_tokens(src_tokens) * self.scale + self.encoder_embed_positions(src_tokens)
        x = self.encoder_layernorm_embedding(x)
        for layer in self.encoder_layers:
            x = layer(x)
        x = self.encoder_layer_norm(x)
        return x

    def decode_step(self, prev_tokens, memory):
        seq_len = prev_tokens.size(1)
        tgt_mask = torch.triu(torch.full((seq_len, seq_len), float('-inf'), device=prev_tokens.device), diagonal=1)
        
        x = self.decoder_embed_tokens(prev_tokens) * self.scale + self.decoder_embed_positions(prev_tokens)
        x = self.decoder_layernorm_embedding(x)
        for layer in self.decoder_layers:
            x = layer(x, memory, tgt_mask=tgt_mask)
        x = self.decoder_layer_norm(x)
        logits = self.output_projection(x[:, -1, :]) # Logits of last step
        return logits

    def decode(self, prev_tokens, memory, tgt_mask=None, tgt_key_padding_mask=None):
        seq_len = prev_tokens.size(1)
        if tgt_mask is None:
            tgt_mask = torch.triu(torch.full((seq_len, seq_len), float('-inf'), device=prev_tokens.device), diagonal=1)
        
        x = self.decoder_embed_tokens(prev_tokens) * self.scale + self.decoder_embed_positions(prev_tokens)
        x = self.decoder_layernorm_embedding(x)
        for layer in self.decoder_layers:
            x = layer(x, memory, tgt_mask=tgt_mask, tgt_key_padding_mask=tgt_key_padding_mask)
        x = self.decoder_layer_norm(x)
        logits = self.output_projection(x) # [batch, seq_len, 806]
        return logits

def load_indicxlit_model(ckpt_path):
    ckpt = torch.load(ckpt_path, map_location="cpu", weights_only=False)
    m = ckpt["model"]
    model = IndicXlitStandaloneModel()
    
    # Map weights
    with torch.no_grad():
        model.encoder_embed_tokens.weight.copy_(m["encoder.embed_tokens.weight"])
        model.encoder_layernorm_embedding.weight.copy_(m["encoder.layernorm_embedding.weight"])
        model.encoder_layernorm_embedding.bias.copy_(m["encoder.layernorm_embedding.bias"])
        model.encoder_layer_norm.weight.copy_(m["encoder.layer_norm.weight"])
        model.encoder_layer_norm.bias.copy_(m["encoder.layer_norm.bias"])
        
        for i in range(6):
            el = model.encoder_layers[i]
            p = f"encoder.layers.{i}"
            # PyTorch MultiheadAttention in_proj_weight is [3*d, d] = cat(q, k, v)
            q_w = m[f"{p}.self_attn.q_proj.weight"]
            k_w = m[f"{p}.self_attn.k_proj.weight"]
            v_w = m[f"{p}.self_attn.v_proj.weight"]
            el.self_attn.in_proj_weight.copy_(torch.cat([q_w, k_w, v_w], dim=0))
            
            q_b = m[f"{p}.self_attn.q_proj.bias"]
            k_b = m[f"{p}.self_attn.k_proj.bias"]
            v_b = m[f"{p}.self_attn.v_proj.bias"]
            el.self_attn.in_proj_bias.copy_(torch.cat([q_b, k_b, v_b], dim=0))
            
            el.self_attn.out_proj.weight.copy_(m[f"{p}.self_attn.out_proj.weight"])
            el.self_attn.out_proj.bias.copy_(m[f"{p}.self_attn.out_proj.bias"])
            
            el.self_attn_layer_norm.weight.copy_(m[f"{p}.self_attn_layer_norm.weight"])
            el.self_attn_layer_norm.bias.copy_(m[f"{p}.self_attn_layer_norm.bias"])
            
            el.fc1.weight.copy_(m[f"{p}.fc1.weight"])
            el.fc1.bias.copy_(m[f"{p}.fc1.bias"])
            el.fc2.weight.copy_(m[f"{p}.fc2.weight"])
            el.fc2.bias.copy_(m[f"{p}.fc2.bias"])
            
            el.final_layer_norm.weight.copy_(m[f"{p}.final_layer_norm.weight"])
            el.final_layer_norm.bias.copy_(m[f"{p}.final_layer_norm.bias"])
            
        # Decoder weights
        model.decoder_embed_tokens.weight.copy_(m["decoder.embed_tokens.weight"])
        model.decoder_layernorm_embedding.weight.copy_(m["decoder.layernorm_embedding.weight"])
        model.decoder_layernorm_embedding.bias.copy_(m["decoder.layernorm_embedding.bias"])
        model.decoder_layer_norm.weight.copy_(m["decoder.layer_norm.weight"])
        model.decoder_layer_norm.bias.copy_(m["decoder.layer_norm.bias"])
        model.output_projection.weight.copy_(m["decoder.output_projection.weight"])
        
        for i in range(6):
            dl = model.decoder_layers[i]
            p = f"decoder.layers.{i}"
            # Self attn
            q_w = m[f"{p}.self_attn.q_proj.weight"]
            k_w = m[f"{p}.self_attn.k_proj.weight"]
            v_w = m[f"{p}.self_attn.v_proj.weight"]
            dl.self_attn.in_proj_weight.copy_(torch.cat([q_w, k_w, v_w], dim=0))
            
            q_b = m[f"{p}.self_attn.q_proj.bias"]
            k_b = m[f"{p}.self_attn.k_proj.bias"]
            v_b = m[f"{p}.self_attn.v_proj.bias"]
            dl.self_attn.in_proj_bias.copy_(torch.cat([q_b, k_b, v_b], dim=0))
            
            dl.self_attn.out_proj.weight.copy_(m[f"{p}.self_attn.out_proj.weight"])
            dl.self_attn.out_proj.bias.copy_(m[f"{p}.self_attn.out_proj.bias"])
            
            dl.self_attn_layer_norm.weight.copy_(m[f"{p}.self_attn_layer_norm.weight"])
            dl.self_attn_layer_norm.bias.copy_(m[f"{p}.self_attn_layer_norm.bias"])
            
            # Cross attn
            q_w = m[f"{p}.encoder_attn.q_proj.weight"]
            k_w = m[f"{p}.encoder_attn.k_proj.weight"]
            v_w = m[f"{p}.encoder_attn.v_proj.weight"]
            dl.encoder_attn.in_proj_weight.copy_(torch.cat([q_w, k_w, v_w], dim=0))
            
            q_b = m[f"{p}.encoder_attn.q_proj.bias"]
            k_b = m[f"{p}.encoder_attn.k_proj.bias"]
            v_b = m[f"{p}.encoder_attn.v_proj.bias"]
            dl.encoder_attn.in_proj_bias.copy_(torch.cat([q_b, k_b, v_b], dim=0))
            
            dl.encoder_attn.out_proj.weight.copy_(m[f"{p}.encoder_attn.out_proj.weight"])
            dl.encoder_attn.out_proj.bias.copy_(m[f"{p}.encoder_attn.out_proj.bias"])
            
            dl.encoder_attn_layer_norm.weight.copy_(m[f"{p}.encoder_attn_layer_norm.weight"])
            dl.encoder_attn_layer_norm.bias.copy_(m[f"{p}.encoder_attn_layer_norm.bias"])
            
            dl.fc1.weight.copy_(m[f"{p}.fc1.weight"])
            dl.fc1.bias.copy_(m[f"{p}.fc1.bias"])
            dl.fc2.weight.copy_(m[f"{p}.fc2.weight"])
            dl.fc2.bias.copy_(m[f"{p}.fc2.bias"])
            
            dl.final_layer_norm.weight.copy_(m[f"{p}.final_layer_norm.weight"])
            dl.final_layer_norm.bias.copy_(m[f"{p}.final_layer_norm.bias"])
            
    model.eval()
    return model
