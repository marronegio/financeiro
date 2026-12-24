// Notificações push locais (app nativo) para vencimentos das despesas fixas.
//
// Estratégia: em vez de push via servidor, agendamos notificações LOCAIS no
// aparelho — os dados das despesas já estão aqui, funciona offline e sem
// Firebase. A cada mudança nas despesas (inclusive "já paguei") o agendamento
// é refeito do zero: cancela tudo e agenda só o que ainda vale. Despesa com
// `pago` igual ao período do vencimento não gera aviso naquele ciclo.
//
// Cada pessoa recebe os avisos do PERFIL ATIVO no próprio aparelho (no Duo,
// o perfil ativo é uma escolha por dispositivo).

import { Capacitor } from '@capacitor/core';
import { LocalNotifications } from '@capacitor/local-notifications';
import { buildVencimentoNotifications } from './vencimentos.js';

export { buildVencimentoNotifications };

// ── Sincronização com o sistema ─────────────────────────────────────────────

let syncTimer = null;

// Reagenda tudo a partir do estado atual. Debounce interno: mudanças em
// sequência (digitação) viram um único reagendamento.
export function syncVencimentoNotifications(despesas, enabled) {
  if (!Capacitor.isNativePlatform()) return; // navegador: só o e-mail avisa
  clearTimeout(syncTimer);
  syncTimer = setTimeout(() => doSync(despesas, enabled), 1500);
}

async function doSync(despesas, enabled) {
  try {
    const { notifications: pending } = await LocalNotifications.getPending();

    if (!enabled) {
      if (pending.length) await LocalNotifications.cancel({ notifications: pending });
      return;
    }

    let { display } = await LocalNotifications.checkPermissions();
    if (display === 'prompt' || display === 'prompt-with-rationale') {
      ({ display } = await LocalNotifications.requestPermissions());
    }
    if (display !== 'granted') return;

    if (pending.length) await LocalNotifications.cancel({ notifications: pending });

    const notifs = buildVencimentoNotifications(despesas);
    if (notifs.length) {
      await LocalNotifications.schedule({
        notifications: notifs.map((n) => ({
          id: n.id,
          title: n.title,
          body: n.body,
          schedule: { at: n.at, allowWhileIdle: true },
        })),
      });
    }
  } catch (err) {
    console.warn('Falha ao agendar notificações de vencimento:', err);
  }
}

// Tocar na notificação abre o app na aba de despesas fixas.
export function onVencimentoNotificationTap(callback) {
  if (!Capacitor.isNativePlatform()) return;
  LocalNotifications.addListener('localNotificationActionPerformed', () => callback());
}
