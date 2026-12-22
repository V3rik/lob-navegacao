#!/usr/bin/env bash
# Gera os pacotes de rotas e busca (uf.rotas + uf.busca) de todos os estados.
# Uso: bash ferramentas/gerar-rotas-todos.sh [lista de regiões, ex.: "sudeste sul"]
cd "$(dirname "$0")/.."
[ -f ferramentas/local.sh ] && . ferramentas/local.sh   # caminhos deste computador (veja local.exemplo.sh)
OSM="${OSM:-osm}"
OUT=mapas/rotas
mkdir -p $OUT
regioes="${1:-sudeste sul nordeste norte centro-oeste}"
EXTRA="${2:-}"
while IFS='|' read -r uf reg bbox; do
  [ -z "$uf" ] && continue
  case " $regioes " in *" $reg "*) ;; *) continue;; esac
  if [ -s "$OUT/$uf.rotas" ] && [ -s "$OUT/$uf.busca" ] && [ "$OUT/$uf.rotas" -nt ferramentas/gerar-rotas.py ]; then echo "ja existe $uf"; continue; fi
  echo "gerando $uf ($reg) $(date +%H:%M)"
  python -E -P ferramentas/gerar-rotas.py "$OSM/$reg-latest.osm.pbf" "$OUT/$uf" --bbox="$bbox" $EXTRA 2>&1 | grep -E "rotas:|busca:|Error|error" || echo "FALHOU $uf"
done <<'LISTA'
sp|sudeste|-53.2,-25.4,-44.1,-19.7
rj|sudeste|-44.9,-23.4,-40.9,-20.7
mg|sudeste|-51.1,-22.95,-39.8,-14.2
es|sudeste|-41.9,-21.4,-39.6,-17.8
pr|sul|-54.7,-26.8,-48.0,-22.5
sc|sul|-53.9,-29.4,-48.3,-25.9
rs|sul|-57.7,-33.8,-49.6,-27.0
ba|nordeste|-46.7,-18.4,-37.3,-8.5
ce|nordeste|-41.5,-7.9,-37.2,-2.7
pe|nordeste|-41.4,-9.5,-34.8,-7.2
al|nordeste|-38.3,-10.55,-35.1,-8.8
se|nordeste|-38.3,-11.6,-36.35,-9.5
pb|nordeste|-38.8,-8.35,-34.7,-6.0
rn|nordeste|-38.6,-6.99,-34.9,-4.8
pi|nordeste|-46.0,-10.95,-40.35,-2.7
ma|nordeste|-48.8,-10.3,-41.7,-1.0
ac|norte|-74.0,-11.2,-66.6,-7.1
ap|norte|-54.9,-1.3,-49.8,4.5
am|norte|-73.9,-9.9,-56.0,2.3
pa|norte|-58.9,-9.9,-46.0,2.6
ro|norte|-66.9,-13.75,-59.7,-7.95
rr|norte|-64.9,0.0,-58.8,5.3
to|norte|-50.8,-13.5,-45.6,-5.1
df|centro-oeste|-48.3,-16.1,-47.3,-15.5
go|centro-oeste|-53.3,-19.6,-45.9,-12.3
mt|centro-oeste|-61.7,-18.1,-50.2,-7.3
ms|centro-oeste|-58.2,-24.1,-50.9,-17.1
LISTA
echo "TERMINOU $regioes"
