# -*- coding: utf-8 -*-
"""
Prepara o modelo do Cadu (Piper) para o motor sherpa-onnx: acrescenta os dados que ele pede e cria tokens.txt.
Uso: python -I preparar-cadu.py pt_BR-cadu-medium.onnx pasta-de-saida
"""
import json, os, sys


def varint(n):
    out = b""
    while True:
        b = n & 127
        n >>= 7
        out += bytes([b | (128 if n else 0)])
        if not n:
            return out


def campo(num, dados):
    return varint(num << 3 | 2) + varint(len(dados)) + dados


origem, saida = sys.argv[1], sys.argv[2]
cfg = json.load(open(origem + ".json", encoding="utf-8"))
info = {"model_type": "vits", "comment": "piper", "language": "Portuguese", "voice": cfg["espeak"]["voice"],
        "has_espeak": "1", "n_speakers": str(cfg["num_speakers"]), "sample_rate": str(cfg["audio"]["sample_rate"])}
dados = open(origem, "rb").read()
# ONNX é protobuf: campos repetidos podem ser acrescentados no fim (14 = metadata_props, 1 = chave, 2 = valor)
for k, v in info.items():
    dados += campo(14, campo(1, k.encode()) + campo(2, v.encode()))
os.makedirs(saida, exist_ok=True)
open(os.path.join(saida, "cadu.onnx"), "wb").write(dados)
with open(os.path.join(saida, "tokens.txt"), "w", encoding="utf-8", newline="\n") as f:
    for s, ids in cfg["phoneme_id_map"].items():
        if len(s) == 1:  # o motor só aceita um caractere por símbolo (ditongos juntos o espeak nem gera)
            f.write("%s %d\n" % (s, ids[0]))
print("ok", len(dados), cfg["inference"])
