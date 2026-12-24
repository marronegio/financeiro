import React, { useCallback, useEffect, useState } from 'react';
import { supabase } from '../lib/supabase.js';

// Fala com a função `relogio`. Em erro, devolve a mensagem que veio do servidor.
async function chamar(body) {
  const { data, error } = await supabase.functions.invoke('relogio', { body });
  if (!error) return data;
  let texto = 'Erro de conexão. Tente novamente.';
  try {
    texto = (await error.context.json()).message || texto;
  } catch {
    /* sem corpo legível: fica a mensagem padrão */
  }
  throw new Error(texto);
}

// Card "Relógio": conecta o Mr. Din do Galaxy Watch pelo código que aparece no
// pulso e lista os relógios conectados. O que se fala neles entra no perfil que
// estava ativo aqui na hora de conectar.
export default function RelogioCard({ perfil = 'main', perfis = [], isDuo = false }) {
  const [lista, setLista] = useState([]);
  const [codigo, setCodigo] = useState('');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState(null); // { ok, texto }

  const carregar = useCallback(async () => {
    setLista((await chamar({ acao: 'listar' })).dispositivos || []);
  }, []);

  useEffect(() => {
    carregar().catch(() => { /* a lista é secundária: conectar ainda funciona */ });
  }, [carregar]);

  async function executar(fn) {
    setBusy(true);
    setMsg(null);
    try {
      setMsg({ ok: true, texto: await fn() });
      await carregar().catch(() => {});
    } catch (e) {
      setMsg({ ok: false, texto: e.message });
    } finally {
      setBusy(false);
    }
  }

  const conectar = (e) => {
    e.preventDefault();
    executar(async () => {
      const { nome } = await chamar({ acao: 'confirmar', codigo, perfil });
      setCodigo('');
      return `${nome} conectado. É só falar no relógio.`;
    });
  };

  const desconectar = (d) =>
    executar(async () => {
      await chamar({ acao: 'desconectar', dispositivo: d.id });
      return `${d.nome} desconectado.`;
    });

  const nomePerfil = (id) => perfis.find((p) => p.id === id)?.name;

  return (
    <div className="card">
      <div className="card-head">
        <span className="card-title">Relógio</span>
      </div>
      <p className="hint" style={{ borderTop: 'none', marginTop: 0, paddingTop: 0, marginBottom: 14 }}>
        Fale um gasto no Galaxy Watch e o Mr. Din lança aqui. Abra o DinPrev no relógio e digite o
        código que aparecer.{isDuo && nomePerfil(perfil) ? ` Os gastos entram no perfil ${nomePerfil(perfil)}.` : ''}
      </p>

      {lista.map((d) => (
        <div className="cfg-appearance" key={d.id} style={{ marginBottom: 12 }}>
          <span className="field-label" style={{ margin: 0 }}>
            {d.nome}{isDuo && nomePerfil(d.perfil) ? ` · ${nomePerfil(d.perfil)}` : ''}
          </span>
          <button type="button" className="cfg-danger-btn" style={{ width: 'auto' }} disabled={busy} onClick={() => desconectar(d)}>
            Desconectar
          </button>
        </div>
      ))}

      <form onSubmit={conectar}>
        <label className="cfg-field">
          <span className="field-label">Código do relógio</span>
          <div className="cfg-input-wrap">
            <input
              className="cfg-input"
              inputMode="numeric"
              autoComplete="off"
              placeholder="000000"
              value={codigo}
              onChange={(e) => setCodigo(e.target.value.replace(/\D/g, '').slice(0, 6))}
            />
          </div>
        </label>
        <button type="submit" className="cfg-submit" disabled={busy || codigo.length !== 6}>
          {busy ? 'Aguarde…' : 'Conectar relógio'}
        </button>
      </form>
      {msg && <p className={`cfg-msg ${msg.ok ? 'cfg-ok' : 'cfg-err'}`} role="status">{msg.texto}</p>}
    </div>
  );
}
