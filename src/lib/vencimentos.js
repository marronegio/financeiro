// Quais lembretes de vencimento existem e o que dizem. Sem Capacitor: o celular
// (despesaNotifications.js) e a função `relogio` usam a mesma regra e o mesmo texto.

import { BRL, toNumber } from '../money.js';

const MS_DIA = 86400000;
const HORA_AVISO = 9; // notificações disparam às 9h locais

const periodKey = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
const lastDay = (y, m) => new Date(y, m + 1, 0).getDate();
const atMidnight = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate());

// Junta nomes em prosa: "Aluguel", "Aluguel e Luz", "Aluguel, Luz e Internet".
const listaNomes = (nomes) =>
  nomes.length === 1
    ? nomes[0]
    : `${nomes.slice(0, -1).join(', ')} e ${nomes[nomes.length - 1]}`;

// Id determinístico por (dia do disparo, tipo): AAMMDD*10 + tipo. Cabe em int32
// e é estável — reagendar a mesma ocorrência substitui em vez de duplicar.
const notifId = (at, kind) =>
  (at.getFullYear() % 100) * 100000 +
  (at.getMonth() + 1) * 1000 +
  at.getDate() * 10 +
  (kind === 'hoje' ? 0 : 1);

// Monta a lista de notificações a agendar (função pura, testável).
// Para cada despesa com dia de vencimento, nos próximos `mesesHorizonte` meses:
//   - "vence amanhã" às 9h do dia anterior (D-1)
//   - "vence hoje" às 9h do próprio dia (D-0)
// Ocorrências no passado ou do ciclo já marcado como pago ficam de fora.
// Avisos que caem no mesmo dia e tipo são agrupados numa notificação só.
export function buildVencimentoNotifications(despesas, now = new Date(), mesesHorizonte = 2) {
  const hoje = atMidnight(now);
  const porDisparo = new Map(); // `${timestamp}|${kind}` → { at, kind, itens: [] }

  (despesas || []).forEach((d) => {
    const v = parseInt(d.venc, 10);
    if (!v || v < 1 || v > 31) return;

    for (let off = 0; off <= mesesHorizonte; off++) {
      const y = hoje.getFullYear();
      const m = hoje.getMonth() + off;
      const due = new Date(y, m, Math.min(v, lastDay(y, m)));
      if (due < hoje) continue; // vencimento deste mês já passou
      if (d.pago === periodKey(due)) continue; // ciclo já quitado

      const nome = (d.nome || '').trim() || 'Despesa sem nome';
      const valor = toNumber(d.valor);

      for (const [kind, diasAntes] of [['amanha', 1], ['hoje', 0]]) {
        const at = new Date(due.getTime() - diasAntes * MS_DIA);
        at.setHours(HORA_AVISO, 0, 0, 0);
        if (at <= now) continue; // horário do aviso já passou

        const key = `${at.getTime()}|${kind}`;
        if (!porDisparo.has(key)) porDisparo.set(key, { at, kind, itens: [] });
        porDisparo.get(key).itens.push({ nome, valor });
      }
    }
  });

  return [...porDisparo.values()]
    .sort((a, b) => a.at - b.at)
    .map(({ at, kind, itens }) => {
      const quando = kind === 'hoje' ? 'hoje' : 'amanhã';
      const nomes = itens.map((i) => i.nome);
      const total = itens.reduce((s, i) => s + i.valor, 0);
      const valorTxt = total > 0 ? ` — ${BRL(total)}` : '';
      return {
        id: notifId(at, kind),
        at,
        title: itens.length === 1 ? `Conta vence ${quando}` : `${itens.length} contas vencem ${quando}`,
        body:
          itens.length === 1
            ? `${nomes[0]} vence ${quando}${valorTxt}.`
            : `${listaNomes(nomes)} vencem ${quando}${valorTxt}.`,
      };
    });
}
