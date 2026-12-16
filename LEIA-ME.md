# Meta Corrida – app Android

Lê a oferta de corrida da 99 e mostra uma bolinha no alto da tela:

O app conta a jornada em **horas de 60 minutos**, a partir da primeira oferta do dia,
e a meta é fazer **no mínimo R$ 18 em cada hora**.

Para cada oferta, o app **simula como a hora vai ficar quando a corrida terminar**.
Ele leva em conta quanto tempo a corrida toma (minutos da busca + viagem + embarque)
e uma espera de uns 5 minutos pela próxima chamada.

- **Verde (BOA):** depois da corrida, ainda dá tempo de bater os R$ 18 da hora
  (ou a corrida já completa a hora sozinha)
- **Vermelha (RUIM):** a corrida toma tanto tempo que não sobra hora para completar a meta,
  ou paga pouco e atrasa a próxima hora

Exemplos:
- Começo da hora, R$ 12,50 em 25 min: sobram 35 min para fazer R$ 5,50 → **verde**
- Começo da hora, R$ 16,50 em 55 min (R$ 18/h): sobram 5 min para fazer R$ 1,50 → **vermelho**
- Já fez R$ 13, chega uma de R$ 6 em 20 min: completa a hora → **verde**

A bolinha mostra a hora agora e como ela fica ao terminar a corrida, por exemplo:
"Ao terminar: 1ª hora R$ 12,50 de R$ 18,00 • faltam R$ 5,50 em 35 min".

O app **não aceita corridas e não toca na tela**. Quem aceita é você, na 99.
Ele também funciona sem internet e guarda tudo no próprio celular.

## Como gerar o APK (no computador)

1. Instale o **Android Studio** (é grátis).
2. Abra o Android Studio, clique em **Open** e escolha a pasta `MetaCorrida`.
3. Espere a sincronização terminar. Na primeira vez, ela baixa o que falta.
4. No menu, vá em **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
5. O arquivo fica em `app/build/outputs/apk/debug/app-debug.apk`.
6. Passe o APK para o celular e instale. É preciso permitir "instalar apps desconhecidos".

## Como ligar no celular

1. Abra o **Meta Corrida** e toque em **Ativar leitor (Acessibilidade)**.
2. Procure **Meta Corrida – leitor de ofertas** e ative.
   - **Android 13 ou mais novo:** se a opção aparecer cinza ou bloqueada, vá em
     *Configurações > Apps > Meta Corrida*, toque nos **⋮** (canto de cima) e depois em
     **Permitir configurações restritas**. Em seguida, volte e ative.
3. Abra a 99 e fique online. Quando chegar uma oferta, a bolinha aparece.

## Gerente da hora

Ele acompanha cada hora de trabalho e te avisa com **notificação, um cartão azul na tela e voz**.
Com fone, você ouve sem precisar olhar o celular.

- **Na metade da hora:** quanto você já fez e quanto falta.
  Ex.: "Meia hora. Você fez 9 reais. Faltam 9 reais."
- **Faltando 15 minutos** (se ainda falta dinheiro): o valor da corrida que fecha a hora.
  Ex.: "Faltam 15 minutos e 5 reais. Uma corrida de 5 reais fecha a hora."
- **Quando a hora fecha:** quanto fez, se bateu a meta e qual a meta da próxima hora.

**A meta da hora vai de R$ 18 a R$ 20:**
- Normalmente a meta de cada hora é **R$ 18** (o mínimo).
- Se uma hora ficar abaixo, a meta das próximas **sobe até R$ 20** para recuperar o atraso.
  Ex.: fez R$ 14 na 1ª hora (faltaram R$ 4) → a meta da 2ª hora vira R$ 20.
- A bolinha verde e vermelha usa sempre a meta da hora atual.

No app, a parte "Hoje" mostra cada hora já fechada com ✓ (bateu) ou ✗ (não bateu).
A voz pode ser desligada no app. Na primeira vez, o app pede permissão para mostrar notificações: aceite.

## Uso no dia a dia

- **Você não precisa tocar na bolinha.** O app percebe sozinho o que você fez na 99:
  - **Aceitou:** a corrida é somada na hora e aparece "✓ Corrida aceita e somada" por 4 segundos.
  - **Recusou, ou o tempo da oferta acabou:** a bolinha some na hora, para não atrapalhar a próxima chamada.
  - Se ele não perceber o aceite (por exemplo, se a 99 mudar o botão), tocar na bolinha também soma.
- **Toque longo** na bolinha fecha a bolinha.
- No app, o **painel "Hoje"** mostra o faturado, a média por hora e quanto falta para a meta.
- **Iniciar/Pausar jornada** conta as horas trabalhadas. A jornada começa sozinha na primeira corrida somada.
- **Desfazer última** serve para quando você tocar na bolinha sem querer.

## Metas que já vêm configuradas (dá para mudar no app)

| Item | Valor |
|---|---|
| Meta média do dia | R$ 20/h |
| Horas por dia | 10 |
| Meta mínima em cada hora | R$ 18 |
| Meta ideal (para recuperar atraso) | R$ 20 |
| Espera pela próxima chamada | 5 min |
| Gasolina | R$ 6,50/litro |
| Consumo | 40 km/l |

## Como ele lê a oferta

1. Primeiro, ele tenta ler o **texto** da tela da 99.
2. Se a 99 desenhar a oferta como imagem, ele **lê a imagem da tela**. Para isso, tira um print
   interno e reconhece o texto no próprio celular (Google ML Kit, sem internet). O print não é
   salvo nem enviado. Isso precisa de Android 11 ou mais novo.

## Atualizar o app

O APK é assinado sempre com a mesma chave (`app/metacorrida.keystore`), então cada versão nova
**instala por cima** da anterior e mantém as permissões. A primeira vez que você trocar para esta
versão, desinstale a antiga antes.

## Se a bolinha não aparecer

1. No app, ligue **Diagnóstico** e abra uma oferta na 99.
2. Volte ao Meta Corrida, toque em **Copiar leitura** e mande o texto para quem vai ajustar o app.
   Esse texto mostra o que o app conseguiu ler da tela da 99.
3. Se a 99 tiver outro nome de pacote no seu celular, adicione esse nome em
   `LeitorCorridaService.kt`, na lista `PACOTES_99`.

## Aviso

O app só lê a tela e não interage com a 99. Mesmo assim, a 99 pode mudar as regras ou o visual
do app dela a qualquer momento. Use por sua conta e risco.
