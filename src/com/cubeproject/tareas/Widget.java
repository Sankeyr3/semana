package com.cubeproject.tareas;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

// Widget de la pantalla de inicio: las tareas de hoy o las primeras X pendientes (lo eliges al ponerlo).
// Los datos los calcula la web y los deja en widget.json cada vez que guarda.
public class Widget extends AppWidgetProvider {
    static final int MAX = 10;
    static final String TOGGLE = "com.cubeproject.tareas.TOGGLE";
    static final String PINNED = "com.cubeproject.tareas.PINNED";
    
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("widget", Context.MODE_PRIVATE); }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }

    // Tocar la casilla de una tarea: se marca/desmarca en tareas.json (lo mismo que hace la app) y se redibuja
    @Override
    public void onReceive(Context c, Intent in) {
        if (TOGGLE.equals(in.getAction())) { toggle(c, in.getStringExtra("k")); return; }
        if (PINNED.equals(in.getAction())) {
            // Widget añadido desde los ajustes de la app: se le pone el modo elegido (salvo que ya se configurara)
            int id = in.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID && !prefs(c).contains("mode" + id)) {
                prefs(c).edit().putString("mode" + id, in.getStringExtra("mode")).putInt("n" + id, 0).commit();
                draw(c, AppWidgetManager.getInstance(c), id);
            }
            return;
        }
        super.onReceive(c, in);
    }

    private static synchronized void toggle(Context c, String k) {
        if (k == null) return;
        try {
            File sf = new File(c.getFilesDir(), "tareas.json");
            JSONObject st = new JSONObject(read(sf));
            JSONObject done = obj(st, "done"), failed = obj(st, "failed"), at = obj(st, "doneAt");
            boolean now = !done.has(k);
            if (now) { done.put(k, 1); failed.remove(k); at.put(k, new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date())); }
            else { done.remove(k); at.remove(k); }
            write(new File(c.getFilesDir(), "tareas.json"), st.toString());
            // Ajusta lo que ve el widget hasta que la app lo vuelva a calcular
            JSONObject d = data(c);
            JSONObject days = d.optJSONObject("days");
            if (days != null) for (java.util.Iterator<String> it = days.keys(); it.hasNext(); ) mark(days.optJSONArray(it.next()), k, now);
            mark(d.optJSONArray("pend"), k, now);
            write(new File(c.getFilesDir(), "widget.json"), d.toString());
            prefs(c).edit().putBoolean("dirty", true).apply(); // la app recarga al volver a abrirse
        } catch (Exception ignored) {}
        refreshAll(c);
    }

    private static JSONObject obj(JSONObject st, String name) throws Exception {
        JSONObject o = st.optJSONObject(name);
        if (o == null) { o = new JSONObject(); st.put(name, o); }
        return o;
    }

    private static void mark(JSONArray a, String k, boolean done) throws Exception {
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject t = a.getJSONObject(i);
            if (k.equals(t.optString("k"))) t.put("done", done);
        }
    }

    private static String read(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            return new String(b, 0, off, StandardCharsets.UTF_8);
        }
    }

    private static void write(File f, String s) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(s.getBytes(StandardCharsets.UTF_8)); out.getFD().sync(); }
        if (!tmp.renameTo(f)) throw new Exception("rename");
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int id : ids) e.remove("mode" + id).remove("n" + id).remove("rh" + id).remove("h" + id);
        e.apply();
    }

    static synchronized void save(Context c, String json) {
        try { write(new File(c.getFilesDir(), "widget.json"), json); } catch (Exception ignored) {}
        refreshAll(c);
    }

    static void refreshAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, Widget.class))) draw(c, m, id);
    }

    static JSONObject data(Context c) {
        File f = new File(c.getFilesDir(), "widget.json");
        if (!f.exists()) return new JSONObject();
        try { return new JSONObject(read(f)); } catch (Exception e) { return new JSONObject(); }
    }

    private static int col(JSONObject cs, String k, String def) {
        try { return Color.parseColor(cs.optString(k, def)); } catch (Exception e) { return Color.parseColor(def); }
    }

    static int[] colors(JSONObject d) {
        JSONObject cs = d.optJSONObject("colors");
        if (cs == null) cs = new JSONObject();
        // bg, fg, muted, warn, time, accent, line
        return new int[]{col(cs, "bg", "#ffffff"), col(cs, "fg", "#000000"), col(cs, "muted", "#777777"),
            col(cs, "warn", "#d32f2f"), col(cs, "time", "#e08e00"), col(cs, "accent", "#000000"), col(cs, "line", "#cccccc")};
    }

    static boolean isToday(Context c, int id) { return !"pend".equals(prefs(c).getString("mode" + id, "today")); }

    // Lo que enseña un widget: las tareas de hoy, o las primeras n pendientes (0 = todas)
    static JSONArray items(Context c, int id, JSONObject d) {
        JSONArray list;
        if (isToday(c, id)) {
            JSONObject days = d.optJSONObject("days");
            list = days != null ? days.optJSONArray(new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date())) : null;
            return list != null ? list : new JSONArray();
        }
        list = d.optJSONArray("pend");
        if (list == null) return new JSONArray();
        int n = prefs(c).getInt("n" + id, 0);
        if (n <= 0 || n >= list.length()) return list;
        JSONArray out = new JSONArray();
        for (int i = 0; i < n; i++) out.put(list.opt(i));
        return out;
    }

    static RemoteViews row(Context c, JSONObject t, int[] k) {
        int fg = k[1], muted = k[2], warn = k[3], time = k[4], accent = k[5];
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_row);
        boolean done = t.optBoolean("done"), red = t.optBoolean("red");
        SpannableStringBuilder s = new SpannableStringBuilder();
        String tm = t.optString("time", "");
        if (!tm.isEmpty()) {
            s.append(tm).append(' ');
            s.setSpan(new ForegroundColorSpan(done ? muted : time), 0, tm.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int st = s.length();
        s.append(t.optString("title"));
        if (done) s.setSpan(new StrikethroughSpan(), st, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        v.setTextViewText(R.id.title, s);
        // Las del día límite siguen en rojo aunque estén hechas (tachadas y algo más tenues, como en la app)
        v.setTextColor(R.id.title, red ? (done ? (warn & 0x00ffffff) | 0x8c000000 : warn) : done ? muted : col(t, "c", String.format("#%06x", fg & 0xffffff)));
        v.setTextViewText(R.id.side, t.optString("dl", ""));
        v.setTextColor(R.id.side, warn);
        // Casilla como en la app (roja si es el día límite y no está hecha); tocar la fila la marca
        v.setImageViewResource(R.id.box, done ? R.drawable.box_on : R.drawable.box_off);
        v.setInt(R.id.box, "setColorFilter", done ? accent : red ? warn : fg);
        return v;
    }

    
    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle o) { draw(c, m, id); }

    // Alto del widget en dp según el launcher (el mayor de los que informa)
    static int heightDp(AppWidgetManager m, int id) {
        android.os.Bundle o = m.getAppWidgetOptions(id);
        if (o == null) return 0;
        int h = Math.max(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0));
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            java.util.ArrayList<android.util.SizeF> sz = o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            if (sz != null) for (android.util.SizeF f : sz) h = Math.max(h, (int) f.getHeight());
        }
        return h;
    }

    static void draw(Context c, AppWidgetManager m, int id) {
        // Filas enteras que caben bajo la cabecera (8 márgenes + 26 cabecera + 5 separador); cada fila
        // se estira un poco para que entre todas llenen el hueco justo, sin pie vacío ni fila cortada
        // Si el launcher aún no ha informado el tamaño (p. ej. tras reiniciar), se usa el último conocido
        int h = heightDp(m, id);
        if (h > 0) prefs(c).edit().putInt("h" + id, h).commit();
        else h = prefs(c).getInt("h" + id, 0);
        int avail = h - 2 - 8 - 26 - 5; // 2 = borde
        int rows = avail >= 30 ? avail / 30 : 0;
        prefs(c).edit().putFloat("rh" + id, rows > 0 ? (float) avail / rows : 30f).commit();
        m.updateAppWidget(id, build(c, id, data(c), rows));
        m.notifyAppWidgetViewDataChanged(id, R.id.list);
    }

    // rows = filas que se ven (para el +N); la lista ocupa todo el hueco bajo la cabecera
    static RemoteViews build(Context c, int id, JSONObject d, int rows) {
        int[] k = colors(d);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(android.R.id.background, "setBackgroundColor", k[6]); // borde
        v.setInt(R.id.inner, "setBackgroundColor", k[0]);
        v.setTextColor(R.id.head, k[2]);
        v.setTextColor(R.id.page, k[2]);
        v.setTextColor(R.id.empty, k[2]);
        v.setInt(R.id.sep, "setBackgroundColor", k[6]);
        if (isToday(c, id)) {
            v.setTextViewText(R.id.head, "hoy · " + new SimpleDateFormat("EEE d MMM", new Locale("es", "ES")).format(new Date()));
            v.setTextViewText(R.id.empty, "libre");
        } else {
            JSONArray list = d.optJSONArray("pend");
            int left = 0;
            for (int i = 0; list != null && i < list.length(); i++) if (!list.optJSONObject(i).optBoolean("done")) left++;
            v.setTextViewText(R.id.head, "pendientes (" + left + ")");
            v.setTextViewText(R.id.empty, "nada pendiente");
        }

        // Lista: se ven las filas que caben enteras; si hay más, se desliza
        int total = items(c, id, d).length();
        Intent svc = new Intent(c, WidgetService.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        svc.setData(Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
        v.setRemoteAdapter(R.id.list, svc);
        v.setEmptyView(R.id.list, R.id.empty);
        int mut = android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
        v.setPendingIntentTemplate(R.id.list, PendingIntent.getBroadcast(c, id,
            new Intent(c, Widget.class).setAction(TOGGLE), mut | PendingIntent.FLAG_UPDATE_CURRENT));

        // Si hay más de las que se ven: "+N" arriba a la derecha
        boolean more = rows > 0 && total > rows;
        v.setViewVisibility(R.id.page, more ? android.view.View.VISIBLE : android.view.View.GONE);
        v.setTextViewText(R.id.page, "+" + (total - rows));

        PendingIntent open = PendingIntent.getActivity(c, 0,
            new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(android.R.id.background, open);
        v.setOnClickPendingIntent(R.id.head, open);
        v.setOnClickPendingIntent(R.id.empty, open);
        return v;
    }
}
