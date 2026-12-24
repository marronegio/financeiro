// Regras do lançamento pelo relógio, sem rede nem banco (testável no vitest).

import { applyAiAction } from '../../../src/lib/aiActions.js';
import { applyRollover } from '../../../src/history.js';
import { migrateProfile, getCardCategories } from '../../../src/state.js';
import { BRL, compute, computeParcela, toNumber } from '../../../src/money.js';
import { buildVencimentoNotifications } from '../../../src/lib/vencimentos.js';

// ferramenta → lista do estado e como dizer isso na telinha.
const DESTINOS = {
  adicionar_compra_cartao: ['cartao', 'Crédito'],
  adicionar_gasto_debito: ['debito', 'Débito/Pix'],
  adicionar_despesa_fixa: ['despesas', 'Despesa fixa'],
  adicionar_assinatura: ['assinaturas', 'Assinatura'],
  adicionar_renda_extra: ['rendaExtra', 'Renda extra'],
  adicionar_doacao: ['doacoes', 'Doação'],
  adicionar_parcelamento: ['parcelamentos', 'Parcelado'],
  adicionar_meta: ['metas', 'Meta'],
};
const AVULSAS = ['adicionar_compra_cartao', 'adicionar_gasto_debito'];
const NAO_ENTENDI = 'Não entendi. Tente algo como "45 reais de mercado no débito".';

export const FERRAMENTAS_RELOGIO = [
  {
    type: 'function',
    function: {
      name: 'perguntar_forma_pagamento',
      description:
        'Use quando houver compra avulsa sem a forma de pagamento. O relógio mostra os botões Crédito e Débito/Pix.',
      parameters: { type: 'object', properties: {} },
    },
  },
  {
    type: 'function',
    function: {
      name: 'responder',
      description: 'Use quando não der para lançar: falta o valor, ou não é um lançamento.',
      parameters: {
        type: 'object',
        properties: { texto: { type: 'string', description: 'Até 90 caracteres.' } },
        required: ['texto'],
      },
    },
  },
];

