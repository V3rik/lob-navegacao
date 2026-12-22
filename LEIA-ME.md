# Manual do Lob Navegação — versão 0.3.3

App de GPS para a multimídia do carro: mapa 3D offline, **busca de endereço e rota curva a curva sem internet**, velocímetro, limite da via e avisos de **radar, lombada e posto policial** com voz e beep.

## O que já funciona nesta versão

- **Mapa 3D offline**: ruas, prédios em 3D e nomes das ruas, lidos de um arquivo `.pmtiles` no aparelho, sem internet.
- **Busca de endereço offline** (botão da lupa, no topo dos botões da direita):
  - Encontra rua com número, rua, bairro, cidade e lugares (shopping, posto, hospital, escola…).
  - Não precisa de acento: "shopping tambore" acha o Shopping Tamboré. Abreviações como "av" e "r" também valem.
  - Se o número não estiver no mapa, leva para a rua.
  - Também dá para **segurar o dedo no mapa** para escolher o destino.
  - **Endereços salvos**: na tela da rota, toque em **★ Salvar** e dê um nome (Casa, Trabalho…). Ao abrir a busca aparecem os salvos e os últimos destinos. Segure um salvo para apagar.
- **Rota offline curva a curva**:
  - Mostra o caminho, a distância, o tempo e a hora de chegada antes de começar.
  - Fala as manobras com antecedência ("Em 300 metros, vire à direita na Rua…"), inclusive saídas de rodovia e rotatórias.
  - A linha azul vai sumindo atrás do carro, e uma **seta branca** em cima dela mostra para onde virar na próxima manobra.
  - Se você sair do caminho, recalcula sozinha.
  - Para encerrar a rota, toque no X (no lugar da lupa).
- **GPS**: o carro segue a rua com a câmera inclinada (3D) ou vista de cima (2D), bem perto; ela abre um pouco conforme a velocidade.
- **Velocímetro** e **placa de limite** da rua.
  - O limite vem do OpenStreetMap e fica guardado no pacote de rotas, então aparece **sem internet**.
  - Rua sem limite cadastrado: a placa mostra o limite padrão do tipo de via, um pouco apagada (é estimado, e não dispara o aviso de excesso).
  - O arco fica vermelho quando você passa do limite.
- **Avisos de radar, lombada e posto policial**:
  - Só avisa o que está à frente, no sentido em que você anda.
  - Mostra um cartão no canto direito e fala radares e postos policiais. Lombada só aparece na tela, sem fala.
  - Perto do radar dá um beep que acelera conforme você chega. Acima do limite, o beep fica agudo e duplo.
  - No posto policial toca um sinal de dois tons.
- **Sincronização automática**:
  - Quando a multimídia tem internet, baixa do OpenStreetMap os radares, lombadas e postos num raio de 30 km, e os limites das ruas num raio de 6 km.
  - Tudo fica salvo e continua valendo offline.
  - O app vai acumulando as regiões por onde você passa.
- **Voz Cadu**: voz neural em português, gerada no próprio aparelho, sem internet.
  - Uma fala nunca corta a outra: a próxima espera a anterior terminar.
  - Ao abrir, o app mede se o aparelho dá conta. Se for lento demais, ou enquanto a voz carrega, quem fala é a voz do Android.
  - Em ☰ › **Voz** dá para ver qual está em uso e trocar.
- **Avisos em segundo plano**: com outro app na tela (rádio, música), os radares e a rota continuam sendo falados.
  - O botão voltar não fecha o app, só o coloca para trás. Para desligar: **Parar avisos** na notificação, ou ☰ › **Avisos em segundo plano**.
  - Com o carro parado por 30 minutos e o app escondido, ele se desliga sozinho para poupar a bateria.
- **Conversões proibidas**: a rota respeita as proibições e as conversões obrigatórias cadastradas no OpenStreetMap.
  - Não considera as que valem só em certos horários, nem as que dependem de um trecho inteiro de rua.
- **Rodízio de São Paulo**: em ☰ › **Placa do carro (rodízio)** informe a placa (fica só no aparelho). No dia do rodízio, perto de São Paulo, aparece um **cartão vermelho**, com aviso por voz; no horário restrito (7h–10h e 17h–20h) ele diz se você está dentro do centro expandido. Feriados e suspensões do rodízio não são considerados.
- **Leve para a multimídia**: o mapa roda a no máximo 30 quadros por segundo e não redesenha nada com o carro parado.
- **Marcar alerta com um toque**: radar, lombada ou posto policial na posição atual. Fica salvo no aparelho.
- **Modo noturno suave**:
  - Muda sozinho pelo horário, das 18h às 6h.
  - Toque no botão da lua ou do sol para trocar na mão. Segure o botão para voltar ao automático.
- **Simulação de viagem** para testar parado:
  - Abra o Menu e escolha "Iniciar simulação".
  - Segure o dedo no mapa para escolher para onde o carro vai.
  - Com uma rota iniciada, o carro simulado segue a rota sozinho.

## Ainda não está nesta versão (próximas etapas)

