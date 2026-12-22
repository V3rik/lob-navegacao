#!/usr/bin/env bash
# Confere um pacote .rotas (conversões proibidas, emendas, tempo). Uso: bash ferramentas/testar-rotas.sh mapas/rotas/sp.rotas 200
# Antes, compile com: gradle compileReleaseUnitTestKotlin
cd "$(dirname "$0")/.."
[ -f ferramentas/local.sh ] && . ferramentas/local.sh   # caminhos deste computador (veja local.exemplo.sh)
KT=$(find "$HOME/.gradle/caches/modules-2" -name "kotlin-stdlib-2.1.0.jar" | head -1)
command -v cygpath >/dev/null && KT=$(cygpath -m "$KT") && SEP=";" || SEP=":"
export MSYS2_ARG_CONV_EXCL="*"
"${JAVA_HOME:?defina JAVA_HOME}/bin/java" -Xmx700m -cp "app/build/tmp/kotlin-classes/release${SEP}app/build/tmp/kotlin-classes/releaseUnitTest${SEP}$KT" com.navegador.offline.TesteRotasKt "$@"
