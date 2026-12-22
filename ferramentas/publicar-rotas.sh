#!/usr/bin/env bash
# Envia os pacotes de rotas e busca para a release do GitHub e publica a lista mapas.json.
cd "$(dirname "$0")/.."
[ -f ferramentas/local.sh ] && . ferramentas/local.sh   # caminhos deste computador (veja local.exemplo.sh)
G="${GH:-gh}"
R=V3rik/navegador-offline-mapas
TAG=mapas-2026-12
enviar() { for t in 1 2 3; do $G release upload $TAG "$1" -R $R --clobber && { echo "enviado $(basename $1)"; return 0; }; sleep 20; done; echo "FALHOU $1"; return 1; }
existentes=$($G release view $TAG -R $R --json assets --jq '.assets[] | "\(.name) \(.size)"')
for f in mapas/rotas/*.rotas mapas/rotas/*.busca; do
  [ -e "$f" ] || continue
  if echo "$existentes" | grep -qx "$(basename $f) $(stat -c %s $f)"; then continue; fi
  enviar "$f"
done
python -I ferramentas/publicar-rotas.py --so-lista && enviar mapas/github/mapas.json
echo "TUDO ENVIADO"
