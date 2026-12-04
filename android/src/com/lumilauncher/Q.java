package com.lumilauncher;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.IBinder;
import android.provider.ContactsContract.PhoneLookup;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SmsMessage;
import android.widget.Toast;
import java.util.ArrayList;

// Utilidades de SMS/notificação e os componentes pequenos que o Android exige de um app de SMS padrão.
public class Q {
    static final String CH_SMS = "sms", CH_CALL = "call", CH_ONGOING = "ongoing";

    // textos traduzidos que o launcher manda (Android.setStrings); sem eles, português
    static String s(Context c, String key, String def) { return c.getSharedPreferences("i18n", Context.MODE_PRIVATE).getString(key, def); }

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH_SMS, s(c, "ch_sms", "Mensagens"), NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel call = new NotificationChannel(CH_CALL, s(c, "ch_call", "Chamadas recebidas"), NotificationManager.IMPORTANCE_HIGH);
        call.setSound(null, null); // quem toca o toque é o próprio sistema (Telecom)
        nm.createNotificationChannel(call);
        nm.createNotificationChannel(new NotificationChannel(CH_ONGOING, s(c, "ch_ongoing", "Chamada em andamento"), NotificationManager.IMPORTANCE_LOW));
    }

    // Vibração em todo toque, menos no modo silencioso. kind: "tick" (toque), "click", "long" (segurar).
    static void haptic(Context c, String kind) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am == null || am.getRingerMode() == AudioManager.RINGER_MODE_SILENT) return;
        Vibrator v = c.getSystemService(Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 29) {
            v.vibrate(VibrationEffect.createPredefined("long".equals(kind) ? VibrationEffect.EFFECT_HEAVY_CLICK
                : "click".equals(kind) ? VibrationEffect.EFFECT_CLICK : VibrationEffect.EFFECT_TICK));
        } else {
            v.vibrate(VibrationEffect.createOneShot("long".equals(kind) ? 30 : 12, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }

    // Tom do teclado do discador: só com o som ligado (nem no vibrar, nem no silencioso).
    private static ToneGenerator tones;
    static void dtmf(Context c, String key) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL || key == null || key.isEmpty()) return;
        char k = key.charAt(0);
        int tone = k == '*' ? ToneGenerator.TONE_DTMF_S : k == '#' ? ToneGenerator.TONE_DTMF_P
            : (k >= '0' && k <= '9') ? ToneGenerator.TONE_DTMF_0 + (k - '0') : -1;
        if (tone < 0) return;
        synchronized (Q.class) {
            try {
                if (tones == null) tones = new ToneGenerator(AudioManager.STREAM_DTMF, 80);
                tones.startTone(tone, 150);
            } catch (RuntimeException ignored) { tones = null; } // áudio ocupado: fica sem tom dessa vez
        }
    }

    static String name(Context c, String num) {
        if (num == null || num.isEmpty()) return null;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num)),
                new String[]{PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (q != null && q.moveToFirst()) return q.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (q != null) q.close();
        }
        return null;
    }

    static boolean isDefaultSms(Context c) {
        return c.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(c));
    }

    // Envia e devolve o id da conversa. Sendo o app padrão, o Android não grava o enviado: gravamos nós (outbox → sent/failed).
    static long sendSms(Context c, String to, String body) {
        long thread = Telephony.Threads.getOrCreateThreadId(c, to);
        Uri row = null;
        if (isDefaultSms(c)) {
            ContentValues v = new ContentValues();
            v.put(Telephony.Sms.ADDRESS, to);
            v.put(Telephony.Sms.BODY, body);
            v.put(Telephony.Sms.DATE, System.currentTimeMillis());
            v.put(Telephony.Sms.READ, 1);
            v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX);
            v.put(Telephony.Sms.THREAD_ID, thread);
            row = c.getContentResolver().insert(Telephony.Sms.CONTENT_URI, v);
        }
        PendingIntent sent = PendingIntent.getBroadcast(c, (int) System.currentTimeMillis(),
            new Intent(c, SmsStatus.class).setData(row), PendingIntent.FLAG_IMMUTABLE);
        SmsManager sm = SmsManager.getDefault();
        ArrayList<String> parts = sm.divideMessage(body);
        ArrayList<PendingIntent> sents = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) sents.add(i == parts.size() - 1 ? sent : null);
        sm.sendMultipartTextMessage(to, null, parts, sents, null);
        return thread;
    }

    static void notifySms(Context c, long thread, String title, String text) {
        channels(c);
        Intent open = new Intent(c, MainActivity.class).putExtra("thread", String.valueOf(thread)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, (int) thread, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH_SMS)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentIntent(pi).setAutoCancel(true).build();
        try { c.getSystemService(NotificationManager.class).notify((int) thread, n); } catch (SecurityException ignored) { }
    }

    // SMS chegando (só quando o LumiLauncher é o app de SMS padrão): grava na caixa de entrada e notifica.
    public static class SmsIn extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            SmsMessage[] ms = Telephony.Sms.Intents.getMessagesFromIntent(i);
            if (ms == null || ms.length == 0) return;
            StringBuilder body = new StringBuilder();
            for (SmsMessage m : ms) body.append(m.getMessageBody());
            String from = ms[0].getOriginatingAddress();
            ContentValues v = new ContentValues();
            v.put(Telephony.Sms.ADDRESS, from);
            v.put(Telephony.Sms.BODY, body.toString());
            v.put(Telephony.Sms.DATE, System.currentTimeMillis());
            v.put(Telephony.Sms.DATE_SENT, ms[0].getTimestampMillis());
            v.put(Telephony.Sms.READ, 0);
            v.put(Telephony.Sms.SEEN, 0);
            v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX);
            c.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, v);
            String who = name(c, from);
            notifySms(c, Telephony.Threads.getOrCreateThreadId(c, from), who != null ? who : from, body.toString());
            MainActivity.refresh();
        }
    }

    // shortcut: MMS (fotos, grupos) não é baixado, só avisado; implementar o download do MMS se for usar o LumiLauncher como SMS padrão no dia a dia.
    public static class MmsIn extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            notifySms(c, 0, s(c, "mms_title", "MMS recebido"), s(c, "mms_text", "O LumiLauncher ainda não abre MMS (fotos e grupos)."));
        }
    }

    // Resultado do envio: marca enviado/falhou e avisa se falhou.
    public static class SmsStatus extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            boolean ok = getResultCode() == Activity.RESULT_OK;
            Uri row = i.getData();
            if (row != null) {
                ContentValues v = new ContentValues();
                v.put(Telephony.Sms.TYPE, ok ? Telephony.Sms.MESSAGE_TYPE_SENT : Telephony.Sms.MESSAGE_TYPE_FAILED);
                try { c.getContentResolver().update(row, v, null, null); } catch (Exception ignored) { }
            }
            if (!ok) Toast.makeText(c, s(c, "sms_failed", "SMS não enviado"), Toast.LENGTH_LONG).show();
            MainActivity.refresh();
        }
    }

    // "Responder com mensagem" ao recusar uma ligação — obrigatório para ser o app de SMS padrão.
    public static class Respond extends Service {
        @Override public IBinder onBind(Intent i) { return null; }
        @Override public int onStartCommand(Intent i, int flags, int id) {
            try {
                String to = i.getData().getSchemeSpecificPart();
                String text = i.getStringExtra(Intent.EXTRA_TEXT);
                if (to != null && text != null && !text.isEmpty()) sendSms(this, to, text);
            } catch (Exception ignored) { }
            stopSelf(id);
            return START_NOT_STICKY;
        }
    }
}