| Etapa | O que entra |
|---|---|
| próximas | Rota que evita o rodízio, postos de combustível no caminho, evitar pedágio, avisos de curva perigosa |
| depois | Rota entre estados diferentes (hoje a rota funciona dentro de um estado) |

## Como instalar na multimídia

1. Copie `APK\LobNavegacao-0.3.3.apk` para um pendrive. Ele instala por cima da 0.3.3 ou mais nova sem perder o mapa. Vindo da 0.3.2 ou mais antiga, desinstale antes (a assinatura mudou) e baixe o mapa de novo.
2. Na multimídia, abra o gerenciador de arquivos e toque no APK. Se pedir, permita "instalar de fontes desconhecidas".
3. Abra o **Lob Navegação** e permita a **localização** (e o acesso a arquivos, se pedir).

Requisitos: **Android 6 ou mais novo** com **OpenGL ES 3.0**, o que quase toda multimídia dos últimos anos tem. O mesmo APK funciona em processador de 32 ou 64 bits.

Se a multimídia for muito antiga e não tiver OpenGL ES 3, o app mostra uma mensagem avisando, em vez de fechar sozinho.

## Como colocar o mapa (o jeito fácil: por link)

1. Conecte a multimídia (ou o celular) à internet, de preferência no Wi-Fi.
2. Abra o app e toque em **"Baixar mapa do estado"** (no ☰ Menu ou na tela inicial).
3. Escolha o estado na lista. O estado onde você está aparece primeiro, com 📍. Ele baixa o mapa e também o pacote de rotas e busca. Espere terminar.
   - Já tem o mapa do Brasil inteiro? Escolha **"Só rotas e busca: <seu estado>"** (logo abaixo do seu estado).
   - Se a internet cair, toque em "Baixar mapa do estado" de novo: o download continua de onde parou.
   - Para usar outra lista de mapas, segure o botão "Baixar mapa do estado" e cole o link.
4. Pronto. O mapa fica salvo e funciona **sem internet**.

Os mapas ficam no repositório público https://github.com/V3rik/navegador-offline-mapas. O Brasil inteiro é baixado em partes e o app junta tudo sozinho.

## Como gerar o arquivo do mapa no PC (opcional)

No PC, abra o PowerShell dentro desta pasta e rode um dos comandos abaixo:

```powershell
.\ferramentas\baixar-mapa.ps1 -Regiao sp
```

```powershell
.\ferramentas\baixar-mapa.ps1 -Regiao brasil
```

- Regiões prontas: `brasil`, `sp`, `rj`, `mg`, `pr`, `sc`, `rs`, `ba`, `go-df`, `es`, `pe`, `ce`.
- O arquivo fica na pasta `mapas`.
- O Brasil inteiro deve ter alguns GB, e um estado, algumas centenas de MB.
- Para colocar o mapa na multimídia:
  1. Copie o arquivo para o pendrive ou cartão de memória.
  2. No app, toque em "Escolher arquivo .pmtiles". O app copia o mapa para a memória interna.
  3. No Android 10 ou mais antigo, deixar o arquivo na raiz do pendrive ou na pasta `Download` também funciona, porque o app o encontra sozinho.

## Como gerar os pacotes de rotas e busca no PC (opcional)

Os pacotes (`uf.rotas` e `uf.busca`) saem dos dados do OpenStreetMap baixados do Geofabrik (`*.osm.pbf`):

```powershell
python -m pip install osmium numpy shapely scipy
```

```powershell
bash ferramentas/gerar-rotas-todos.sh
```

Depois, `python -I ferramentas/publicar-rotas.py` envia os pacotes para o GitHub e atualiza a lista do app.

## Como compilar de novo (para quem for mexer no código)

```powershell
.\gradlew.bat assembleRelease
```

Precisa do JDK 17 (variável `JAVA_HOME`) e do Android SDK 35 (arquivo `local.properties` com `sdk.dir=...`).

O APK sai em `app\build\outputs\apk\release\app-release.apk`.

## De onde vêm os dados

- **Mapa e alertas**: © colaboradores do OpenStreetMap (licença ODbL), no formato do Protomaps.
- **Motor do mapa**: MapLibre Native (licença BSD).
- Radares e lombadas dependem do que está cadastrado no OpenStreetMap. Os que você marcar ficam só no seu aparelho.

## Ferramentas novas (0.3.0)

- `ferramentas/gerar-rotas-regioes.sh`: gera só as rotas de todos os estados em poucos minutos (lê cada região uma vez).
- `ferramentas/testar-rotas.sh`: confere um pacote de rotas (conversões proibidas, tempo, comparação com o caminho ideal).
- `ferramentas/preparar-cadu.py`: prepara o modelo da voz Cadu para o app.
- Para testar no emulador, compile com `gradle assembleRelease -Pemulador`. Sem isso, o APK sai menor, só para aparelhos reais.

Licenças da voz: o motor sherpa-onnx é Apache 2.0, mas inclui o **espeak-ng, que é GPL 3**. Para uso próprio não muda nada. Para distribuir ou vender o app, a GPL exige oferecer o código-fonte dele.
