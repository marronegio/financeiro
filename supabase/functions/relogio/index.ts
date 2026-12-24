// Mr. Din no relógio.
//
// Ações do relógio (header `x-relogio: <segredo>`):
//   parear    { nome }             → { codigo, expiraEm }
//   situacao                       → { conectado }
//   resumo                         → totais, compras do crédito à vista e parcelas
//   excluir   { id, item }         → { tipo: 'excluido' | 'mensagem', ... }
//   pagar     { id, conta }        → { tipo: 'pago' | 'mensagem', ... }
//   falar     { id, texto, forma } → { tipo: 'lancado' | 'forma' | 'conta' | 'mensagem', ... }
//   desfazer  { id }               → { tipo: 'desfeito' | 'mensagem', ... }
// Ações da tela de Configurações (JWT do usuário):
//   confirmar { codigo, perfil } · listar · desconectar { dispositivo }
//
// O relógio só manda texto: interpretar e gravar é aqui. Um futuro cliente (o
// Gemini, por exemplo) entra por este mesmo caminho.

import { createClient } from 'https://esm.sh/@supabase/supabase-js@2'
import { consumeAiCreditFor } from '../_shared/aiCredits.ts'
import { REGRAS_ONDE_LANCAR, tools } from '../_shared/mrDin.ts'
import {
  aplicar, consulta, desfazer, excluirCompra, FERRAMENTAS_RELOGIO, hojeBrasilia, interpretar, mensagens, pagarConta, resumir,
} from './logica.js'

const cors = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
}
const MODEL = Deno.env.get('OPENAI_MODEL') || 'gpt-4o-mini'
const PAREAMENTO_MIN = 10
const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i

const admin = createClient(
  Deno.env.get('SUPABASE_URL')!,
  Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!,
  { auth: { persistSession: false } },
)

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, 'Content-Type': 'application/json' },
  })
const erro = (status: number, error: string, message: string) => json({ error, message }, status)
const mensagem = (texto: string) => json({ tipo: 'mensagem', texto })

async function sha256(t: string) {
  const h = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(t))
  return [...new Uint8Array(h)].map((b) => b.toString(16).padStart(2, '0')).join('')
}

// deno-lint-ignore no-explicit-any
function ok({ data, error }: { data: any; error: any }) {
  if (error) throw new Error(error.message)
  return data
}

async function parear(hash: string, nome: unknown) {
  ok(await admin.from('relogio_pareamentos').delete()
    .or(`expira_em.lt.${new Date().toISOString()},segredo_hash.eq.${hash}`))
  const expiraEm = new Date(Date.now() + PAREAMENTO_MIN * 60_000).toISOString()
  for (let i = 0; i < 5; i++) {
    const n = crypto.getRandomValues(new Uint32Array(1))[0] % 1_000_000
    const codigo = String(n).padStart(6, '0')
    const { error } = await admin.from('relogio_pareamentos').insert({
      codigo,
      segredo_hash: hash,
      nome: String(nome || 'Relógio').slice(0, 60),
      expira_em: expiraEm,
    })
    if (!error) return json({ codigo, expiraEm })
    if (error.code !== '23505') throw new Error(error.message) // 23505 = código repetido
  }
  throw new Error('sem código livre')
}

async function lerPerfil(disp: { user_id: string; perfil: string }) {
  const linha = ok(await admin.from('finances').select('state').eq('user_id', disp.user_id).maybeSingle())
  return linha?.state?.v === 2 ? linha.state.profiles?.[disp.perfil] ?? null : null
}

// Lê, calcula e grava; se o app gravou no meio, recalcula em cima do novo.
// deno-lint-ignore no-explicit-any
async function gravar(disp: any, id: string, perfil: any, calcular: (p: any) => any, desfazendo = false) {
  for (let i = 0; i < 4; i++) {
    const p = i === 0 ? perfil : await lerPerfil(disp)
    const calc = p && calcular(p)
    if (!calc) return null
    const r = ok(await admin.rpc('relogio_gravar', {
      p_dispositivo: disp.id,
      p_id: id,
      p_rev: p.rev || 0,
      p_patch: calc.patch,
      p_itens: calc.itens ?? [],
      p_resposta: calc.resposta ?? {},
      p_desfazer: desfazendo,
    }))
    if (r.ok) return r
    if (r.motivo !== 'conflito') return null
  }
  throw new Error('conflito persistente')
}

