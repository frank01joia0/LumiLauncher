package com.lumilauncher;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.PowerManager;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;

// Tela de ligação (call.html) — aparece por cima da tela de bloqueio.
public class CallActivity extends Activity {
    static CallActivity live;
    private WebView web;
    private PowerManager.WakeLock prox;
    private ArrayList<PhoneAccountHandle> sims = new ArrayList<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        live = this;
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true); // lê a cor de realce do launcher
        web.addJavascriptInterface(new Bridge(), "Call");
        web.loadUrl("file:///android_asset/call.html");
        setContentView(web);
        // apaga a tela encostada no rosto, pra bochecha não apertar botão
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            prox = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "lumi:prox");
            prox.acquire(3 * 60 * 60 * 1000L);
        }
    }

    @Override protected void onDestroy() {
        if (live == this) live = null;
        if (prox != null && prox.isHeld()) prox.release();
        super.onDestroy();
    }

    static void refresh() {
        final CallActivity a = live;
        if (a == null) return;
        a.runOnUiThread(new Runnable() { public void run() { a.web.evaluateJavascript("window.update && update()", null); } });
    }

    class Bridge {
        @JavascriptInterface public String state() {
            JSONObject o = new JSONObject();
            Call c = CallService.call;
            try {
                if (c == null) return o.put("s", "ended").toString();
                String num = c.getDetails().getHandle() != null ? c.getDetails().getHandle().getSchemeSpecificPart() : "";
                int st = c.getState();
                String s = st == Call.STATE_RINGING ? "ringing" : st == Call.STATE_ACTIVE ? "active" : st == Call.STATE_HOLDING ? "hold"
                    : st == Call.STATE_DISCONNECTED || st == Call.STATE_DISCONNECTING ? "ended"
                    : st == Call.STATE_SELECT_PHONE_ACCOUNT ? "select" : "dialing";
                o.put("n", Q.name(CallActivity.this, num)).put("t", num).put("s", s).put("since", c.getDetails().getConnectTimeMillis());
                CallAudioState a = CallService.self != null ? CallService.self.getCallAudioState() : null;
                o.put("mute", a != null && a.isMuted()).put("spk", a != null && a.getRoute() == CallAudioState.ROUTE_SPEAKER);
                if (s.equals("select")) { // dois chips e "perguntar sempre": a escolha é nossa
                    ArrayList<PhoneAccountHandle> l = c.getDetails().getIntentExtras() == null ? null
                        : c.getDetails().getIntentExtras().<PhoneAccountHandle>getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS);
                    sims = l != null ? l : new ArrayList<PhoneAccountHandle>();
                    JSONArray names = new JSONArray();
                    TelecomManager tm = getSystemService(TelecomManager.class);
                    for (int i = 0; i < sims.size(); i++) {
                        String label = Q.s(CallActivity.this, "sim", "chip") + " " + (i + 1);
                        try { PhoneAccount pa = tm.getPhoneAccount(sims.get(i)); if (pa != null) label += " · " + pa.getLabel(); } catch (Exception ignored) { }
                        names.put(label);
                    }
                    o.put("sims", names);
                }
            } catch (Exception ignored) { }
            return o.toString();
        }
        @JavascriptInterface public void haptic(String kind) { Q.haptic(CallActivity.this, kind); }
        @JavascriptInterface public void answer() { Call c = CallService.call; if (c != null) c.answer(VideoProfile.STATE_AUDIO_ONLY); }
        @JavascriptInterface public void reject() { Call c = CallService.call; if (c != null) c.reject(false, null); }
        @JavascriptInterface public void hangup() { Call c = CallService.call; if (c != null) c.disconnect(); }
        @JavascriptInterface public void mute(boolean on) { if (CallService.self != null) CallService.self.setMuted(on); }
        @JavascriptInterface public void speaker(boolean on) {
            if (CallService.self != null) CallService.self.setAudioRoute(on ? CallAudioState.ROUTE_SPEAKER : CallAudioState.ROUTE_WIRED_OR_EARPIECE);
        }
        @JavascriptInterface public void dtmf(String d) {
            Call c = CallService.call;
            if (c != null && d != null && !d.isEmpty()) { c.playDtmfTone(d.charAt(0)); c.stopDtmfTone(); }
        }
        @JavascriptInterface public void selectSim(int i) {
            Call c = CallService.call;
            if (c != null && i >= 0 && i < sims.size()) c.phoneAccountSelected(sims.get(i), false);
        }
        @JavascriptInterface public void close() {
            runOnUiThread(new Runnable() { public void run() { if (CallService.call == null) finish(); else refresh(); } });
        }
    }
}