const semAcento = (t) => String(t || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

// A pessoa falou como pagou? Trava contra o modelo chutar: errar a lista suja a
// fatura, e perguntar à toa custa um toque.
export const disseForma = (texto) =>
  /\b(credito|cartao|debito|pix|dinheiro|especie|a vista|na hora|transfer\w*|nubank|visa|master\w*)\b/.test(
    semAcento(texto),
  );

export function mensagens(texto, forma, data, regras) {
  const cats = getCardCategories(data).map((c) => `${c.id}=${c.label}`).join(', ');
  const sistema = [
    'Você é o Mr. Din, do DinPrev, um app brasileiro de finanças pessoais, dentro de um relógio.',
    'A pessoa fala UMA frase, transcrita automaticamente, e você chama ferramentas para lançar.',
    'Responda SEMPRE chamando ferramenta. Vários gastos na frase: uma chamada para cada.',
    'Valores em reais: "quarenta e cinco e noventa" é 45.90. NUNCA invente um valor.',
    'Falta o valor, a frase não é um lançamento ou é uma pergunta: use responder. Aqui você só lança;',
    'consultas ficam no app do celular. Falta a forma de pagamento de uma compra avulsa: use',
    'perguntar_forma_pagamento e não lance nada.',
    'O nome é curto e com inicial maiúscula (ex: "Mercado").',
    '',
    ...regras,
    '',
    `Categorias das compras avulsas (id=rótulo): ${cats}. Preencha sempre categoria com o id mais provável (mercado é alimentação).`,
  ];
  if (forma) {
    const nome = forma === 'credito' ? 'crédito' : 'débito/Pix';
    sistema.push('', `A pessoa já respondeu: as compras sem forma de pagamento dita foram no ${nome}. Não pergunte.`);
  }
  return [
    { role: 'system', content: sistema.join('\n') },
    { role: 'user', content: texto },
  ];
}

// Resposta do modelo → { tipo: 'lancar', acoes } | { tipo: 'forma' } | { tipo: 'mensagem', texto }
export function interpretar(message, texto, forma) {
  const chamadas = (message?.tool_calls || []).map((c) => {
    let args = {};
    try {
      args = JSON.parse(c.function.arguments || '{}') || {};
    } catch {
      /* argumentos inválidos: cai na checagem de valor */
    }
    return { nome: c.function.name, args };
  });
  const acoes = chamadas.filter((c) => DESTINOS[c.nome]);
  const falou = disseForma(texto);

  const quisPerguntar = chamadas.some((c) => c.nome === 'perguntar_forma_pagamento');
  if (!forma && (quisPerguntar || (!falou && acoes.some((a) => AVULSAS.includes(a.nome))))) {
    return { tipo: 'forma' };
  }
  if (!acoes.length) {
    const fala = chamadas.find((c) => c.nome === 'responder')?.args.texto || message?.content;
    return { tipo: 'mensagem', texto: String(fala || NAO_ENTENDI).slice(0, 200) };
  }
  const semValor = acoes.some(({ args }) => !(Number(args.valor ?? args.total) >= 0.01));
  if (semValor) return { tipo: 'mensagem', texto: 'Não peguei o valor. Fale de novo com o valor.' };

  // Respondeu no botão e a frase não dizia nada: o botão manda, não o modelo.
  if (forma && !falou) {
    const certa = forma === 'credito' ? AVULSAS[0] : AVULSAS[1];
    for (const a of acoes) if (AVULSAS.includes(a.nome)) a.nome = certa;
  }
  return { tipo: 'lancar', acoes };
}

// Só as chaves que mudaram, para o patch por campo.
function diferenca(antes, depois) {
  const patch = {};
  for (const k of Object.keys(depois)) if (depois[k] !== antes[k]) patch[k] = depois[k];
  return patch;
}

export function aplicar(perfil, acoes, hoje) {
  const antes = migrateProfile(perfil).data;
  // Mês vencido fecha antes, como o app faz ao abrir; senão o gasto novo
  // entraria no mês que acabou.
  let data = applyRollover(antes, hoje);
  const itens = [];
  const linhas = [];
  for (const { nome, args } of acoes) {
    const [lista, onde] = DESTINOS[nome];
    data = applyAiAction(data, nome, args);
    const item = data[lista][data[lista].length - 1];
    itens.push({ lista, item });
    linhas.push({ nome: item.nome || onde, valor: BRL(toNumber(item.valor ?? item.total)), onde });
  }
  return { patch: diferenca(antes, data), itens, resposta: { tipo: 'lancado', itens: linhas } };
}

// A fatura repartida para o arco do cartão. `fracao` é sobre o limite; as parcelas
// futuras não estão na fatura, mas já ocupam o limite, como no "Limite disponível"
// do app. Sem limite informado, o arco mostra só a divisão da fatura.
function partesDoCartao(c) {
  const futuras = c.parcelaRestanteCartao - c.parcelaMensalCartao;
  const partes = [
    ['vista', 'À vista', c.totCartao],
    ['parcelas', 'Parcelas', c.parcelaMensalCartao],
    ['assinaturas', 'Assinaturas', c.totAss],
    ['futuras', 'Parcelas futuras', futuras],
  ];
  const temLimite = c.limiteCartao > 0;
  // Os abates encolhem o arco inteiro por igual: não são de uma parte só.
  const bruto = partes.reduce((s, [id, , v]) => s + (temLimite || id !== 'futuras' ? v : 0), 0);
  const usado = temLimite ? Math.max(0, c.limiteUsado) : bruto;
  const base = Math.max(c.limiteCartao, usado);
  const fracao = (id, v) =>
    bruto > 0 && base > 0 && (temLimite || id !== 'futuras') ? (v / bruto) * (usado / base) : 0;
  return partes
    .map(([id, nome, v]) => ({ id, nome, valor: BRL(v), fracao: fracao(id, v) }))
    .concat(c.totAbates > 0 ? [{ id: 'abates', nome: 'Abates', valor: BRL(-c.totAbates), fracao: 0 }] : []);
}

// Lembretes das despesas fixas: dia ('AAAA-MM-DD') em que o relógio avisa, às 9h dele.
function avisos(data, hoje) {
  if (data.pushVencimentos === false) return [];
  const manha = new Date(hoje.getFullYear(), hoje.getMonth(), hoje.getDate());
  const dois = (n) => String(n).padStart(2, '0');
  return buildVencimentoNotifications(data.despesas, manha).map(({ id, at, title, body }) => ({
    id, dia: `${at.getFullYear()}-${dois(at.getMonth() + 1)}-${dois(at.getDate())}`, titulo: title, texto: body,
  }));
}

// O que o relógio mostra: os dois números da tela inicial, pela mesma conta do
// Resumo do app, e as listas das telas ao lado, da mais nova para a mais antiga.
// O mês vencido entra fechado, como o app mostraria, mas nada é gravado aqui.
export function resumir(perfil, hoje) {
  const data = applyRollover(migrateProfile(perfil).data, hoje);
  const c = compute(data);
  const nome = (it) => String(it.nome || '').trim() || 'Sem nome';
  const renda = c.salario + c.rendaExtraNoPlano;
  return {
    cartao: BRL(c.faturaCartao),
    sobra: BRL(c.sobra),
    negativa: c.sobra < 0,
    sobraFracao: renda > 0 ? Math.min(1, Math.max(0, c.sobra / renda)) : 0,
    partes: partesDoCartao(c),
    limitePct: c.limiteCartao > 0 ? Math.max(0, Math.round((c.limiteUsado / c.limiteCartao) * 100)) : null,
    limiteLivre: c.limiteCartao > 0 ? BRL(c.limiteDisponivel) : null,
    avisos: avisos(data, hoje),
    totalCompras: BRL(c.totCartao),
    // `item` volta igual no pedido de exclusão: as linhas do app não têm id.
    compras: data.cartao
      .filter((it) => toNumber(it.valor) > 0 || String(it.nome || '').trim())
      .map((it) => ({ nome: nome(it), valor: BRL(toNumber(it.valor)), item: it }))
      .reverse(),
    totalParcelas: BRL(c.parcelaMensal),
    parcelas: data.parcelamentos
      .map((it) => ({ it, p: computeParcela(it) }))
      .filter(({ p }) => p.parc > 0 && !p.done)
      .map(({ it, p }) => ({ nome: nome(it), valor: BRL(p.mensal), parcela: `${p.pagas + 1} de ${p.parc}`, pct: p.pct }))
      .reverse(),
  };
}

const canonico = (o) => JSON.stringify(Object.entries(o || {}).sort(([a], [b]) => (a < b ? -1 : 1)));

// Tira os itens de um lançamento. null = algum já foi mudado ou apagado no app;
// aí não mexe em nada, porque não dá para saber qual linha é a certa.
export function desfazer(perfil, itens) {
  const antes = migrateProfile(perfil).data;
  let data = antes;
  for (const { lista, item } of itens) {
    const atual = data[lista] || [];
    const i = atual.map(canonico).lastIndexOf(canonico(item));
    if (i < 0) return null;
    data = { ...data, [lista]: atual.filter((_, j) => j !== i) };
  }
  return diferenca(antes, data);
}

// Tira uma compra do crédito à vista. null = ela não está mais lá do jeito que o
// relógio mostrou. Duas compras idênticas são intercambiáveis: sai só uma.
export function excluirCompra(perfil, item, hoje) {
  const antes = migrateProfile(perfil).data;
  const data = applyRollover(antes, hoje);
  const i = data.cartao.map(canonico).lastIndexOf(canonico(item));
  if (i < 0) return null;
  const resto = data.cartao.filter((_, j) => j !== i);
  const cartao = resto.length ? resto : [{ nome: '', valor: '', cat: '' }];
  // Sem `itens`: a exclusão não entra no "desfazer" dos lançamentos.
  return { patch: diferenca(antes, { ...data, cartao }), itens: [], resposta: { tipo: 'excluido', item } };
}

// "Hoje" em Brasília como Date local: o servidor roda em UTC e, à noite, já
// estaria no dia seguinte.
export function hojeBrasilia(agora = new Date()) {
  const [y, m, d] = agora.toLocaleDateString('en-CA', { timeZone: 'America/Sao_Paulo' }).split('-').map(Number);
  return new Date(y, m - 1, d);
}
