// Regras do lançamento pelo relógio, sem rede nem banco (testável no vitest).

import { applyAiAction } from '../../../src/lib/aiActions.js';
import { applyRollover, fmtPeriodo, resumoMes } from '../../../src/history.js';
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
      description:
        'Use quando não der para lançar (falta o valor), ou para responder uma pergunta cuja resposta já está pronta nos TOTAIS.',
      parameters: {
        type: 'object',
        properties: { texto: { type: 'string', description: 'Até 120 caracteres.' } },
        required: ['texto'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'somar_gastos',
      description:
        'Responde "quanto gastei com X": escolha as linhas dos GASTOS que são X. Quem soma é o app; não faça a conta.',
      parameters: {
        type: 'object',
        properties: {
          titulo: { type: 'string', description: 'O que foi somado, até 20 caracteres, sem o mês (ex: "Mercado").' },
          mes: {
            type: 'string',
            description:
              '"atual", salvo se a pessoa disser outro. Mês passado é o mês fechado mais recente: use o AAAA-MM dele. "todos" para vários meses.',
          },
          categoria: {
            type: 'string',
            description:
              'Id da categoria, só se perguntou por ela inteira (comida = alimentacao, transporte, saúde...). O app pega todas as linhas dela.',
          },
          linhas: {
            type: 'array',
            items: { type: 'integer' },
            description:
              'Para uma coisa ou loja: os números de TODAS as linhas do mês que servem, incluindo lojas desse tipo (mercado: Mercado, Atacadão, Carrefour...).',
          },
        },
        required: ['titulo', 'mes', 'linhas'],
      },
    },
  },
];

const MESES_FECHADOS = 3;

// Os números da pessoa, para o Mr. Din responder perguntas. Os gastos saem
// numerados: ele aponta as linhas e a soma é feita aqui, porque modelo erra conta.
export function consulta(perfil, hoje) {
  const data = applyRollover(migrateProfile(perfil).data, hoje);
  const c = compute(data);
  const cats = getCardCategories(data);
  const etiqueta = (id) => cats.find((x) => x.id === id)?.label;
  const linhas = [];
  const secao = (titulo, mes, itens) => {
    const texto = itens
      .filter((it) => it.valor > 0)
      .map((it) => {
        linhas.push({ nome: String(it.nome || '').trim() || 'Sem nome', valor: it.valor, mes, cat: it.cat });
        const l = linhas[linhas.length - 1];
        return `${linhas.length}. ${l.nome}: ${BRL(l.valor)} (${it.onde})`;
      });
    return texto.length ? [`${titulo}:`, ...texto] : [`${titulo}: nenhum`];
  };
  const simples = (lista, onde) => (lista || []).map((it) => ({
    nome: it.nome, cat: it.cat, valor: toNumber(it.valor), onde: [onde, etiqueta(it.cat)].filter(Boolean).join(', '),
  }));
  const gastos = secao('GASTOS DO MÊS ATUAL', 'atual', [
    ...simples(data.cartao, 'crédito à vista'),
    ...simples(data.debito, 'débito/Pix'),
    ...data.parcelamentos.map((it) => ({ it, p: computeParcela(it) })).filter(({ p }) => p.parc > 0 && !p.done)
      .map(({ it, p }) => ({ nome: it.nome, valor: p.mensal, onde: `parcela ${p.pagas + 1} de ${p.parc}, faltam ${BRL(p.falta)}` })),
    ...simples(data.assinaturas, 'assinatura'),
    ...data.despesas.map((it) => ({
      nome: it.nome, valor: toNumber(it.valor), onde: `despesa fixa${it.venc ? `, vence dia ${it.venc}` : ''}`,
    })),
    ...simples(data.doacoes, 'doação'),
  ]);

  const meses = (data.historico || []).slice(-MESES_FECHADOS).reverse().map((h) => resumoMes(h, cats));
  const totais = [
    'TOTAIS DO MÊS ATUAL:',
    `Total de gastos: ${BRL(c.gastos)}`,
    `Fatura do cartão: ${BRL(c.faturaCartao)}`,
    `Compras no crédito à vista: ${BRL(c.totCartao)}`,
    `Débito e Pix: ${BRL(c.totDebito)}`,
    `Parcelas do mês: ${BRL(c.parcelaMensal)}; saldo a pagar das parcelas: ${BRL(c.parcelaRestante)}`,
    `Assinaturas: ${BRL(c.totAss)}`,
    `Despesas fixas: ${BRL(c.totDesp)}`,
    `Renda: salário ${BRL(c.salario)}, renda extra ${BRL(c.totRendaExtra)}`,
    `Quer guardar no mês: ${BRL(c.guardar)}`,
    `Sobra, ou quanto ainda pode gastar: ${BRL(c.sobra)}`,
    c.limiteCartao > 0
      ? `Limite do cartão: ${BRL(c.limiteCartao)}, ocupado ${BRL(c.limiteUsado)}, livre ${BRL(c.limiteDisponivel)}`
      : 'Limite do cartão: a pessoa não informou',
    ...meses.map((m) => `Mês fechado ${m.label}: gastou ${BRL(m.gasto)}, fatura ${BRL(m.cartao)}, ganhou ${BRL(m.ganhos)}`),
  ];
  return {
    linhas,
    texto: [
      ...totais, '', ...gastos,
      ...meses.flatMap((m) => ['', ...secao(
        `GASTOS DE ${m.periodo} (${m.label}, mês fechado)`, m.periodo,
        m.grupos.flatMap((g) => g.itens.map((it) => ({
          nome: it.nome, cat: it.cat, valor: it.valor, onde: [g.label.toLowerCase(), it.catLabel].filter(Boolean).join(', '),
        }))),
      )]),
    ].join('\n'),
  };
}

