package com.cubeproject.tareas;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Environment;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

// Al abrir la app mira la última release de GitHub; si es más nueva, ofrece descargarla e instalarla.
class Updater {
    private static final String LATEST = "https://api.github.com/repos/Sankeyr3/semana/releases/latest";

    static void check(Activity a) {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(LATEST).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                if (c.getResponseCode() != 200) return;
                JSONObject r = new JSONObject(read(c.getInputStream()));
                String tag = r.optString("tag_name", "").replaceFirst("^[vV]", "");
                String cur = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
                if (compare(tag, cur) <= 0) return;
                JSONArray assets = r.optJSONArray("assets");
                String url = null;
                for (int i = 0; assets != null && i < assets.length(); i++) {
                    JSONObject as = assets.getJSONObject(i);
                    if (as.optString("name").endsWith(".apk")) { url = as.optString("browser_download_url"); break; }
                }
                if (url == null) return;
                final String apk = url;
                a.runOnUiThread(() -> {
                    if (a.isFinishing()) return;
                    new AlertDialog.Builder(a)
                        .setTitle("Nueva versión " + tag)
                        .setPositiveButton("Actualizar", (d, w) -> download(a, apk, tag))
                        .setNegativeButton("Más tarde", null)
                        .show();
                });
            } catch (Exception ignored) {}
        }).start();
    }

    private static void download(Activity a, String url, String tag) {
        DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url))
            .setTitle("Semana " + tag)
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, "Semana-" + tag + ".apk");
        final long id = dm.enqueue(req);
        Toast.makeText(a, "Descargando…", Toast.LENGTH_SHORT).show();
        BroadcastReceiver done = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent in) {
                if (in.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return;
                try { a.unregisterReceiver(this); } catch (Exception ignored) {}
                Uri uri = dm.getUriForDownloadedFile(id);
                if (uri == null) { Toast.makeText(a, "No se pudo descargar", Toast.LENGTH_SHORT).show(); return; }
                Intent inst = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                try { a.startActivity(inst); } catch (Exception e) { Toast.makeText(a, "No se pudo instalar", Toast.LENGTH_SHORT).show(); }
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (android.os.Build.VERSION.SDK_INT >= 33) a.registerReceiver(done, f, Context.RECEIVER_EXPORTED);
        else a.registerReceiver(done, f);
    }

    // 1.10.0 > 1.9.5
    static int compare(String x, String y) {
        String[] a = x.split("\\."), b = y.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int p = i < a.length ? num(a[i]) : 0, q = i < b.length ? num(b[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.replaceAll("\\D.*", "")); } catch (Exception e) { return 0; }
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }
}
