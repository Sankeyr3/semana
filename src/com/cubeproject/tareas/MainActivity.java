package com.cubeproject.tareas;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private WebView web;
    // Tarea recibida por enlace, esperando a que la web la recoja con takeLink()
    private volatile String link;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Store(), "AndroidStore");
        setContentView(web);
        Alarms.channel(this);
        link = linkOf(getIntent());
        web.loadUrl("file:///android_asset/index.html");
        Updater.check(this);
    }

    // Si se marcó algo desde el widget mientras la app estaba en segundo plano, recarga los datos
    @Override
    protected void onResume() {
        super.onResume();
        if (Widget.prefs(this).getBoolean("dirty", false)) {
            Widget.prefs(this).edit().putBoolean("dirty", false).apply();
            web.evaluateJavascript("window.reloadState && window.reloadState()", null);
        }
    }

    // Enlace tocado con la app ya abierta
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String l = linkOf(i);
        if (l == null) return;
        link = l;
        web.evaluateJavascript("window.checkLink && window.checkLink()", null);
    }

    // semana://add?j={...}  o  https://sankeyr3.github.io/semana/add/#{...}
    private static String linkOf(Intent i) {
        Uri u = i == null ? null : i.getData();
        if (u == null) return null;
        String j = u.getQueryParameter("j");
        return j != null ? j : u.getFragment();
    }

    @Override
    public void onBackPressed() {
        // La web decide: si hay un panel abierto lo cierra; si no, salimos.
        web.evaluateJavascript("window.handleBack ? window.handleBack() : false", value -> {
            if (!"true".equals(value)) MainActivity.super.onBackPressed();
        });
    }

    class Store {
        private File file() { return new File(getFilesDir(), "tareas.json"); }

        @JavascriptInterface
        public String load() {
            File f = file();
            if (!f.exists()) return "";
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[(int) f.length()];
                int off = 0;
                while (off < buf.length) {
                    int n = in.read(buf, off, buf.length - off);
                    if (n < 0) break;
                    off += n;
                }
                return new String(buf, 0, off, StandardCharsets.UTF_8);
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void setBar(String color, boolean lightBg) {
            runOnUiThread(() -> {
                try {
                    int c = Color.parseColor(color);
                    getWindow().setStatusBarColor(c);
                    getWindow().setNavigationBarColor(c);
                    View d = getWindow().getDecorView();
                    int f = d.getSystemUiVisibility();
                    int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (android.os.Build.VERSION.SDK_INT >= 26) light |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    f = lightBg ? (f | light) : (f & ~light);
                    d.setSystemUiVisibility(f);
                    web.setBackgroundColor(c);
                } catch (Exception ignored) {}
            });
        }

        // Lista de avisos [{at, title, text}] calculada en la web
        @JavascriptInterface
        public void setAlarms(String json) { Alarms.schedule(MainActivity.this, json); }

        // Pide permiso de notificaciones (Android 13+) la primera vez que se activa un aviso
        @JavascriptInterface
        public void askNotify() {
            runOnUiThread(() -> {
                if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
            });
        }

        // Datos ya calculados para el widget de la pantalla de inicio
        @JavascriptInterface
        public String takeLink() {
            String l = link;
            link = null;
            return l == null ? "" : l;
        }

        @JavascriptInterface
        public void setWidget(String json) { Widget.save(MainActivity.this, json); }

        // Añadir el widget a la pantalla de inicio desde la app (mode: "today" o "pend")
        @JavascriptInterface
        public boolean pinWidget(String mode) {
            if (android.os.Build.VERSION.SDK_INT < 26) return false;
            android.appwidget.AppWidgetManager m = getSystemService(android.appwidget.AppWidgetManager.class);
            if (m == null || !m.isRequestPinAppWidgetSupported()) return false;
            int mut = android.os.Build.VERSION.SDK_INT >= 31 ? android.app.PendingIntent.FLAG_MUTABLE : 0;
            android.app.PendingIntent cb = android.app.PendingIntent.getBroadcast(MainActivity.this, "pend".equals(mode) ? 2 : 1,
                new android.content.Intent(MainActivity.this, Widget.class).setAction(Widget.PINNED).putExtra("mode", mode),
                mut | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
            return m.requestPinAppWidget(new android.content.ComponentName(MainActivity.this, Widget.class), null, cb);
        }

        @JavascriptInterface
        public boolean save(String json) {
            File tmp = new File(getFilesDir(), "tareas.json.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            } catch (Exception e) {
                return false;
            }
            return tmp.renameTo(file());
        }
    }
}
