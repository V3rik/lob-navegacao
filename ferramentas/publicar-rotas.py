# -*- coding: utf-8 -*-
"""
Monta a lista mapas.json com tudo (mapa + rotas + busca de cada estado).
O envio para o GitHub é feito por ferramentas/publicar-rotas.sh (que chama este script).
Uso: python -I ferramentas/publicar-rotas.py --so-lista
"""
import json
import os
import subprocess
import sys
import time

AQUI = os.path.dirname(os.path.abspath(__file__))
RAIZ = os.path.dirname(AQUI)
GH = os.environ.get("GH", "gh")
REPO = "V3rik/navegador-offline-mapas"
TAG = "mapas-2026-12"
MAPAS = os.path.join(RAIZ, "mapas", "github")
ROTAS = os.path.join(RAIZ, "mapas", "rotas")

ESTADOS = [("ac", "Acre"), ("al", "Alagoas"), ("ap", "Amapá"), ("am", "Amazonas"), ("ba", "Bahia"), ("ce", "Ceará"),
           ("df", "Distrito Federal"), ("es", "Espírito Santo"), ("go", "Goiás"), ("ma", "Maranhão"),
           ("mt", "Mato Grosso"), ("ms", "Mato Grosso do Sul"), ("mg", "Minas Gerais"), ("pa", "Pará"),
           ("pb", "Paraíba"), ("pr", "Paraná"), ("pe", "Pernambuco"), ("pi", "Piauí"), ("rj", "Rio de Janeiro"),
           ("rn", "Rio Grande do Norte"), ("rs", "Rio Grande do Sul"), ("ro", "Rondônia"), ("rr", "Roraima"),
           ("sc", "Santa Catarina"), ("sp", "São Paulo"), ("se", "Sergipe"), ("to", "Tocantins")]


def enviar(caminho):
    for tentativa in range(3):
        r = subprocess.run([GH, "release", "upload", TAG, caminho, "-R", REPO, "--clobber"], capture_output=True, text=True)
        if r.returncode == 0:
            print("enviado", os.path.basename(caminho), flush=True)
            return
        print("tentando de novo", os.path.basename(caminho), r.stderr.strip()[:200], flush=True)
        time.sleep(20)
    raise SystemExit("FALHOU envio " + caminho)


def caixas():
    """Retângulo (lon/lat) de cada estado, tirado da lista de gerar-rotas-todos.sh."""
    out = {}
    for linha in open(os.path.join(AQUI, "gerar-rotas-todos.sh"), encoding="utf-8"):
        partes = linha.strip().split("|")
        if len(partes) == 3 and len(partes[0]) == 2:
            out[partes[0]] = [float(x) for x in partes[2].split(",")]
    return out


def mb(n):
    return int(round(n / 1048576))


def main():
    ja = set()
    if "--so-lista" not in sys.argv:
        r = subprocess.run([GH, "release", "view", TAG, "-R", REPO, "--json", "assets"], capture_output=True, text=True, check=True)
        no_github = {a["name"]: a["size"] for a in json.loads(r.stdout)["assets"]}
        for uf, _ in ESTADOS:
            for ext in ("rotas", "busca"):
                f = os.path.join(ROTAS, "%s.%s" % (uf, ext))
                if not os.path.exists(f):
                    print("falta", f)
                    continue
                if no_github.get(os.path.basename(f)) == os.path.getsize(f):
                    ja.add(f)
                    continue
                enviar(f)

    itens = []
    br = json.load(open(os.path.join(MAPAS, "mapas.json"), encoding="utf-8"))["mapas"][0]
    assert br["arquivo"] == "brasil.pmtiles"
    itens.append(br)
    so_rotas = []
    bb = caixas()
    for uf, nome in ESTADOS:
        mapa = os.path.join(MAPAS, uf + ".pmtiles")
        extras = []
        for ext in ("rotas", "busca"):
            f = os.path.join(ROTAS, "%s.%s" % (uf, ext))
            if os.path.exists(f):
                extras.append({"arquivo": os.path.basename(f), "url": os.path.basename(f), "bytes": os.path.getsize(f)})
        tam_extras = sum(e["bytes"] for e in extras)
        itens.append({"nome": nome + (" (mapa + rotas)" if extras else ""), "arquivo": uf + ".pmtiles",
                      "url": uf + ".pmtiles", "bytes": os.path.getsize(mapa),
                      "mb": mb(os.path.getsize(mapa) + tam_extras), "extras": extras, "bbox": bb.get(uf)})
        if extras:
            so_rotas.append({"nome": "Só rotas e busca: " + nome, "arquivo": "", "url": "",
                             "mb": mb(tam_extras), "extras": extras})
    itens.extend(so_rotas)
    saida = os.path.join(MAPAS, "mapas.json")
    with open(saida, "w", encoding="utf-8") as f:
        f.write('{"mapas":[\n' + ",\n".join(json.dumps(i, ensure_ascii=False) for i in itens) + "\n]}\n")
    if "--so-lista" not in sys.argv:
        enviar(saida)
    print("lista pronta:", saida)


if __name__ == "__main__":
    main()
