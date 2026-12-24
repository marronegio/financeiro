# Mr. Din no relógio: plano de implementação

**Goal:** lançar gastos por voz no Galaxy Watch.
**Spec:** `docs/superpowers/specs/2026-12-24-relogio-mr-din-design.md`
**Tech Stack:** Supabase (Postgres, Edge Functions), React, Kotlin + Compose for Wear OS.

## Review Focus
- Reenvio da mesma frase não duplica nem gasta outro crédito.
- Compra sem forma de pagamento pergunta, mesmo que o modelo chute.
- Edição no celular entre ler e gravar não se perde (`rev`).
- Fechamento automático vencido roda antes do lançamento.
- Desfazer item já editado ou apagado avisa, sem remover outro.

## Tarefas
- [x] 1. `supabase/functions/relogio/logica.js` + testes: `mensagens`, `interpretar`, `aplicar`, `desfazer`.
- [x] 2. Migration `20261224000000_relogio.sql`: tabelas e RPCs só para `service_role`.
- [x] 3. `_shared/mrDin.ts` (ferramentas e regras tiradas do `ai-assistant`, sem mudar o texto), `consumeAiCreditFor`, função `relogio`.
- [x] 4. `RelogioCard` em Configurações.
- [x] 5. Módulo `android/relogio`: conectar, falar, resultado, fila offline, tile.
- [x] 6. Publicar função e banco, testar no emulador de ponta a ponta, publicar site, gerar pacotes.
