package com.lumilauncher;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import java.util.List;

// Só é usado quando o LumiLauncher é o app de telefone padrão: o sistema entrega as chamadas aqui e nós mostramos a CallActivity.
public class CallService extends InCallService {
    static CallService self;
    static Call call; // a chamada mostrada na tela (a mais recente)
    static final int NOTIF = 4242;

    private final Call.Callback cb = new Call.Callback() {
        @Override public void onStateChanged(Call c, int state) { changed(); }
    };

    @Override public void onCallAdded(Call c) {
        self = this;
        call = c;
        c.registerCallback(cb);
        startActivity(new Intent(this, CallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        changed();
    }

    @Override public void onCallRemoved(Call c) {
        c.unregisterCallback(cb);
        List<Call> rest = getCalls(); // chamada em espera continua: volta a mostrar ela
        call = rest.isEmpty() ? null : rest.get(rest.size() - 1);
        changed();
    }

    @Override public void onCallAudioStateChanged(CallAudioState s) { CallActivity.refresh(); }

    private void changed() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (call == null) { nm.cancel(NOTIF); CallActivity.refresh(); return; }
        Q.channels(this);
        boolean ringing = call.getState() == Call.STATE_RINGING;
        PendingIntent pi = PendingIntent.getActivity(this, 0,
            new Intent(this, CallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String num = call.getDetails().getHandle() != null ? call.getDetails().getHandle().getSchemeSpecificPart() : "";
        String who = Q.name(this, num);
        Notification.Builder b = new Notification.Builder(this, ringing ? Q.CH_CALL : Q.CH_ONGOING)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(who != null ? who : num)
            .setContentText(ringing ? Q.s(this, "c_ringing", "chamada recebida") : Q.s(this, "c_ongoing", "em ligação — toque para voltar"))
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(pi).setOngoing(true);
        if (ringing) b.setFullScreenIntent(pi, true); // tela bloqueada: abre a tela de ligação direto
        try { nm.notify(NOTIF, b.build()); } catch (SecurityException ignored) { }
        CallActivity.refresh();
    }
}
