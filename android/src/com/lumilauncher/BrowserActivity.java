package com.lumilauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.BasicSelectionActionDelegate;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebResponse;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

// Navegador embutido: as páginas rodam no GeckoView (o motor do Firefox), uma sessão por guia.
// Por cima fica a barra (browser.html), no mesmo estilo do launcher; ela cresce pra tela toda quando abre um painel.
public class BrowserActivity extends Activity {
    private static final int BAR_DP = 56, REQ_FILE = 1;
    private static GeckoRuntime runtime; // um motor por processo
    static class Tab { GeckoSession s; String url = "", title = "", pending; int progress = 100; boolean back, fwd, byPage; }
    private final ArrayList<Tab> tabs = new ArrayList<>();
    private int cur, barPx;
    private FrameLayout root;
    private GeckoView gv;
    private WebView ui;
    private boolean uiLoaded, fullscreen;
    private GeckoSession.PromptDelegate.FilePrompt filePrompt; // escolha de arquivo esperando o seletor do sistema
    private GeckoResult<PromptResponse> fileResult;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        if (runtime == null) runtime = GeckoRuntime.create(getApplicationContext());
        barPx = Math.round(BAR_DP * getResources().getDisplayMetrics().density);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        gv = new GeckoView(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        lp.bottomMargin = barPx;
        root.addView(gv, lp);

        ui = new WebView(this);
        ui.setBackgroundColor(Color.TRANSPARENT); // fora dos painéis, a página aparece por trás
        ui.getSettings().setJavaScriptEnabled(true);
        ui.getSettings().setDomStorageEnabled(true); // favoritos, recentes, cor e idioma do launcher
        ui.setHapticFeedbackEnabled(false);
        ui.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) { uiLoaded = true; push(); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        ui.addJavascriptInterface(new Bridge(), "B");
        ui.loadUrl("file:///android_asset/browser.html");
        root.addView(ui, new FrameLayout.LayoutParams(-1, barPx, Gravity.BOTTOM));
        setContentView(root);

        // guias da última vez (só o endereço; cada uma carrega quando for aberta)
        SharedPreferences p = getSharedPreferences("browser", MODE_PRIVATE);
        String saved = p.getString("tabs", "");
        if (!saved.isEmpty()) for (String u : saved.split("\n", -1)) add(u);
        cur = p.getInt("cur", 0);
        open(getIntent());
        show(cur);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (open(i)) show(cur);
    }

    // link vindo de outro app: abre numa guia nova
    private boolean open(Intent i) {
        Uri d = i == null ? null : i.getData();
        if (d == null || !Intent.ACTION_VIEW.equals(i.getAction())) return false;
        if (!"http".equals(d.getScheme()) && !"https".equals(d.getScheme())) return false;
        add(d.toString());
        cur = tabs.size() - 1;
        return true;
    }

    private Tab add(String url) {
        Tab t = new Tab();
        t.s = session(t);
        t.url = url;
        t.pending = url.isEmpty() ? null : url;
        tabs.add(t);
        return t;
    }

    private Tab cur() { return tabs.get(cur); }

    private void show(int i) {
        if (tabs.isEmpty()) add("");
        cur = Math.max(0, Math.min(i, tabs.size() - 1));
        Tab t = cur();
        GeckoSession old = gv.getSession();
        if (old != t.s) {
            if (old != null) { gv.releaseSession(); old.setActive(false); }
            if (!t.s.isOpen() && !t.byPage) t.s.open(runtime); // guia aberta pelo site: o próprio Gecko abre a sessão
            gv.setSession(t.s);
        }
        if (t.s.isOpen()) t.s.setActive(true);
        if (t.pending != null) { t.s.loadUri(t.pending); t.pending = null; }
        push();
    }

    private void close(int i) {
        if (i < 0 || i >= tabs.size()) return;
        Tab t = tabs.remove(i);
        if (gv.getSession() == t.s) gv.releaseSession();
        t.s.close();
        show(i < cur ? cur - 1 : cur);
    }

