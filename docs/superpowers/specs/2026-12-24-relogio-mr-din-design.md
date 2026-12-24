# Mr. Din no relógio (Wear OS)

**Para quê:** lançar um gasto falando no pulso, sem pegar o celular. Aprovado em 2026-12-24.

## O que faz
- Toca no atalho (tile) ou abre o app, fala, e vê o que foi lançado, com **Desfazer**.
- Visual: as peças do tema escuro do app (marinho, cartões com borda fina, títulos e valores em IBM Plex Mono, sobra em verde, crédito em laranja, × para excluir), reunidas em `Pecas.kt` e `Tema.kt`. Mudou em `src/styles.css`, muda lá.
- Tela inicial: sobra e cartão soltos no centro e, na borda, um arco para cada um. O da esquerda é o cartão sobre o limite, em pedaços (à vista, parcelas do mês, assinaturas e, mais apagadas, as parcelas futuras, que também ocupam o limite). Sem limite informado, mostra só a divisão da fatura. O da direita é a sobra sobre a renda. Rolando, a conta aberta por valor. Botão do Mr. Din pequeno no centro.
- Perguntas ao Mr. Din, pelo mesmo microfone: "quanto gastei com mercado?". O modelo escolhe os gastos e o servidor soma, garantindo o mês e a categoria; o relógio mostra o total e o que entrou nele. Sobra, fatura e limite vêm prontos dos totais. Alcança o mês atual e os 3 últimos fechados. Cada pergunta usa 1 crédito de IA.
- Mostrador: duas fontes de dados para o mostrador, "Sobra do mês" e "Limite do cartão". Mudam na hora com o que é feito no relógio; o que é feito no celular chega em até cerca de 1 hora, ou ao abrir o app. Relógio desconectado mostra "—".
- Lembretes das despesas fixas: os mesmos do celular (`src/lib/vencimentos.js`), às 9h do relógio. Alarme local; antes de avisar, busca a lista para não cobrar conta paga, e sem rede usa a guardada. Com o relógio avisando, a cópia das notificações do celular é desligada para não vir em dobro.
- "Paguei" no lembrete: cada conta tem o seu aviso, e o botão a marca como paga no mês do vencimento, como o ✓ do app. O toque fica guardado no relógio até o servidor confirmar; sem internet, vai quando ela voltar. Se a conta mudou no celular nesse meio-tempo, o relógio avisa que não marcou.
- Deslizando para o lado: compras do crédito à vista (nome, valor e excluir, com confirmação) e, depois, as parcelas em aberto.
- Compra sem forma de pagamento: o relógio mostra **Crédito** e **Débito/Pix**. Nada é lançado antes da resposta.
- Conexão única: o relógio mostra um código de 6 dígitos, digitado em DinPrev → Configurações → Relógio. Lá também se desconecta.
- Sem internet: a frase fica guardada e vai sozinha depois. Reenviar nunca duplica.
- Vale a regra do Pro e os créditos de IA de hoje (1 por frase interpretada).

## Fora
Gráficos, histórico, edição (só exclui compra do crédito à vista), Gemini (fase seguinte), notificações no relógio.

## Abordagens
1. **App nativo + lançamento no servidor (escolhida).** O relógio só manda texto; a função `relogio` interpreta e grava. O Gemini poderá usar o mesmo caminho.
2. App nativo que aplica a mudança nele mesmo: repetiria em Kotlin as regras do app.
3. Capacitor no relógio: Wear OS não tem WebView para apps.

## Decisões
- O relógio não recebe a sessão da conta, e sim um segredo próprio que só lança, desfaz lê os totais, as compras do crédito à vista e as parcelas, e exclui uma dessas compras. O banco guarda só o hash.
- O servidor importa `applyAiAction` e `applyRollover` de `src/`: uma regra só. O fechamento automático roda antes do lançamento, na data de Brasília.
- Gravação e registro do lançamento na mesma transação, conferindo o `rev` do perfil, como o `patch_profile`.
- O perfil (Duo) é o que estava ativo ao conectar.
- Voz pelo reconhecimento do próprio relógio (sem Whisper), dentro do nosso botão: a tela do sistema pedia para escolher o reconhecedor a cada uso.
- Mesmo pacote (`com.dinprev.app`) e mesma assinatura do app do celular; módulo `android/relogio`, Wear OS 3+.
