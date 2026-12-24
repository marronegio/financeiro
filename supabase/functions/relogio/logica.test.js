import { describe, it, expect } from 'vitest';
import { aplicar, consulta, desfazer, disseForma, excluirCompra, hojeBrasilia, interpretar, mensagens, pagarConta, resumir } from './logica.js';
import { createDefaultState } from '../../../src/state.js';

const msg = (...calls) => ({
  tool_calls: calls.map(([name, args = {}]) => ({ function: { name, arguments: JSON.stringify(args) } })),
});
const perfil = (extra) => ({ name: 'Você', rev: 3, data: { ...createDefaultState(), ...extra } });
const hoje = new Date(2026, 11, 24);
const mercado = { nome: 'Mercado', valor: 45, categoria: 'alimentacao' };

describe('interpretar', () => {
  it('lança quando a forma foi dita', () => {
    const r = interpretar(msg(['adicionar_gasto_debito', mercado]), '45 de mercado no débito');
    expect(r).toEqual({ tipo: 'lancar', acoes: [{ nome: 'adicionar_gasto_debito', args: mercado }] });
  });
  it('pergunta a forma mesmo quando o modelo chuta', () => {
    expect(interpretar(msg(['adicionar_compra_cartao', mercado]), '45 de mercado').tipo).toBe('forma');
  });
  it('não lança metade: se falta a forma de um, pergunta', () => {
    const m = msg(['adicionar_gasto_debito', mercado], ['perguntar_forma_pagamento']);
    expect(interpretar(m, '45 mercado no pix e 20 de uber').tipo).toBe('forma');
  });
  it('o botão manda na lista', () => {
    const r = interpretar(msg(['adicionar_compra_cartao', mercado]), '45 de mercado', 'debito');
    expect(r.acoes[0].nome).toBe('adicionar_gasto_debito');
  });
  it('o botão não atropela a forma dita na frase', () => {
    const m = msg(['adicionar_gasto_debito', mercado], ['adicionar_compra_cartao', { nome: 'Uber', valor: 20 }]);
    const r = interpretar(m, '45 mercado no pix e 20 de uber', 'credito');
    expect(r.acoes.map((a) => a.nome)).toEqual(['adicionar_gasto_debito', 'adicionar_compra_cartao']);
  });
  it('assinatura não pergunta forma', () => {
    expect(interpretar(msg(['adicionar_assinatura', { nome: 'Netflix', valor: 39.9 }]), 'netflix 39,90').tipo).toBe('lancar');
  });
  it('sem valor válido não lança', () => {
    for (const valor of [0, -5, 'abc', undefined]) {
      expect(interpretar(msg(['adicionar_gasto_debito', { nome: 'X', valor }]), 'x no pix').tipo).toBe('mensagem');
    }
  });
  it('resposta vazia ou só texto vira mensagem', () => {
    expect(interpretar({}, 'oi').texto).toMatch(/Não entendi/);
    expect(interpretar(msg(['responder', { texto: 'Quanto foi?' }]), 'mercado').texto).toBe('Quanto foi?');
  });
});

