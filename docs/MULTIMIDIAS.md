# Várias versões de multimídia

**Ideia central: um app só, que se adapta.** Fazer um APK por marca multiplica o trabalho e os defeitos. As diferenças entre aparelhos são poucas e quase todas dá para medir na hora em que o app abre.

## O que muda de uma multimídia para outra

| Diferença | O que acontece | Como o app trata |
|---|---|---|
| Android 6 a 15 | Permissões e serviços mudam | Um APK para todos (mínimo Android 6) |
| Processador 32 ou 64 bits | Código nativo diferente | O APK leva os dois |
| Tamanho da tela | Painéis podem se sobrepor | Medidas se ajustam à tela |
| Processador fraco | Voz neural lenta | Mede ao abrir e troca para a voz do Android |
| Placa de vídeo antiga (só OpenGL ES 2, como a Mali-400) | O mapa 3D não abre | **Não funciona**; o app avisa em vez de fechar |
| Pouca memória livre | O mapa do Brasil não cabe | Download por estado |
| Sistema que fecha apps escondidos | Avisos param em segundo plano | Serviço com notificação; em alguns modelos é preciso liberar o app nas configurações |

Multimídias que **não** rodam o app: as que não são Android (Linux, Windows CE) e as que só espelham o celular por Android Auto ou CarPlay. Para o Android Auto seria outro projeto, com as telas permitidas pelo Google.

O Android mostrado em "Sobre" às vezes é falso em modelos baratos. Vale mais instalar e testar do que confiar no número.

## Telas já conferidas

Conferidas no **emulador** (Android 10), com viagem simulada:

| Tela | Resultado |
|---|---|
| 1024×600 | Certo |
| 800×480 | Certo |
| 1280×720 | Certo |
| 1920×720 (larga) | Certo |
| 768×1024 (em pé) | Certo |

**Aparelhos reais:** a tabela abaixo começa vazia e cresce com os testes.

| Marca e modelo | Android | Processador | Tela | Voz Cadu | Segundo plano | Observação |
|---|---|---|---|---|---|---|
| | | | | | | |

## Como testar em um modelo novo

1. Instalar o APK e abrir. Se aparecer aviso de OpenGL, o aparelho não serve.
2. Baixar um estado pequeno e abrir uma rota.
3. Em ☰ › **Iniciar simulação de viagem**, conferir se o mapa anda liso e se nada fica coberto.
4. Em ☰ › **Voz**, anotar se ficou em "Cadu" ou "Android".
5. Abrir o rádio com a rota em andamento: as falas devem continuar e o volume da música baixar.
6. Desligar e ligar o carro: o GPS deve voltar sozinho.
7. Dirigir um trecho curto, de preferência com outra pessoa olhando o app.
8. Registrar em **Issues › Teste em multimídia**.

## Como o projeto cresce

1. **Agora: um APK universal.** Diferença nova vira ajuste automático no código, nunca uma cópia do projeto.
2. **Quando houver muitos aparelhos fracos: duas edições do mesmo código**, usando `productFlavors` do Gradle:
   - *Completa*: como hoje, cerca de 127 MB.
   - *Leve*: sem a voz Cadu e sem prédios 3D, bem menor.
3. **Se um modelo tiver um defeito só dele:** uma lista de exceções por modelo (`Build.MODEL`) dentro do app, com um comentário dizendo o motivo.

### Organização no GitHub

- `main` tem sempre a versão que funciona. Cada mudança nasce em um ramo próprio (`corrige-voz`, `tela-em-pe`).
- **Não criar um ramo por marca de multimídia:** eles se separam e cada correção teria de ser feita várias vezes.
- Cada versão pronta vira uma **Release** com o APK. O `versionCode` sempre aumenta, para instalar por cima sem perder o mapa.
- Todas as versões precisam da **mesma chave de assinatura**. Hoje o APK usa a chave de depuração do computador onde foi compilado. Antes de distribuir para outras pessoas, é preciso criar uma chave própria e guardar uma cópia segura fora do GitHub.
- Os mapas ficam em [outro repositório](https://github.com/V3rik/navegador-offline-mapas) e são atualizados sem mexer no app.
