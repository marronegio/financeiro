# Mr. Din no relógio (Wear OS)

**Para quê:** lançar um gasto falando no pulso, sem pegar o celular. Aprovado em 2026-12-24.

## O que faz
- Toca no atalho (tile) ou abre o app, fala, e vê o que foi lançado, com **Desfazer**.
- Visual: as peças do tema escuro do app (marinho, cartões com borda fina, títulos e valores em IBM Plex Mono, sobra em verde, crédito em laranja, × para excluir), reunidas em `Pecas.kt` e `Tema.kt`. Mudou em `src/styles.css`, muda lá.
- Tela inicial: o cartão "Resultado do mês" do app, com a sobra em destaque e a fatura do cartão embaixo, e o botão do Mr. Din, pequeno, no centro.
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
