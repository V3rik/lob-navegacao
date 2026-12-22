#!/usr/bin/env bash
# Envia os mapas gerados para a release do GitHub e publica a lista mapas.json.
set -u
cd "$(dirname "$0")/.."
[ -f ferramentas/local.sh ] && . ferramentas/local.sh   # caminhos deste computador (veja local.exemplo.sh)
G="${GH:-gh}"
R=V3rik/navegador-offline-mapas
TAG=mapas-2026-12
OUT=mapas/github
LISTA="ac|Acre al|Alagoas ap|Amapá am|Amazonas ba|Bahia ce|Ceará df|Distrito_Federal es|Espírito_Santo go|Goiás ma|Maranhão mt|Mato_Grosso ms|Mato_Grosso_do_Sul mg|Minas_Gerais pa|Pará pb|Paraíba pr|Paraná pe|Pernambuco pi|Piauí rj|Rio_de_Janeiro rn|Rio_Grande_do_Norte rs|Rio_Grande_do_Sul ro|Rondônia rr|Roraima sc|Santa_Catarina sp|São_Paulo se|Sergipe to|Tocantins"
enviar() { for t in 1 2 3; do $G release upload $TAG "$1" -R $R --clobber && return 0; echo "tentando de novo $1"; sleep 20; done; echo "FALHOU envio $1"; return 1; }
for item in $LISTA; do
  uf=${item%%|*}; f="$OUT/$uf.pmtiles"
  until [ -s "$f" ]; do sleep 30; done
  echo "enviando $uf ($(( $(stat -c %s "$f") / 1048576 )) MB)"; enviar "$f"
done
# Brasil inteiro em partes de até 1900 MB
f="$OUT/brasil.pmtiles"
until [ -s "$f" ]; do sleep 30; done
rm -f "$OUT"/brasil.pmtiles.parte*
split -b 1900M -d -a 1 "$f" "$OUT/brasil.pmtiles.parte"
for p in "$OUT"/brasil.pmtiles.parte*; do echo "enviando $(basename $p)"; enviar "$p"; done
# Lista de mapas
{
  echo '{"mapas":['
  echo -n '  {"nome":"Brasil inteiro","arquivo":"brasil.pmtiles","mb":'$(( $(stat -c %s "$f") / 1048576 ))',"url":"brasil.pmtiles","partes":['
  sep=""; for p in "$OUT"/brasil.pmtiles.parte*; do echo -n "$sep\"$(basename $p)\""; sep=","; done
  echo -n '],"tamanhos":['
  sep=""; for p in "$OUT"/brasil.pmtiles.parte*; do echo -n "$sep$(stat -c %s $p)"; sep=","; done
  echo ']}'
  for item in $LISTA; do
    uf=${item%%|*}; nome=${item#*|}; nome=${nome//_/ }
    echo "  ,{\"nome\":\"$nome\",\"arquivo\":\"$uf.pmtiles\",\"url\":\"$uf.pmtiles\",\"mb\":$(( $(stat -c %s "$OUT/$uf.pmtiles") / 1048576 ))}"
  done
  echo ']}'
} > "$OUT/mapas.json"
enviar "$OUT/mapas.json"
echo "TUDO ENVIADO"