describe('perguntas', () => {
  const p = perfil({
    salario: '3.000,00',
    cartao: [{ nome: 'Mercado', valor: '100,10', cat: 'alimentacao' }, { nome: '', valor: '' }],
    debito: [{ nome: 'Mercado', valor: '50,20', cat: 'alimentacao' }, { nome: 'Uber', valor: '20,00', cat: 'transporte' }],
    historico: [{
      periodo: '2026-11', gasto: 90, detalhes: { cartao: [{ nome: 'Mercado', valor: 90, cat: 'alimentacao' }] },
    }],
  });
  const { linhas, texto } = consulta(p, hoje);

  it('numera os gastos na mesma ordem do texto, com os meses fechados depois', () => {
    expect(linhas.map((l) => l.nome)).toEqual(['Mercado', 'Mercado', 'Uber', 'Mercado']);
    expect(texto).toMatch(/1\. Mercado: R\$\s100,10 \(crédito à vista/);
    expect(texto).toMatch(/4\. Mercado: R\$\s90,00/);
    expect(texto).toMatch(/GASTOS DE 2026-11/);
  });
  it('soma as linhas escolhidas, sem repetir nem aceitar linha inventada', () => {
    const r = interpretar(msg(['somar_gastos', { titulo: 'Mercado', mes: 'atual', linhas: [1, 2, 2, 99] }]), 'quanto gastei com mercado', undefined, linhas);
    expect(r).toMatchObject({ tipo: 'conta', titulo: 'Mercado' });
    expect(r.valor).toMatch(/150,30/);
    expect(r.itens).toHaveLength(2);
    expect(r.texto).toMatch(/Mercado: .*150,30/);
  });
  it('não mistura meses, mesmo se o modelo misturar', () => {
    const pede = (mes) => interpretar(msg(['somar_gastos', { titulo: 'Mercado', mes, linhas: [1, 2, 4] }]), 'x', undefined, linhas);
    expect(pede('atual').valor).toMatch(/150,30/);
    expect(pede('2026-11').valor).toMatch(/90,00/);
    expect(pede('2026-11').titulo).toMatch(/^Mercado, nov.*2026$/);
    expect(pede('todos').valor).toMatch(/240,30/);
  });
  it('categoria inteira não depende das linhas escolhidas', () => {
    const r = interpretar(msg(['somar_gastos', { titulo: 'Comida', mes: 'atual', categoria: 'alimentacao', linhas: [1] }]), 'x', undefined, linhas);
    expect(r.valor).toMatch(/150,30/);
  });
  it('"mercado" não vira a categoria inteira, e acha o nome que o modelo pulou', () => {
    const t = consulta(perfil({ cartao: [
      { nome: 'Supermercado Dia', valor: '10,00', cat: 'alimentacao' }, { nome: 'Padaria', valor: '5,00', cat: 'alimentacao' },
    ] }), hoje).linhas;
    const r = interpretar(msg(['somar_gastos', { titulo: 'Mercado', mes: 'atual', categoria: 'alimentacao', linhas: [] }]), 'x', undefined, t);
    expect(r.itens.map((i) => i.nome)).toEqual(['Supermercado Dia']);
  });
  it('sem linha nenhuma diz que não achou; pergunta nunca lança', () => {
    expect(interpretar(msg(['somar_gastos', { titulo: 'Cinema', linhas: [] }]), 'x', undefined, linhas).texto).toMatch(/Não achei.*Cinema/);
    const junto = msg(['adicionar_gasto_debito', mercado], ['somar_gastos', { titulo: 'Uber', linhas: [3] }]);
    expect(interpretar(junto, 'quanto gastei de uber no pix', undefined, linhas).tipo).toBe('conta');
  });
});

it('reconhece formas de pagamento com e sem acento', () => {
  for (const t of ['no Crédito', 'no debito', 'paguei no PIX', 'à vista']) expect(disseForma(t)).toBe(true);
  for (const t of ['45 de mercado', 'pixel novo 3000']) expect(disseForma(t)).toBe(false);
});

describe('aplicar e desfazer', () => {
  const acoes = [{ nome: 'adicionar_gasto_debito', args: mercado }];

  it('grava só a lista que mudou, no formato do app', () => {
    const r = aplicar(perfil(), acoes, hoje);
    expect(Object.keys(r.patch)).toEqual(['debito']);
    expect(r.patch.debito.at(-1)).toEqual({ nome: 'Mercado', valor: '45,00', cat: 'alimentacao' });
    expect(r.resposta.itens[0]).toMatchObject({ nome: 'Mercado', onde: 'Débito/Pix' });
    expect(r.resposta.itens[0].valor).toMatch(/45,00/);
  });
  it('fecha o mês vencido antes de lançar', () => {
    const p = perfil({
      fechamentoDia: '20', fechamentoAuto: true, ultimoFechamento: '2026-11',
      debito: [{ nome: 'Velho', valor: '10,00', cat: '' }],
    });
    const { patch } = aplicar(p, acoes, hoje);
    expect(patch.historico).toHaveLength(1);
    expect(patch.historico[0].totais.comprasDebito).toBe(10);
    expect(patch.debito.map((d) => d.nome)).toEqual(['', 'Mercado']);
  });
  it('desfaz só o item lançado, mesmo com chaves em outra ordem (jsonb)', () => {
    const r = aplicar(perfil({ debito: [{ nome: 'Uber', valor: '20,00', cat: '' }] }), acoes, hoje);
    const p = perfil({ debito: [{ cat: 'alimentacao', nome: 'Mercado', valor: '45,00' }, r.patch.debito[0]] });
    expect(desfazer(p, r.itens)).toEqual({ debito: [{ nome: 'Uber', valor: '20,00', cat: '' }] });
  });
  it('não desfaz o que já foi editado', () => {
    const r = aplicar(perfil(), acoes, hoje);
    expect(desfazer(perfil({ debito: [{ nome: 'Mercado', valor: '50,00', cat: '' }] }), r.itens)).toBe(null);
  });
});

describe('resumir', () => {
  const dados = {
    salario: '1.000,00',
    cartao: [{ nome: 'Mercado', valor: '300,00', cat: '' }],
    assinaturas: [{ nome: 'Netflix', valor: '40,00' }],
    debito: [{ nome: 'Pão', valor: '10,00', cat: '' }],
  };
  it('mostra a fatura e a sobra do Resumo do app', () => {
    const r = resumir(perfil(dados), hoje);
    expect(r.cartao).toMatch(/340,00/);
    expect(r.sobra).toMatch(/650,00/);
    expect(r.negativa).toBe(false);
  });
  it('avisa quando a sobra está negativa', () => {
    expect(resumir(perfil({ ...dados, salario: '100,00' }), hoje).negativa).toBe(true);
  });
  it('mês vencido aparece já fechado', () => {
    const p = perfil({ ...dados, fechamentoDia: '20', fechamentoAuto: true, ultimoFechamento: '2026-11' });
    expect(resumir(p, hoje).cartao).toMatch(/ 40,00|\u00a040,00/);
  });
});

describe('arco do cartão', () => {
  const tudo = {
    cartao: [{ nome: 'A', valor: '100,00' }], assinaturas: [{ nome: 'B', valor: '50,00' }],
    parcelamentos: [{ nome: 'C', total: '400,00', parcelas: '4', pagas: '1' }],
  };
  const fr = (r) => Object.fromEntries(r.partes.map((p) => [p.id, +p.fracao.toFixed(3)]));

  it('reparte sobre o limite, contando as parcelas futuras', () => {
    const r = resumir(perfil({ ...tudo, limiteCartao: '1.000,00' }), hoje);
    expect(fr(r)).toEqual({ vista: 0.1, parcelas: 0.1, assinaturas: 0.05, futuras: 0.2 });
    expect(r.limitePct).toBe(45);
    expect(r.limiteLivre).toMatch(/550,00/);
  });
  it('limite estourado enche o arco, sem passar dele', () => {
    const r = resumir(perfil({ ...tudo, limiteCartao: '300,00' }), hoje);
    expect(r.partes.reduce((s, p) => s + p.fracao, 0)).toBeCloseTo(1);
    expect(r.limitePct).toBe(150);
  });
  it('sem limite mostra só a divisão da fatura', () => {
    const r = resumir(perfil({ ...tudo, limiteCartao: '' }), hoje);
    expect(fr(r)).toEqual({ vista: 0.4, parcelas: 0.4, assinaturas: 0.2, futuras: 0 });
    expect(r.limitePct).toBe(null);
  });
  it('abate diminui o total ocupado; cartão vazio não quebra', () => {
    const r = resumir(perfil({ ...tudo, limiteCartao: '1.000,00', abates: [{ nome: 'E', valor: '50,00' }] }), hoje);
    expect(r.partes.reduce((s, p) => s + p.fracao, 0)).toBeCloseTo(0.4);
    expect(r.partes.at(-1).id).toBe('abates');
    expect(resumir(perfil({}), hoje).partes.every((p) => p.fracao === 0)).toBe(true);
  });
});

describe('lembretes das despesas fixas', () => {
  const dia = new Date(2026, 11, 24, 15, 30);
  const luz = { nome: 'Luz', valor: '120,00', venc: '25' };
  it('avisa na véspera e no dia, mesmo se já passou das 9h', () => {
    const a = resumir(perfil({ despesas: [luz] }), dia).avisos;
    expect(a.slice(0, 2).map((x) => x.dia)).toEqual(['2026-12-24', '2026-12-25']);
    expect(a[0].titulo).toBe('Conta vence amanhã');
    expect(a[0].texto).toMatch(/Luz vence amanhã.*120,00/);
  });
  it('conta paga não avisa neste mês, e o desligado não avisa nunca', () => {
    expect(resumir(perfil({ despesas: [{ ...luz, pago: '2026-12' }] }), dia).avisos[0].dia).toBe('2027-01-24');
    expect(resumir(perfil({ despesas: [luz], pushVencimentos: false }), dia).avisos).toEqual([]);
  });
  it('um aviso por conta, com ids próprios que não mudam com o valor', () => {
    const net = { nome: 'Internet', valor: '99,90', venc: '25' };
    const a = resumir(perfil({ despesas: [luz, net, net] }), dia).avisos;
    expect(a.slice(0, 3).map((x) => x.conta.nome)).toEqual(['Luz', 'Internet', 'Internet']);
    expect(new Set(a.map((x) => x.id)).size).toBe(a.length);
    expect(a.every((x) => x.id > 0 && x.id < 2 ** 31)).toBe(true);
    expect(resumir(perfil({ despesas: [{ ...luz, valor: '1,00' }] }), dia).avisos[0].id).toBe(a[0].id);
  });
  it('o aviso da véspera leva o mês do vencimento', () => {
    const a = resumir(perfil({ despesas: [{ ...luz, venc: '1' }] }), new Date(2026, 11, 31)).avisos;
    expect(a[0]).toMatchObject({ dia: '2026-12-31', conta: { nome: 'Luz', venc: '1', periodo: '2027-01' } });
  });
});

describe('pagarConta', () => {
  const luz = { nome: 'Luz', valor: '120,00', venc: '25' };
  const conta = { nome: 'Luz', venc: '25', periodo: '2026-12' };
  it('marca como o app e o lembrete some', () => {
    const p = perfil({ despesas: [{ nome: 'Aluguel', valor: '1,00', venc: '5' }, { ...luz, valor: '130,00' }] });
    const { patch, resposta } = pagarConta(p, conta, hoje);
    expect(resposta).toEqual({ tipo: 'pago' });
    expect(Object.keys(patch)).toEqual(['despesas']);
    expect(patch.despesas.map((d) => d.pago || '')).toEqual(['', '2026-12']);
    const depois = resumir(perfil({ ...p.data, ...patch }), hoje).avisos;
    expect(depois.some((a) => a.conta.nome === 'Luz' && a.conta.periodo === '2026-12')).toBe(false);
  });
  it('já paga não muda nada nem volta para um mês anterior', () => {
    for (const pago of ['2026-12', '2027-01'])
      expect(pagarConta(perfil({ despesas: [{ ...luz, pago }] }), conta, hoje)).toMatchObject({ patch: {}, resposta: { tipo: 'pago' } });
  });
  it('de duas iguais, marca uma por vez', () => {
    const { patch } = pagarConta(perfil({ despesas: [{ ...luz, pago: '2026-12' }, luz] }), conta, hoje);
    expect(patch.despesas[1].pago).toBe('2026-12');
  });
  it('conta que mudou ou pedido estranho não mexe em nada', () => {
    const p = perfil({ despesas: [luz] });
    for (const c of [{ ...conta, venc: '26' }, { ...conta, periodo: 'x' }, undefined]) expect(pagarConta(p, c, hoje)).toBe(null);
  });
});

describe('telas ao lado', () => {
  const uber = { nome: 'Uber', valor: '20,00', cat: 'transporte' };
  const vazia = { nome: '', valor: '', cat: '' };
  const parc = (nome, pagas) => ({ nome, total: '1.200,00', parcelas: '12', pagas });

  it('lista compras da mais nova para a mais antiga, sem a linha vazia', () => {
    const r = resumir(perfil({ cartao: [uber, { nome: 'Pão', valor: '5,00', cat: '' }, vazia] }), hoje);
    expect(r.compras.map((c) => c.nome)).toEqual(['Pão', 'Uber']);
    expect(r.compras[1].valor).toMatch(/20,00/);
    expect(r.compras[1].item).toEqual(uber);
    expect(r.totalCompras).toMatch(/25,00/);
  });
  it('lista só parcelas em aberto, com o valor do mês e a parcela atual', () => {
    const r = resumir(perfil({ parcelamentos: [parc('Sofá', '4'), parc('TV', '12')] }), hoje);
    expect(r.parcelas).toHaveLength(1);
    expect(r.parcelas[0]).toMatchObject({ nome: 'Sofá', parcela: '5 de 12', pct: 33 });
    expect(r.parcelas[0].valor).toMatch(/100,00/);
  });
  it('exclui uma só entre duas iguais, com chaves em outra ordem', () => {
    const r = excluirCompra(perfil({ cartao: [uber, uber] }), { cat: 'transporte', valor: '20,00', nome: 'Uber' }, hoje);
    expect(r.patch).toEqual({ cartao: [uber] });
  });
  it('a última excluída deixa a linha em branco que o app espera', () => {
    expect(excluirCompra(perfil({ cartao: [uber] }), uber, hoje).patch).toEqual({ cartao: [vazia] });
  });
  it('não exclui o que mudou no celular, nem pedido sem item', () => {
    const p = perfil({ cartao: [{ ...uber, valor: '25,00' }] });
    expect(excluirCompra(p, uber, hoje)).toBe(null);
    expect(excluirCompra(p, undefined, hoje)).toBe(null);
  });
});

it('usa o dia de Brasília, não o de UTC', () => {
  expect(hojeBrasilia(new Date('2026-12-25T01:30:00Z')).getDate()).toBe(24);
});

it('a resposta do botão entra na instrução', () => {
  expect(mensagens('x', 'credito', createDefaultState(), ['R'])[0].content).toMatch(/foram no crédito/);
  expect(mensagens('x', undefined, createDefaultState(), ['R'])[0].content).not.toMatch(/já respondeu/);
});