    // estado da guia atual e lista de guias para a barra
    private void push() {
        if (!uiLoaded || tabs.isEmpty()) return;
        try {
            Tab c = cur();
            JSONArray ts = new JSONArray();
            for (Tab t : tabs) ts.put(new JSONObject().put("t", t.title).put("u", t.url));
            JSONObject o = new JSONObject().put("url", c.url).put("title", c.title).put("progress", c.progress)
                .put("back", c.back).put("fwd", c.fwd).put("tabs", ts).put("cur", cur);
            ui.evaluateJavascript("window.state && state(" + o + ")", null);
        } catch (Exception ignored) { }
    }

    private GeckoSession session(final Tab t) {
        final GeckoSession s = new GeckoSession();
        s.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public void onLocationChange(GeckoSession ss, String url, List<GeckoSession.PermissionDelegate.ContentPermission> perms, Boolean gesture) {
                t.url = url == null || url.startsWith("about:") ? "" : url;
                push();
            }
            @Override public void onCanGoBack(GeckoSession ss, boolean v) { t.back = v; push(); }
            @Override public void onCanGoForward(GeckoSession ss, boolean v) { t.fwd = v; push(); }
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession ss, LoadRequest r) {
                String sc = Uri.parse(r.uri).getScheme();
                if (sc == null || sc.matches("https?|about|data|blob|javascript|moz-extension|resource")) return GeckoResult.allow();
                external(r.uri); // tel:, mailto:, intent:, apps…
                return GeckoResult.deny();
            }
            // link com target=_blank ou window.open depois de um toque: guia nova
            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession ss, String uri) {
                Tab n = add("");
                n.byPage = true;
                n.url = uri.startsWith("about:") ? "" : uri;
                n.pending = null;
                cur = tabs.size() - 1;
                show(cur);
                return GeckoResult.fromValue(n.s);
            }
        });
        s.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override public void onPageStart(GeckoSession ss, String url) { t.progress = 5; push(); }
            @Override public void onProgressChange(GeckoSession ss, int p) { t.progress = p; push(); }
            @Override public void onPageStop(GeckoSession ss, boolean ok) { t.progress = 100; push(); }
        });
        s.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onTitleChange(GeckoSession ss, String title) { t.title = title == null ? "" : title; push(); }
            @Override public void onFullScreen(GeckoSession ss, boolean on) { setFullscreen(on); }
            @Override public void onCloseRequest(GeckoSession ss) { close(tabs.indexOf(t)); }
            @Override public void onExternalResponse(GeckoSession ss, WebResponse r) { download(r); }
            @Override public void onCrash(GeckoSession ss) { revive(t); }
            @Override public void onKill(GeckoSession ss) { revive(t); }
        });
        s.setPromptDelegate(new Prompts());
        s.setSelectionActionDelegate(new BasicSelectionActionDelegate(this)); // copiar, colar, selecionar tudo
        return s;
    }

    // a página travou ou o Android matou o processo dela: sessão nova no mesmo endereço
    private void revive(Tab t) {
        boolean isCur = gv.getSession() == t.s;
        if (isCur) gv.releaseSession();
        try { t.s.close(); } catch (Exception ignored) { }
        t.s = session(t);
        t.byPage = false;
        t.pending = t.url.isEmpty() ? null : t.url;
        if (isCur) show(cur);
    }

    private void setFullscreen(boolean on) {
        fullscreen = on;
        ui.setVisibility(on ? View.GONE : View.VISIBLE);
        ((FrameLayout.LayoutParams) gv.getLayoutParams()).bottomMargin = on ? 0 : barPx;
        gv.requestLayout();
        getWindow().getDecorView().setSystemUiVisibility(on
            ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
    }

    private void external(String url) {
        try {
            Intent i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            i.setComponent(null); // um site não escolhe tela interna de app nenhum
            i.setSelector(null);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(i); }
            catch (ActivityNotFoundException e) {
                String fb = i.getStringExtra("browser_fallback_url");
                if (fb != null && fb.matches("https?://.*")) cur().s.loadUri(fb); else toast(Q.s(this, "cant_open", "não deu pra abrir"));
            }
        } catch (Exception e) {
            toast(Q.s(this, "cant_open", "não deu pra abrir"));
        }
    }

    // download: o Gecko entrega o arquivo já com os cookies do site; vai para a pasta Downloads
    private void download(final WebResponse r) {
        final String cd = r.headers.get("Content-Disposition"), mime = r.headers.get("Content-Type");
        final String name = URLUtil.guessFileName(r.uri, cd, mime);
        if (Build.VERSION.SDK_INT < 29 || r.body == null) { toast(Q.s(this, "cant_open", "não deu pra abrir")); return; } // shortcut: Android 8–9 precisaria de permissão de armazenamento
        toast(Q.s(this, "br_download", "baixando…") + "\n" + name);
        r.setReadTimeoutMillis(120000);
        new Thread(new Runnable() { public void run() {
            Uri out = null;
            try (InputStream in = r.body) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                if (mime != null) v.put(MediaStore.MediaColumns.MIME_TYPE, mime.split(";")[0].trim());
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                out = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                try (OutputStream os = getContentResolver().openOutputStream(out)) {
                    byte[] buf = new byte[64 * 1024];
                    for (int n; (n = in.read(buf)) > 0; ) os.write(buf, 0, n);
                }
                v.clear();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(out, v, null, null);
                toast(Q.s(BrowserActivity.this, "br_saved", "salvo em downloads") + "\n" + name);
            } catch (Exception e) {
                if (out != null) try { getContentResolver().delete(out, null, null); } catch (Exception ignored) { } // não deixa arquivo pela metade
                toast(Q.s(BrowserActivity.this, "cant_open", "não deu pra abrir"));
            }
        } }).start();
    }

    private void toast(final String msg) {
        runOnUiThread(new Runnable() { public void run() { Toast.makeText(BrowserActivity.this, msg, Toast.LENGTH_LONG).show(); } });
    }

    @Override public void onBackPressed() {
        if (fullscreen) { cur().s.exitFullScreen(); return; }
        ui.evaluateJavascript("window.onBack && onBack()", r -> {
            if ("true".equals(r)) return; // a barra fechou um painel
            if (cur().back) cur().s.goBack(); else moveTaskToBack(true); // as guias continuam abertas
        });
    }

    @Override protected void onStart() { super.onStart(); if (!tabs.isEmpty()) cur().s.setActive(true); }
    @Override protected void onStop() { if (!tabs.isEmpty()) cur().s.setActive(false); super.onStop(); }

    @Override protected void onPause() {
        super.onPause();
        ArrayList<String> us = new ArrayList<>();
        for (Tab t : tabs) us.add(t.url.matches("https?://.*") ? t.url : "");
        getSharedPreferences("browser", MODE_PRIVATE).edit().putString("tabs", TextUtils.join("\n", us)).putInt("cur", cur).apply();
    }

    @Override protected void onDestroy() {
        gv.releaseSession();
        for (Tab t : tabs) try { t.s.close(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FILE || fileResult == null) return;
        ArrayList<Uri> uris = new ArrayList<>();
        if (res == RESULT_OK && data != null) {
            if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
        }
        fileResult.complete(uris.isEmpty() ? filePrompt.dismiss() : filePrompt.confirm(this, uris.toArray(new Uri[0])));
        fileResult = null;
        filePrompt = null;
    }

    class Bridge {
        private void ui(Runnable r) { runOnUiThread(r); }
        @JavascriptInterface public void go(final String url) { ui(() -> { cur().pending = null; cur().s.loadUri(url); }); }
        @JavascriptInterface public void back() { ui(() -> cur().s.goBack()); }
        @JavascriptInterface public void forward() { ui(() -> cur().s.goForward()); }
        @JavascriptInterface public void reload() { ui(() -> cur().s.reload()); }
        @JavascriptInterface public void stop() { ui(() -> cur().s.stop()); }
        @JavascriptInterface public void full(final boolean on) {
            ui(() -> { ViewGroup.LayoutParams lp = ui.getLayoutParams(); lp.height = on ? -1 : barPx; ui.setLayoutParams(lp); });
        }
        @JavascriptInterface public void tab(final int i) { ui(() -> show(i)); }
        @JavascriptInterface public void newTab() { ui(() -> { add(""); show(tabs.size() - 1); }); }
        @JavascriptInterface public void close(final int i) { ui(() -> BrowserActivity.this.close(i)); }
        @JavascriptInterface public void share() {
            ui(() -> {
                if (cur().url.isEmpty()) return;
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, cur().url).putExtra(Intent.EXTRA_SUBJECT, cur().title), null));
            });
        }
        // foco pro campo de endereço (guia nova): o teclado só abre sozinho se o Android souber que a barra tem foco
        @JavascriptInterface public void keyboard() {
            ui.postDelayed(() -> { ui.requestFocus(); getSystemService(InputMethodManager.class).showSoftInput(ui, 0); }, 150);
        }
        @JavascriptInterface public void haptic(String kind) { Q.haptic(BrowserActivity.this, kind); }
    }

    // Diálogos que as páginas pedem (alert, confirm, prompt, <select>, data, arquivo). O GeckoView não traz interface pronta.
    class Prompts implements GeckoSession.PromptDelegate {
        private AlertDialog.Builder dialog(BasePrompt p, String msg) {
            AlertDialog.Builder b = new AlertDialog.Builder(BrowserActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
            if (p.title != null && !p.title.isEmpty()) b.setTitle(p.title);
            if (msg != null && !msg.isEmpty()) b.setMessage(msg);
            return b;
        }
        // fechar o diálogo sem escolher = cancelar (a página sempre recebe uma resposta)
        private GeckoResult<PromptResponse> show(android.app.Dialog d, final GeckoResult<PromptResponse> r, final BasePrompt p) {
            d.setOnDismissListener(x -> { if (!p.isComplete()) r.complete(p.dismiss()); });
            d.show();
            return r;
        }

        @Override public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            return show(dialog(p, p.message).setPositiveButton(android.R.string.ok, null).create(), r, p);
        }
        @Override public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            return show(dialog(p, p.message)
                .setPositiveButton(android.R.string.ok, (d, w) -> r.complete(p.confirm(ButtonPrompt.Type.POSITIVE)))
                .setNegativeButton(android.R.string.cancel, (d, w) -> r.complete(p.confirm(ButtonPrompt.Type.NEGATIVE))).create(), r, p);
        }
        @Override public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            final EditText in = new EditText(BrowserActivity.this);
            in.setText(p.defaultValue);
            return show(dialog(p, p.message).setView(in)
                .setPositiveButton(android.R.string.ok, (d, w) -> r.complete(p.confirm(in.getText().toString())))
                .setNegativeButton(android.R.string.cancel, null).create(), r, p);
        }
        @Override public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            final ArrayList<ChoicePrompt.Choice> list = new ArrayList<>();
            flatten(p.choices, list);
            CharSequence[] labels = new CharSequence[list.size()];
            boolean[] checked = new boolean[list.size()];
            for (int i = 0; i < labels.length; i++) { labels[i] = list.get(i).label; checked[i] = list.get(i).selected; }
            AlertDialog.Builder b = dialog(p, null);
            if (p.type == ChoicePrompt.Type.MULTIPLE) {
                b.setMultiChoiceItems(labels, checked, (d, i, on) -> checked[i] = on)
                 .setPositiveButton(android.R.string.ok, (d, w) -> {
                     ArrayList<String> ids = new ArrayList<>();
                     for (int i = 0; i < checked.length; i++) if (checked[i]) ids.add(list.get(i).id);
                     r.complete(p.confirm(ids.toArray(new String[0])));
                 });
            } else {
                b.setItems(labels, (d, i) -> r.complete(p.confirm(list.get(i))));
            }
            return show(b.create(), r, p);
        }
        private void flatten(ChoicePrompt.Choice[] cs, ArrayList<ChoicePrompt.Choice> out) { // grupos (<optgroup>) viram itens soltos
            if (cs == null) return;
            for (ChoicePrompt.Choice c : cs) {
                if (c.items != null) flatten(c.items, out);
                else if (!c.separator && !c.disabled) out.add(c);
            }
        }
        @Override public GeckoResult<PromptResponse> onDateTimePrompt(GeckoSession s, DateTimePrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            java.util.Calendar now = java.util.Calendar.getInstance();
            String v = p.defaultValue == null ? "" : p.defaultValue;
            if (p.type == DateTimePrompt.Type.DATE) {
                int y = now.get(java.util.Calendar.YEAR), m = now.get(java.util.Calendar.MONTH), d = now.get(java.util.Calendar.DAY_OF_MONTH);
                if (v.matches("\\d{4}-\\d{2}-\\d{2}")) { y = Integer.parseInt(v.substring(0, 4)); m = Integer.parseInt(v.substring(5, 7)) - 1; d = Integer.parseInt(v.substring(8)); }
                return show(new DatePickerDialog(BrowserActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
                    (dp, yy, mm, dd) -> r.complete(p.confirm(String.format(java.util.Locale.US, "%04d-%02d-%02d", yy, mm + 1, dd))), y, m, d), r, p);
            }
            if (p.type == DateTimePrompt.Type.TIME) {
                int h = now.get(java.util.Calendar.HOUR_OF_DAY), mi = now.get(java.util.Calendar.MINUTE);
                if (v.matches("\\d{2}:\\d{2}.*")) { h = Integer.parseInt(v.substring(0, 2)); mi = Integer.parseInt(v.substring(3, 5)); }
                return show(new TimePickerDialog(BrowserActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
                    (tp, hh, mm) -> r.complete(p.confirm(String.format(java.util.Locale.US, "%02d:%02d", hh, mm))), h, mi,
                    android.text.format.DateFormat.is24HourFormat(BrowserActivity.this)), r, p);
            }
            return GeckoResult.fromValue(p.dismiss()); // shortcut: mês, semana e data+hora ainda não têm seletor
        }
        @Override public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s, FilePrompt p) {
            if (fileResult != null) return GeckoResult.fromValue(p.dismiss());
            Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(p.mimeTypes != null && p.mimeTypes.length == 1 && p.mimeTypes[0].contains("/") ? p.mimeTypes[0] : "*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.type == FilePrompt.Type.MULTIPLE);
            try {
                fileResult = new GeckoResult<>();
                filePrompt = p;
                startActivityForResult(i, REQ_FILE);
                return fileResult;
            } catch (Exception e) {
                fileResult = null;
                filePrompt = null;
                return GeckoResult.fromValue(p.dismiss());
            }
        }
        // "sair desta página?" e "reenviar formulário?": deixa seguir, a página não prende ninguém
        @Override public GeckoResult<PromptResponse> onBeforeUnloadPrompt(GeckoSession s, BeforeUnloadPrompt p) { return GeckoResult.fromValue(p.confirm(AllowOrDeny.ALLOW)); }
        @Override public GeckoResult<PromptResponse> onRepostConfirmPrompt(GeckoSession s, RepostConfirmPrompt p) { return GeckoResult.fromValue(p.confirm(AllowOrDeny.ALLOW)); }
    }
}