const semAcento = (t) => String(t || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

// A pessoa falou como pagou? Trava contra o modelo chutar: errar a lista suja a
// fatura, e perguntar à toa custa um toque.
export const disseForma = (texto) =>
  /\b(credito|cartao|debito|pix|dinheiro|especie|a vista|na hora|transfer\w*|nubank|visa|master\w*)\b/.test(
    semAcento(texto),
  );

export function mensagens(texto, forma, data, regras, dados = '') {
  const cats = getCardCategories(data).map((c) => `${c.id}=${c.label}`).join(', ');
  const sistema = [
    'Você é o Mr. Din, do DinPrev, um app brasileiro de finanças pessoais, dentro de um relógio.',
    'A pessoa fala UMA frase, transcrita automaticamente: um gasto para lançar ou uma pergunta sobre o dinheiro dela.',
    'Responda SEMPRE chamando ferramenta. Vários gastos na frase: uma chamada para cada.',
    'Valores em reais: "quarenta e cinco e noventa" é 45.90. NUNCA invente um valor.',
    'Falta o valor de um lançamento: use responder. Falta a forma de pagamento de uma compra avulsa: use',
    'perguntar_forma_pagamento e não lance nada.',
    'PERGUNTA ("quanto gastei...", "quanto sobra...", "qual..."): nunca lance nada.',
    '- Quanto gastou com uma coisa, loja ou categoria: use somar_gastos. Nenhuma linha do mês serve? Mande linhas vazias.',
    '- A resposta está nos TOTAIS (sobra, fatura, limite, total do mês) ou numa linha só: use responder com o',
    '  número copiado de lá, numa frase que diga o que ele é (ex: "Sobram R$ 300,00 este mês."). Não faça contas. Se não está nos dados, diga que não sabe.',
    'Não dê conselho de investimento.',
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
  if (dados) sistema.push('', '# DADOS DA PESSOA (só para responder perguntas)', dados);
  return [
    { role: 'system', content: sistema.join('\n') },
    { role: 'user', content: texto },
  ];
}

// Resposta do modelo → { tipo: 'lancar', acoes } | { tipo: 'forma' } | { tipo: 'mensagem', texto }
// | { tipo: 'conta', ... } (a soma de `linhas`, vindas de `consulta`)
export function interpretar(message, texto, forma, linhas = []) {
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

  // Somar é pergunta: se o modelo juntou um lançamento, foi engano.
  const soma = chamadas.find((c) => c.nome === 'somar_gastos');
  if (soma) return somar(soma.args, linhas);

  const quisPerguntar = chamadas.some((c) => c.nome === 'perguntar_forma_pagamento');
  if (!forma && (quisPerguntar || (!falou && acoes.some((a) => AVULSAS.includes(a.nome))))) {
    return { tipo: 'forma' };
  }
  if (!acoes.length) {
    const fala = chamadas.find((c) => c.nome === 'responder')?.args.texto || message?.content;
    return { tipo: 'mensagem', texto: String(fala || NAO_ENTENDI).slice(0, 240) };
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

// O modelo escolhe as linhas; o resto é garantido aqui, para a mesma pergunta não
// mudar de resposta: só o mês pedido, tudo que tem o nome dito ("Mercado" pega
// "Supermercado") e a categoria só quando a pergunta é sobre ela.
function somar({ titulo, mes, categoria, linhas: escolhidas }, linhas) {
  const periodo = mes === 'todos' || linhas.some((l) => l.mes === mes) ? mes : 'atual';
  const quando = periodo === 'atual' ? '' : periodo === 'todos' ? ', todos os meses' : `, ${fmtPeriodo(periodo)}`;
  const nome = (String(titulo || '').trim().slice(0, 24) || 'Gastos') + quando;
  const doMes = linhas.map((l, i) => ({ ...l, n: i + 1 })).filter((l) => periodo === 'todos' || l.mes === periodo);
  const numeros = new Set(Array.isArray(escolhidas) ? escolhidas.map(Number) : []);
  const dito = semAcento(titulo).trim();
  const temNome = (l) => dito.length > 2 && semAcento(l.nome).includes(dito);
  const ehCategoria = categoria && (!doMes.some(temNome) || dito === semAcento(categoria));
  const itens = doMes.filter((l) => numeros.has(l.n) || temNome(l) || (ehCategoria && l.cat === categoria));
  if (!itens.length) return { tipo: 'mensagem', texto: `Não achei gasto com ${nome}${quando ? '' : ' neste mês'}.` };
  const valor = BRL(itens.reduce((s, it) => s + it.valor, 0));
  return {
    tipo: 'conta',
    titulo: nome,
    valor,
    itens: itens.map((it) => ({ nome: it.nome, valor: BRL(it.valor) })),
    // Para quem só sabe mostrar texto: a fila do relógio e as versões antigas.
    texto: `${nome}: ${valor}`,
  };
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

// Número estável para o aviso de uma conta (int32 positivo, como o Android pede).
function numero(texto) {
  let h = 0;
  for (const ch of texto) h = (Math.imul(h, 31) + ch.codePointAt(0)) | 0;
  return h & 0x7fffffff;
}

// Lembretes das despesas fixas: dia ('AAAA-MM-DD') em que o relógio avisa, às 9h dele.
// Um por conta, e não um por dia como no celular: cada aviso tem o seu "Paguei".
// `conta` volta igual no pedido `pagar`: as linhas do app não têm id.
function avisos(data, hoje) {
  if (data.pushVencimentos === false) return [];
  const manha = new Date(hoje.getFullYear(), hoje.getMonth(), hoje.getDate());
  const dois = (n) => String(n).padStart(2, '0');
  const vistas = {};
  return data.despesas.flatMap((d) => {
    const chave = JSON.stringify([d.nome, d.venc]);
    const n = (vistas[chave] = (vistas[chave] || 0) + 1); // duas contas iguais, dois avisos
    return buildVencimentoNotifications([d], manha).map(({ id, at, title, body }) => {
      // O final do id diz o tipo: 0 vence no próprio dia, 1 no dia seguinte.
      const vence = new Date(at.getFullYear(), at.getMonth(), at.getDate() + (id % 10));
      return {
        id: numero(`${id}|${chave}|${n}`),
        dia: `${at.getFullYear()}-${dois(at.getMonth() + 1)}-${dois(at.getDate())}`,
        titulo: title,
        texto: body,
        conta: { nome: d.nome, venc: d.venc, periodo: `${vence.getFullYear()}-${dois(vence.getMonth() + 1)}` },
      };
    });
  }).sort((a, b) => (a.dia < b.dia ? -1 : a.dia > b.dia ? 1 : 0));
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

// Marca uma despesa fixa como paga no mês do vencimento, como o ✓ do app. O valor
// pode ter mudado desde o aviso; nome e dia dizem qual é. null = não está mais lá.
export function pagarConta(perfil, conta, hoje) {
  const antes = migrateProfile(perfil).data;
  const data = applyRollover(antes, hoje);
  const { nome, venc, periodo } = conta || {};
  if (!/^\d{4}-\d{2}$/.test(periodo || '')) return null;
  const iguais = data.despesas.filter((d) => d.nome === nome && d.venc === venc);
  if (!iguais.length) return null;
  // Já paga, no celular ou num mês à frente: nada a mudar, e não é erro.
  const alvo = iguais.find((d) => !(d.pago >= periodo));
  const despesas = data.despesas.map((d) => (d === alvo ? { ...d, pago: periodo } : d));
  return { patch: diferenca(antes, { ...data, ...(alvo && { despesas }) }), itens: [], resposta: { tipo: 'pago' } };
}

// "Hoje" em Brasília como Date local: o servidor roda em UTC e, à noite, já
// estaria no dia seguinte.
export function hojeBrasilia(agora = new Date()) {
  const [y, m, d] = agora.toLocaleDateString('en-CA', { timeZone: 'America/Sao_Paulo' }).split('-').map(Number);
  return new Date(y, m - 1, d);
}
