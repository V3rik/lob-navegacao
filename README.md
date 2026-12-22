# Lob Navegação

**GPS para a central multimídia do carro que funciona sem internet.** Mapa 3D do Brasil, busca de endereço, rota curva a curva, voz em português e avisos de radar, tudo guardado no próprio aparelho.

![Navegação à noite, com prédios em 3D, próxima manobra e velocidade](docs/fotos/noite.jpg)

## Por que este projeto existe

O problema: a multimídia Android raramente tem internet própria. Quando o celular descarrega ou o sinal some, o GPS some junto. E vários apps offline conhecidos não instalam em multimídias.

Os objetivos:

1. **Nunca ficar sem GPS.** Depois de baixar o seu estado uma vez, mapa, busca e rota funcionam sem internet nenhuma.
2. **Rodar em multimídia comum**, com processador modesto e Android antigo.
3. **Distrair pouco:** falas curtas, noite sem brilho forte, avisos em um lugar só.
4. **Respeitar a privacidade:** sem conta e sem anúncio. Placa, endereços salvos e trajetos ficam no aparelho.

## Fotos

| Dia | Aviso de radar |
|---|---|
| ![Modo diurno](docs/fotos/dia.jpg) | ![Aviso de radar com distância](docs/fotos/radar.jpg) |

| Busca de endereço | Rota antes de sair |
|---|---|
| ![Busca offline](docs/fotos/busca.jpg) | ![Resumo da rota](docs/fotos/rota.jpg) |

As fotos são do app rodando em um emulador, com viagem simulada em São Paulo.

## O que ele faz

| Recurso | Sem internet? |
|---|---|
| Mapa 3D com ruas e prédios, dia e noite | Sim |
| Busca por rua, número, bairro, cidade e lugares | Sim |
| Rota curva a curva, com recálculo e conversões proibidas | Sim |
| Voz neural em português (Cadu) | Sim |
| Limite de velocidade da via | Sim |
| Avisos de radar e posto policial com voz; lombada só na tela | Sim, depois de sincronizar a região |
| Avisos com outro app aberto (rádio, música) | Sim |
| Rodízio de São Paulo pela placa | Sim |
| Atualizar radares, lombadas e postos | Precisa de internet |

O passo a passo de cada função está no [manual](LEIA-ME.md).

## Como instalar

1. Baixe o APK na página **Releases** deste repositório e copie para um pendrive.
2. Na multimídia, abra o arquivo e permita "instalar de fontes desconhecidas".
3. Abra o app, permita a localização e toque em **Baixar mapa do estado** (use Wi-Fi: um estado grande passa de 1 GB).

Precisa de **Android 6 ou mais novo** e **OpenGL ES 3.0**.

## Funciona na minha multimídia?

O mesmo APK serve para todas: ele já traz os processadores de 32 e 64 bits e se ajusta ao tamanho da tela.

| 800×480 | 1920×720 (larga) | Em pé |
|---|---|---|
| ![Tela 800x480](docs/fotos/tela-800x480.jpg) | ![Tela larga](docs/fotos/tela-1920x720.jpg) | ![Tela em pé](docs/fotos/tela-em-pe-768x1024.jpg) |

O guia [Várias versões de multimídia](docs/MULTIMIDIAS.md) explica o que muda entre os modelos, como testar e como o projeto cresce sem virar um app diferente para cada marca.

## Como funciona por dentro

```mermaid
flowchart LR
  OSM[OpenStreetMap] --> F[Ferramentas no PC]
  F --> G[Pacotes por estado no GitHub]
  G -->|uma vez, com internet| A[(Memória da multimídia)]
  A --> M[Mapa 3D]
  A --> B[Busca]
  A --> R[Rota]
  GPS[GPS do carro] --> R
  R --> V[Voz e avisos]
```

- **App:** Kotlin, sem bibliotecas extras de interface. Mapa com MapLibre Native.
- **Rota:** algoritmo A* próprio, sobre um arquivo compacto por estado (`.rotas`).
- **Busca:** banco SQLite com índice de texto (`.busca`).
- **Voz:** modelo Piper "Cadu" pelo motor sherpa-onnx. Se o aparelho for lento, o app usa a voz do Android.

| Pasta | O que tem |
|---|---|
| `app/` | O aplicativo Android |
| `ferramentas/` | Scripts que geram e publicam os mapas e as rotas |
| `docs/` | Fotos e guias |

Para compilar, com JDK 17 e Android SDK 35:

```powershell
.\gradlew.bat assembleRelease
```

## Limites conhecidos

- A rota funciona dentro de um estado; ainda não cruza a divisa.
- Radares, limites e conversões proibidas dependem do que está cadastrado no OpenStreetMap. **A placa da rua sempre vale mais que o app.**
- Não há trânsito em tempo real.

## Próximos passos

Rota que evita o rodízio, abrir ao ligar o carro, postos de combustível no caminho, evitar pedágio e rota entre estados.

## Créditos e licenças

O código do Lob Navegação usa a licença [GPL 3](LICENSE): você pode usar, modificar e distribuir, desde que ofereça o código-fonte sob a mesma licença.

Dados © colaboradores do OpenStreetMap. A lista completa está em [Licenças](docs/LICENCAS.md).
