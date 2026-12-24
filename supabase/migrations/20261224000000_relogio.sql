-- Mr. Din no relógio: aparelhos conectados e lançamentos feitos por eles.
--
-- O relógio não tem sessão da conta. Ele guarda um segredo próprio, que só serve
-- para lançar e desfazer; aqui fica o hash. Tudo passa pela função `relogio`
-- (service role): sem políticas de RLS, ninguém lê estas tabelas pelo app.

create table if not exists public.relogio_pareamentos (
  codigo       text primary key,
  segredo_hash text not null unique,
  nome         text not null,
  expira_em    timestamptz not null
);

create table if not exists public.relogio_dispositivos (
  id           uuid primary key default gen_random_uuid(),
  user_id      uuid not null references auth.users (id) on delete cascade,
  perfil       text not null,
  nome         text not null,
  segredo_hash text not null unique,
  criado_em    timestamptz not null default now(),
  usado_em     timestamptz
);
create index if not exists relogio_dispositivos_user on public.relogio_dispositivos (user_id);

create table if not exists public.relogio_lancamentos (
  dispositivo_id uuid not null references public.relogio_dispositivos (id) on delete cascade,
  id             uuid not null, -- gerado no relógio: reenviar não duplica
  itens          jsonb not null,
  resposta       jsonb not null,
  desfeito_em    timestamptz,
  criado_em      timestamptz not null default now(),
  primary key (dispositivo_id, id)
);

alter table public.relogio_pareamentos enable row level security;
alter table public.relogio_dispositivos enable row level security;
alter table public.relogio_lancamentos enable row level security;
revoke all on public.relogio_pareamentos, public.relogio_dispositivos, public.relogio_lancamentos
  from anon, authenticated;
grant all on public.relogio_pareamentos, public.relogio_dispositivos, public.relogio_lancamentos
  to service_role;

-- Troca o código (uso único) por um aparelho ligado à conta. null = código inválido.
create or replace function public.relogio_confirmar(p_user uuid, p_codigo text, p_perfil text)
returns text
language plpgsql security definer set search_path = public
as $$
declare
  par public.relogio_pareamentos;
begin
  delete from public.relogio_pareamentos
   where codigo = p_codigo and expira_em > now()
  returning * into par;
  if not found then return null; end if;
  insert into public.relogio_dispositivos (user_id, perfil, nome, segredo_hash)
  values (p_user, p_perfil, par.nome, par.segredo_hash);
  return par.nome;
end;
$$;

-- Grava o patch e o registro do lançamento juntos. A linha de `finances` trava
-- primeiro: dois envios do mesmo lançamento entram em fila, e o segundo encontra
-- o registro do primeiro. `p_desfazer` apaga em vez de lançar.
create or replace function public.relogio_gravar(
  p_dispositivo uuid,
  p_id          uuid,
  p_rev         bigint,
  p_patch       jsonb,
  p_itens       jsonb,
  p_resposta    jsonb,
  p_desfazer    boolean default false
)
returns jsonb
language plpgsql security definer set search_path = public
as $$
declare
  disp   public.relogio_dispositivos;
  lanc   public.relogio_lancamentos;
  existe boolean;
  cur    jsonb;
  rev    bigint;
begin
  select * into disp from public.relogio_dispositivos where id = p_dispositivo;
  if not found then return jsonb_build_object('ok', false, 'motivo', 'desconectado'); end if;

  select state -> 'profiles' -> disp.perfil into cur
    from public.finances where user_id = disp.user_id for update;

  select * into lanc from public.relogio_lancamentos
   where dispositivo_id = p_dispositivo and id = p_id;
  existe := found;
  if existe and not p_desfazer then
    return jsonb_build_object('ok', true, 'resposta', lanc.resposta);
  end if;
  if p_desfazer and (not existe or lanc.desfeito_em is not null) then
    return jsonb_build_object('ok', existe, 'motivo', 'inexistente');
  end if;

  if cur is null or jsonb_typeof(cur) <> 'object' then
    return jsonb_build_object('ok', false, 'motivo', 'sem_perfil');
  end if;
  rev := coalesce((cur ->> 'rev')::bigint, 0);
  if rev <> p_rev then return jsonb_build_object('ok', false, 'motivo', 'conflito'); end if;

  cur := jsonb_set(cur, '{data}', coalesce(cur -> 'data', '{}'::jsonb) || p_patch, true);
  cur := jsonb_set(cur, '{rev}', to_jsonb(rev + 1), true);
  update public.finances
     set state = jsonb_set(state, array['profiles', disp.perfil], cur, true), updated_at = now()
   where user_id = disp.user_id;

  if p_desfazer then
    update public.relogio_lancamentos set desfeito_em = now()
     where dispositivo_id = p_dispositivo and id = p_id;
  else
    insert into public.relogio_lancamentos (dispositivo_id, id, itens, resposta)
    values (p_dispositivo, p_id, p_itens, p_resposta);
  end if;
  return jsonb_build_object('ok', true, 'resposta', p_resposta);
end;
$$;

-- Recebem o usuário por parâmetro: só o backend pode chamar.
revoke execute on function public.relogio_confirmar(uuid, text, text) from public, anon, authenticated;
revoke execute on function public.relogio_gravar(uuid, uuid, bigint, jsonb, jsonb, jsonb, boolean)
  from public, anon, authenticated;
grant execute on function public.relogio_confirmar(uuid, text, text) to service_role;
grant execute on function public.relogio_gravar(uuid, uuid, bigint, jsonb, jsonb, jsonb, boolean) to service_role;
