#!/usr/bin/env bash
# Gera só os pacotes .rotas (sem a busca), lendo o arquivo de cada região uma vez para todos os estados dela.
# Uso: bash ferramentas/gerar-rotas-regioes.sh "sudeste sul" [pasta de saída]
cd "$(dirname "$0")/.."
[ -f ferramentas/local.sh ] && . ferramentas/local.sh   # caminhos deste computador (veja local.exemplo.sh)
OSM="${OSM:-osm}"
OUT="${2:-mapas/rotas}"
mkdir -p "$OUT"
for reg in ${1:-sudeste sul nordeste norte centro-oeste}; do
  areas=$(grep -E "^[a-z]{2}\|$reg\|" ferramentas/gerar-rotas-todos.sh | tr -d '\r' | awk -F'|' '{print $1"="$3}')
  echo "### $reg $(date +%H:%M)"
  python -E -P ferramentas/gerar-rotas.py --regiao "$OSM/$reg-latest.osm.pbf" "$OUT" $areas 2>&1 || echo "FALHOU $reg"
done
echo "TERMINOU $1 $(date +%H:%M)"
