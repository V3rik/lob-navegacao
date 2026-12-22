#!/usr/bin/env bash
# Gera os mapas de todos os estados + Brasil inteiro (para publicar no GitHub).
set -u
cd "$(dirname "$0")/.."
P=ferramentas/bin/pmtiles.exe
OUT=mapas/github
B=$(curl -s https://build-metadata.protomaps.dev/builds.json | grep -o '"key":"[0-9]*\.pmtiles"' | tail -1 | cut -d'"' -f4)
echo "build $B"
while IFS='|' read -r uf nome bbox; do
  [ -z "$uf" ] && continue
  f="$OUT/$uf.pmtiles"
  if [ -s "$f" ]; then echo "ja existe $uf"; continue; fi
  echo "gerando $uf ($nome)"
  $P extract "https://build.protomaps.com/$B" "$f.tmp" --bbox="$bbox" --maxzoom=15 --download-threads=4 >/dev/null 2>&1 && mv "$f.tmp" "$f" || echo "FALHOU $uf"
  echo "ok $uf $(( $(stat -c %s "$f" 2>/dev/null || echo 0) / 1048576 )) MB"
done <<'LISTA'
ac|Acre|-74.0,-11.2,-66.6,-7.1
al|Alagoas|-38.3,-10.55,-35.1,-8.8
ap|Amapá|-54.9,-1.3,-49.8,4.5
am|Amazonas|-73.9,-9.9,-56.0,2.3
ba|Bahia|-46.7,-18.4,-37.3,-8.5
ce|Ceará|-41.5,-7.9,-37.2,-2.7
df|Distrito Federal|-48.3,-16.1,-47.3,-15.5
es|Espírito Santo|-41.9,-21.4,-39.6,-17.8
go|Goiás|-53.3,-19.6,-45.9,-12.3
ma|Maranhão|-48.8,-10.3,-41.7,-1.0
mt|Mato Grosso|-61.7,-18.1,-50.2,-7.3
ms|Mato Grosso do Sul|-58.2,-24.1,-50.9,-17.1
mg|Minas Gerais|-51.1,-22.95,-39.8,-14.2
pa|Pará|-58.9,-9.9,-46.0,2.6
pb|Paraíba|-38.8,-8.35,-34.7,-6.0
pr|Paraná|-54.7,-26.8,-48.0,-22.5
pe|Pernambuco|-41.4,-9.5,-34.8,-7.2
pi|Piauí|-46.0,-10.95,-40.35,-2.7
rj|Rio de Janeiro|-44.9,-23.4,-40.9,-20.7
rn|Rio Grande do Norte|-38.6,-6.99,-34.9,-4.8
rs|Rio Grande do Sul|-57.7,-33.8,-49.6,-27.0
ro|Rondônia|-66.9,-13.75,-59.7,-7.95
rr|Roraima|-64.9,0.0,-58.8,5.3
sc|Santa Catarina|-53.9,-29.4,-48.3,-25.9
sp|São Paulo|-53.2,-25.4,-44.1,-19.7
se|Sergipe|-38.3,-11.6,-36.35,-9.5
to|Tocantins|-50.8,-13.5,-45.6,-5.1
brasil|Brasil inteiro|-74.0,-33.8,-34.7,5.3
LISTA
echo "TERMINOU"