// deno-lint-ignore no-explicit-any
async function falar(disp: any, body: any) {
  const texto = String(body.texto || '').trim().slice(0, 500)
  const forma = ['credito', 'debito'].includes(body.forma) ? body.forma : undefined
  if (!UUID.test(body.id || '')) return erro(400, 'id_invalido', 'Pedido inválido.')
  if (!texto) return mensagem('Não ouvi nada. Tente de novo.')

  // Reenvio (a resposta se perdeu no caminho): devolve a mesma, sem outro crédito.
  const feito = ok(await admin.from('relogio_lancamentos').select('resposta')
    .eq('dispositivo_id', disp.id).eq('id', body.id).maybeSingle())
  if (feito) return json(feito.resposta)

  const perfil = await lerPerfil(disp)
  if (!perfil) return mensagem('Abra o DinPrev no celular uma vez e tente de novo.')

  const barrado = await consumeAiCreditFor(disp.user_id, cors)
  if (barrado) return barrado

  const dados = consulta(perfil, hojeBrasilia())
  const resp = await fetch('https://api.openai.com/v1/chat/completions', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${Deno.env.get('OPENAI_API_KEY')}`,
    },
    body: JSON.stringify({
      model: MODEL,
      messages: mensagens(texto, forma, perfil.data, REGRAS_ONDE_LANCAR, dados.texto),
      tools: [
        ...tools.filter((t) => t.function.name !== 'navegar_para_tela'),
        ...FERRAMENTAS_RELOGIO,
      ],
      tool_choice: 'required',
      temperature: 0,
    }),
    signal: AbortSignal.timeout(20_000),
  })
  if (!resp.ok) {
    console.error('Erro OpenAI (relogio):', resp.status, await resp.text())
    return erro(502, 'ia_falhou', 'O Mr. Din não respondeu. Tente de novo.')
  }

  const r = interpretar((await resp.json()).choices?.[0]?.message, texto, forma, dados.linhas)
  if (r.tipo !== 'lancar') return json(r)
  // deno-lint-ignore no-explicit-any
  const gravado = await gravar(disp, body.id, perfil, (p: any) => aplicar(p, r.acoes, hojeBrasilia()))
  return gravado ? json(gravado.resposta) : mensagem('Não consegui gravar. Reconecte o relógio.')
}

// deno-lint-ignore no-explicit-any
async function desfazerLancamento(disp: any, id: string) {
  if (!UUID.test(id || '')) return erro(400, 'id_invalido', 'Pedido inválido.')
  const lanc = ok(await admin.from('relogio_lancamentos').select('itens, desfeito_em')
    .eq('dispositivo_id', disp.id).eq('id', id).maybeSingle())
  if (lanc?.desfeito_em) return json({ tipo: 'desfeito' })
  const r = lanc && await gravar(disp, id, await lerPerfil(disp), (p) => {
    const patch = desfazer(p, lanc.itens)
    return patch && { patch }
  }, true)
  return r ? json({ tipo: 'desfeito' }) : mensagem('Esse lançamento já mudou. Ajuste no celular.')
}

// Mudança pedida num toque. O `id` é do pedido: reenviar encontra o registro e não
// exclui outra compra igual, nem marca outra conta igual.
// deno-lint-ignore no-explicit-any
async function mudar(disp: any, body: any, calcular: (p: any) => any, naoAchei: string) {
  if (!UUID.test(body.id || '')) return erro(400, 'id_invalido', 'Pedido inválido.')
  const feito = ok(await admin.from('relogio_lancamentos').select('resposta')
    .eq('dispositivo_id', disp.id).eq('id', body.id).maybeSingle())
  if (feito) return json(feito.resposta)
  const r = await gravar(disp, body.id, await lerPerfil(disp), calcular)
  return r ? json(r.resposta) : mensagem(naoAchei)
}

// deno-lint-ignore no-explicit-any
async function doUsuario(req: Request, acao: string, body: any) {
  const jwt = (req.headers.get('authorization') || '').replace(/^Bearer\s+/i, '')
  const { data } = await admin.auth.getUser(jwt)
  const userId = data?.user?.id
  if (!userId) return erro(401, 'unauthorized', 'Entre na sua conta de novo.')

  if (acao === 'confirmar') {
    const codigo = String(body.codigo || '').replace(/\D/g, '')
    const perfil = body.perfil === 'partner' ? 'partner' : 'main'
    const nome = ok(await admin.rpc('relogio_confirmar', {
      p_user: userId, p_codigo: codigo, p_perfil: perfil,
    }))
    return nome
      ? json({ nome })
      : erro(404, 'codigo_invalido', 'Código inválido ou vencido. Confira no relógio.')
  }
  if (acao === 'desconectar') {
    if (!UUID.test(body.dispositivo || '')) return erro(400, 'id_invalido', 'Pedido inválido.')
    ok(await admin.from('relogio_dispositivos').delete()
      .eq('user_id', userId).eq('id', body.dispositivo))
    return json({ ok: true })
  }
  return json({
    dispositivos: ok(await admin.from('relogio_dispositivos')
      .select('id, nome, perfil, criado_em, usado_em').eq('user_id', userId).order('criado_em')),
  })
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: cors })
  try {
    const body = await req.json().catch(() => ({})) || {}
    const acao = body.acao
    if (['confirmar', 'listar', 'desconectar'].includes(acao)) return await doUsuario(req, acao, body)

    const segredo = req.headers.get('x-relogio') || ''
    if (!/^[0-9a-f]{64}$/.test(segredo)) return erro(401, 'desconectado', 'Conecte o relógio.')
    const hash = await sha256(segredo)
    const disp = ok(await admin.from('relogio_dispositivos').select('id, user_id, perfil')
      .eq('segredo_hash', hash).maybeSingle())

    if (acao === 'situacao') return json({ conectado: !!disp })
    if (acao === 'parear') return disp ? json({ conectado: true }) : await parear(hash, body.nome)
    if (!disp) return erro(401, 'desconectado', 'Relógio desconectado. Conecte de novo.')

    ok(await admin.from('relogio_dispositivos')
      .update({ usado_em: new Date().toISOString() }).eq('id', disp.id))
    if (acao === 'resumo') {
      const perfil = await lerPerfil(disp)
      return perfil ? json(resumir(perfil, hojeBrasilia())) : erro(404, 'sem_perfil', 'Sem dados ainda.')
    }
    if (acao === 'falar') return await falar(disp, body)
    if (acao === 'excluir') {
      return await mudar(disp, body, (p) => excluirCompra(p, body.item, hojeBrasilia()),
        'Esse gasto já mudou no celular. Atualizei a lista.')
    }
    if (acao === 'pagar') {
      return await mudar(disp, body, (p) => pagarConta(p, body.conta, hojeBrasilia()),
        'Essa conta mudou no celular. Marque por lá.')
    }
    if (acao === 'desfazer') return await desfazerLancamento(disp, body.id)
    return erro(400, 'acao_invalida', 'Pedido inválido.')
  } catch (err) {
    console.error('relogio:', err)
    return erro(500, 'falha', 'Algo deu errado. Tente de novo.')
  }
})
