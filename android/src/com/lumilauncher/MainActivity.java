package com.lumilauncher;

import android.Manifest;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Telephony;
import android.telecom.TelecomManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;

// O launcher é o mesmo launcher.html do preview; esta classe dá a ele apps, contatos, ligações e SMS.
public class MainActivity extends Activity {
    static MainActivity live;
    private WebView web;
    private boolean loaded;
    private String pending; // JS pedido antes da página carregar
    private static final int REQ_PERMS = 1, REQ_ROLE = 10;
    private static final HashMap<String, String> ICONS = new HashMap<>(); // silhuetas já geradas
    private static final java.util.concurrent.ExecutorService BG = java.util.concurrent.Executors.newSingleThreadExecutor(); // ícones fora da thread do JS
    private static String APPS; // lista de apps em cache; refeita quando um app é instalado, removido ou atualizado
    private static int appsGen;
    private final android.content.BroadcastReceiver pkgs = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            synchronized (MainActivity.class) { APPS = null; appsGen++; }
            String pkg = i.getData() != null ? i.getData().getSchemeSpecificPart() : null;
            if (pkg != null) synchronized (ICONS) { ICONS.keySet().removeIf(new java.util.function.Predicate<String>() { public boolean test(String k) { return k.startsWith(pkg + "/"); } }); }
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        live = this;
        synchronized (MainActivity.class) { APPS = null; appsGen++; } // idioma do sistema pode ter mudado (nomes dos apps)
        android.content.IntentFilter f = new android.content.IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED); f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED); f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pkgs, f, RECEIVER_EXPORTED); else registerReceiver(pkgs, f);
        Q.channels(this);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setOnLongClickListener(new android.view.View.OnLongClickListener() { // sem lambda: android.jar não tem LambdaMetafactory
            public boolean onLongClick(android.view.View v) { return web.getHitTestResult().getType() != WebView.HitTestResult.EDIT_TEXT_TYPE; }
        }); // segurar = fixar app (tratado no JS); em campo de texto continua dando pra selecionar e colar
        web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false); // launcher: o Android não mata a página enquanto se usa outro app, a volta é instantânea
        web.setHapticFeedbackEnabled(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                loaded = true;
                if (pending != null) { js(pending); pending = null; }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; } // nunca sai da página
        });
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false); // vídeo da introdução toca sozinho (sem som)
        s.setDomStorageEnabled(true); // favoritos, notas e cor ficam no localStorage
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
        handle(getIntent());
        // os pedidos de app padrão saem da introdução (botão "tornar padrão"), não mais sozinhos na abertura
    }

    @Override protected void onDestroy() { if (live == this) live = null; try { unregisterReceiver(pkgs); } catch (Exception ignored) { } super.onDestroy(); }

    @Override protected void onResume() {
        super.onResume();
        js("window.loadApps && loadApps(true); window.refreshApp && refreshApp(); window.onShow && onShow()"); // lista só refaz se algum app mudou; entra girando
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!handle(intent)) js("window.goHome && goHome()"); // botão home com o launcher já aberto
    }

    @Override public void onBackPressed() {
        js("window.back && back()"); // volta uma tela; launcher nunca fecha
    }

    static void refresh() {
        final MainActivity a = live;
        if (a == null) return;
        a.runOnUiThread(new Runnable() { public void run() { a.js("window.refreshApp && refreshApp()"); } });
    }

    private void js(String code) {
        if (web == null) return;
        if (!loaded) { pending = pending == null ? code : pending + ";" + code; return; }
        web.evaluateJavascript(code, null);
    }

    // Intents de fora: notificação de SMS, "ligar para" e "mandar SMS para" de outros apps.
    private boolean handle(Intent i) {
        if (i == null) return false;
        String thread = i.getStringExtra("thread");
        if (thread != null) { js("openSms(null," + JSONObject.quote(thread) + ")"); return true; }
        Uri d = i.getData();
        String a = i.getAction();
        if (Intent.ACTION_DIAL.equals(a) || Intent.ACTION_CALL.equals(a) || (Intent.ACTION_VIEW.equals(a) && d != null && "tel".equals(d.getScheme()))) {
            js("openDial(" + JSONObject.quote(d != null ? d.getSchemeSpecificPart() : "") + ")");
            return true;
        }
        if ((Intent.ACTION_SENDTO.equals(a) || Intent.ACTION_VIEW.equals(a)) && d != null && d.getScheme() != null && d.getScheme().matches("sms|smsto|mms|mmsto")) {
            String to = d.getSchemeSpecificPart().split("\\?")[0];
            js("openSms(" + JSONObject.quote(to) + ",null," + JSONObject.quote(i.getStringExtra("sms_body")) + ")");
            return true;
        }
        return false;
    }

    // ---- papéis padrão (Android 10+): launcher → telefone → SMS, um pedido de cada vez ----
    private void askRole(int step) {
        if (Build.VERSION.SDK_INT >= 29) {
            String[] roles = {RoleManager.ROLE_HOME, RoleManager.ROLE_DIALER, RoleManager.ROLE_SMS};
            RoleManager rm = getSystemService(RoleManager.class);
            for (int s = step; s < roles.length; s++) {
                if (rm.isRoleAvailable(roles[s]) && !rm.isRoleHeld(roles[s])) {
                    startActivityForResult(rm.createRequestRoleIntent(roles[s]), REQ_ROLE + s);
                    return;
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) need(new String[]{Manifest.permission.POST_NOTIFICATIONS});
        refresh();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req >= REQ_ROLE) askRole(req - REQ_ROLE + 1);
    }

    private void need(String[] perms) {
        final ArrayList<String> miss = new ArrayList<>();
        for (String p : perms) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) miss.add(p);
        if (miss.isEmpty()) return;
        runOnUiThread(new Runnable() { public void run() { requestPermissions(miss.toArray(new String[0]), REQ_PERMS); } });
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        refresh();
    }

    private boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    class Bridge {
        @JavascriptInterface public boolean is24h() { return android.text.format.DateFormat.is24HourFormat(MainActivity.this); } // formato "automático" do relógio
        @JavascriptInterface public int appsGen() { synchronized (MainActivity.class) { return appsGen; } }
        @JavascriptInterface
        public String apps() {
            synchronized (MainActivity.class) { if (APPS != null) return APPS; }
            PackageManager pm = getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            JSONArray out = new JSONArray();
            for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                if (r.activityInfo.packageName.equals(getPackageName())) continue;
                try {
                    out.put(new JSONObject()
                        .put("n", r.loadLabel(pm).toString())
                        .put("p", r.activityInfo.packageName)
                        .put("c", r.activityInfo.name));
                } catch (Exception ignored) { }
            }
            String json = out.toString();
            synchronized (MainActivity.class) { APPS = json; }
            return json;
        }

        // Pede vários ícones de uma vez: são gerados em segundo plano (e guardados em disco) e voltam aos poucos pro JS.
        @JavascriptInterface
        public void icons(final String keysJson) {
            BG.execute(new Runnable() { public void run() {
                try {
                    JSONArray ks = new JSONArray(keysJson);
                    JSONObject batch = new JSONObject();
                    for (int i = 0; i < ks.length(); i++) {
                        String k = ks.getString(i); int sl = k.indexOf('/');
                        if (sl > 0) batch.put(k, icon(k.substring(0, sl), k.substring(sl + 1)));
                        if (batch.length() >= 12 || i == ks.length() - 1) {
                            final String b = batch.toString(); batch = new JSONObject();
                            runOnUiThread(new Runnable() { public void run() { js("window.iconsReady && iconsReady(" + b + ")"); } });
                        }
                    }
                } catch (Exception ignored) { }
            } });
        }

        // Silhueta branca do ícone (PNG em data URL); o JS pinta o fundo com a cor de realce.
        @JavascriptInterface
        public String icon(String pkg, String cls) {
            String key = pkg + "/" + cls;
            synchronized (ICONS) { if (ICONS.containsKey(key)) return ICONS.get(key); }
            // cache em disco, invalidado quando o app é atualizado (ou quando o desenho dos ícones muda: "v1")
            java.io.File file = null;
            try {
                long stamp = getPackageManager().getPackageInfo(pkg, 0).lastUpdateTime;
                file = new java.io.File(getCacheDir(), "icons/v1_" + Integer.toHexString(key.hashCode()) + "_" + stamp);
                if (file.exists()) {
                    String cached = new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8");
                    synchronized (ICONS) { ICONS.put(key, cached); }
                    return cached;
                }
            } catch (Exception ignored) { }
            String out = "";
            try {
                Drawable d = getPackageManager().getActivityIcon(new ComponentName(pkg, cls));
                Drawable src = d;
                boolean layer = false, mono = false;
                if (d instanceof AdaptiveIconDrawable) {
                    AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
                    Drawable m = Build.VERSION.SDK_INT >= 33 ? a.getMonochrome() : null; // ícone temático do Android 13
                    src = m != null ? m : a.getForeground();
                    mono = m != null;
                    layer = true;
                }
                final int S = 96;
                Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
                src = src.mutate();
                if (layer) src.setBounds(-S / 4, -S / 4, S + S / 4, S + S / 4); // camada de 108dp com área útil de 72dp
                else src.setBounds(0, 0, S, S);
                src.draw(new Canvas(b));
                int[] px = new int[S * S];
                b.getPixels(px, 0, S, 0, 0, S, S);
                // cor dominante entre os pixels opacos (cores agrupadas em 4 bits por canal)
                HashMap<Integer, Integer> hist = new HashMap<>();
                int solid = 0, bg = 0, best = 0;
                for (int p : px) {
                    if ((p >>> 24) <= 128) continue;
                    solid++;
                    int q = p & 0xf0f0f0, n = hist.containsKey(q) ? hist.get(q) + 1 : 1;
                    hist.put(q, n);
                    if (n > best) { best = n; bg = p; }
                }
                if (mono || solid == 0 || best < solid * 0.3 || best > solid * 0.92) {
                    // temático, desenho de uma cor só, ou sem fundo claro (foto/jogo): a forma inteira em branco
                    for (int i = 0; i < px.length; i++) px[i] = (px[i] & 0xff000000) | 0xffffff;
                } else {
                    // há um fundo de cor única (círculo, quadrado...): só o desenho por cima dele vira branco
                    for (int i = 0; i < px.length; i++) {
                        int p = px[i];
                        int dist = Math.abs(((p >> 16) & 255) - ((bg >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((bg >> 8) & 255)) + Math.abs((p & 255) - (bg & 255));
                        int alpha = Math.min(255, dist * 2) * (p >>> 24) / 255;
                        px[i] = (alpha << 24) | 0xffffff;
                    }
                }
                int filled = 0;
                for (int p : px) if ((p >>> 24) > 128) filled++;
                if (filled <= px.length * 0.85) { // virou bloco: fica "" e o JS mostra a inicial
                    b.setPixels(px, 0, S, 0, 0, S, S);
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    b.compress(Bitmap.CompressFormat.PNG, 100, bytes);
                    out = "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
                }
                b.recycle();
                if (file != null) {
                    file.getParentFile().mkdirs();
                    java.nio.file.Files.write(file.toPath(), out.getBytes("UTF-8"));
                }
            } catch (Exception ignored) { }
            synchronized (ICONS) { ICONS.put(key, out); }
            return out;
        }

        @JavascriptInterface
        public boolean launch(String pkg, String cls) {
            try {
                startActivity(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(pkg, cls)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
                return true;
            } catch (Exception e) {
                return false; // app removido entre a listagem e o toque
            }
        }

        // papel de parede do sistema atrás do launcher; barras do sistema na mesma cor do véu (82% preto) pra não sobrar faixa clara
        @JavascriptInterface public void setWallpaper(final boolean on) {
            runOnUiThread(new Runnable() { public void run() {
                android.view.Window w = getWindow();
                int bar = on ? 0xD1000000 : Color.BLACK;
                if (on) w.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                else w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(on ? Color.TRANSPARENT : Color.BLACK));
                web.setBackgroundColor(on ? Color.TRANSPARENT : Color.BLACK);
                w.setStatusBarColor(bar);
                w.setNavigationBarColor(bar);
            } });
        }
        @JavascriptInterface public void pickWallpaper() {
            try { startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), Q.s(MainActivity.this, "wallpaper", "papel de parede")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { }
        }

        // introdução: pede launcher → telefone → SMS (um diálogo do Android por vez) e mostra o que já é padrão
        @JavascriptInterface public void askRoles() {
            runOnUiThread(new Runnable() { public void run() { askRole(0); } });
        }
        // textos das notificações e da tela de chamada no idioma escolhido no launcher
        @JavascriptInterface public void setStrings(String json) {
            try {
                JSONObject o = new JSONObject(json);
                android.content.SharedPreferences.Editor e = getSharedPreferences("i18n", MODE_PRIVATE).edit();
                for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); e.putString(k, o.getString(k)); }
                e.apply();
                Q.channels(MainActivity.this); // renomeia os canais de notificação
            } catch (Exception ignored) { }
        }
        @JavascriptInterface public String roles() {
            if (Build.VERSION.SDK_INT < 29) return "{}";
            RoleManager rm = getSystemService(RoleManager.class);
            return "{\"home\":" + rm.isRoleHeld(RoleManager.ROLE_HOME) + ",\"dialer\":" + rm.isRoleHeld(RoleManager.ROLE_DIALER)
                + ",\"sms\":" + rm.isRoleHeld(RoleManager.ROLE_SMS) + "}";
        }

        @JavascriptInterface public void haptic(String kind) { Q.haptic(MainActivity.this, kind); }
        @JavascriptInterface public void tone(String key) { Q.dtmf(MainActivity.this, key); }

        // menu de segurar: informações do app e desinstalar (o sistema confirma)
        @JavascriptInterface
        public void appInfo(String pkg) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void uninstall(String pkg) {
            try { startActivity(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { }
        }

        // contadores da tela inicial: SMS não lidos e chamadas perdidas ainda não vistas
        @JavascriptInterface
        public String counts() {
            int sms = 0, calls = 0;
            if (granted(Manifest.permission.READ_SMS)) {
                try (Cursor q = getContentResolver().query(Telephony.Sms.Inbox.CONTENT_URI, new String[]{Telephony.Sms._ID}, Telephony.Sms.READ + "=0", null, null)) {
                    if (q != null) sms = q.getCount();
                } catch (Exception ignored) { }
            }
            if (granted(Manifest.permission.READ_CALL_LOG)) {
                try (Cursor q = getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls._ID},
                        CallLog.Calls.TYPE + "=" + CallLog.Calls.MISSED_TYPE + " AND " + CallLog.Calls.NEW + "=1", null, null)) {
                    if (q != null) calls = q.getCount();
                } catch (Exception ignored) { }
            }
            return "{\"sms\":" + sms + ",\"calls\":" + calls + "}";
        }

        // pede as permissões da versão leve quando o app embutido abre (se já for padrão, o Android já deu)
        @JavascriptInterface
        public void need(String kind) {
            MainActivity.this.need("sms".equals(kind)
                ? new String[]{Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS}
                : new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE});
        }

        @JavascriptInterface
        public String contacts() {
            JSONArray out = new JSONArray();
            if (!granted(Manifest.permission.READ_CONTACTS)) return out.toString();
            HashSet<String> seen = new HashSet<>();
            try (Cursor q = getContentResolver().query(Phone.CONTENT_URI, new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, Phone.DISPLAY_NAME + " ASC")) {
                while (q != null && q.moveToNext()) {
                    String n = q.getString(0), t = q.getString(1);
                    if (n == null || t == null || !seen.add(n)) continue; // um número por contato
                    out.put(new JSONObject().put("n", n).put("t", t));
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        @JavascriptInterface
        public String recents() {
            JSONArray out = new JSONArray();
            if (!granted(Manifest.permission.READ_CALL_LOG)) return out.toString();
            try (Cursor q = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                    new String[]{CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE}, null, null, CallLog.Calls.DATE + " DESC")) {
                while (q != null && q.moveToNext() && out.length() < 60) {
                    int type = q.getInt(2);
                    String t = type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE ? "miss"
                        : type == CallLog.Calls.OUTGOING_TYPE ? "out" : "in";
                    out.put(new JSONObject().put("n", q.getString(0) == null ? "" : q.getString(0))
                        .put("t", q.getString(1) == null ? "" : q.getString(1)).put("type", t).put("at", q.getLong(3)));
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        @JavascriptInterface
        public void call(String num) {
            final Uri u = Uri.fromParts("tel", num, null);
            runOnUiThread(new Runnable() { public void run() {
                try {
                    if (granted(Manifest.permission.CALL_PHONE)) getSystemService(TelecomManager.class).placeCall(u, new Bundle());
                    else startActivity(new Intent(Intent.ACTION_DIAL, u));
                } catch (Exception ignored) { }
            } });
        }

        @JavascriptInterface
        public String threads() {
            JSONArray out = new JSONArray();
            if (!granted(Manifest.permission.READ_SMS)) return out.toString();
            LinkedHashMap<Long, JSONObject> byThread = new LinkedHashMap<>();
            HashMap<String, String> names = new HashMap<>();
            try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE}, null, null, Telephony.Sms.DATE + " DESC")) {
                int rows = 0;
                while (q != null && q.moveToNext() && rows++ < 5000) {
                    long id = q.getLong(0);
                    if (byThread.containsKey(id)) continue; // a primeira (mais nova) de cada conversa
                    String a = q.getString(1) == null ? "" : q.getString(1);
                    if (!names.containsKey(a)) names.put(a, Q.name(MainActivity.this, a));
                    String n = names.get(a);
                    byThread.put(id, new JSONObject().put("id", String.valueOf(id)).put("n", n == null ? "" : n).put("a", a)
                        .put("last", new JSONObject().put("me", q.getInt(4) != Telephony.Sms.MESSAGE_TYPE_INBOX).put("b", q.getString(2)).put("at", q.getLong(3))));
                }
            } catch (Exception ignored) { }
            for (JSONObject o : byThread.values()) out.put(o);
            return out.toString();
        }

        @JavascriptInterface
        public String messages(String thread) {
            JSONArray out = new JSONArray();
            if (!granted(Manifest.permission.READ_SMS)) return out.toString();
            ArrayList<JSONObject> list = new ArrayList<>();
            try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE}, Telephony.Sms.THREAD_ID + "=?", new String[]{thread}, Telephony.Sms.DATE + " DESC")) {
                while (q != null && q.moveToNext() && list.size() < 300) {
                    int type = q.getInt(2);
                    list.add(0, new JSONObject().put("me", type != Telephony.Sms.MESSAGE_TYPE_INBOX).put("b", q.getString(0)).put("at", q.getLong(1))
                        .put("f", type == Telephony.Sms.MESSAGE_TYPE_FAILED));
                }
            } catch (Exception ignored) { }
            if (Q.isDefaultSms(MainActivity.this)) { // só o app padrão pode marcar como lida
                try {
                    ContentValues v = new ContentValues();
                    v.put(Telephony.Sms.READ, 1);
                    v.put(Telephony.Sms.SEEN, 1);
                    getContentResolver().update(Telephony.Sms.CONTENT_URI, v, Telephony.Sms.THREAD_ID + "=? AND " + Telephony.Sms.READ + "=0", new String[]{thread});
                } catch (Exception ignored) { }
            }
            for (JSONObject o : list) out.put(o);
            return out.toString();
        }

        @JavascriptInterface
        public String send(String to, String body) {
            try { return String.valueOf(Q.sendSms(MainActivity.this, to, body)); }
            catch (Exception e) { return ""; } // sem permissão ou número inválido
        }
    }
}
