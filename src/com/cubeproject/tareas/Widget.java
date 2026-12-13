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
    static final String TOGGLE = "com.cubeproject.tareas.TOGGLE", PAGE = "com.cubeproject.tareas.PAGE";
    
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("widget", Context.MODE_PRIVATE); }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }

    // Tocar la casilla de una tarea: se marca/desmarca en tareas.json (lo mismo que hace la app) y se redibuja
    @Override
    public void onReceive(Context c, Intent in) {
        if (TOGGLE.equals(in.getAction())) { toggle(c, in.getStringExtra("k")); return; }
        if (PAGE.equals(in.getAction())) {
            int id = in.getIntExtra("id", 0);
            SharedPreferences p = prefs(c);
            p.edit().putInt("off" + id, Math.max(0, p.getInt("off" + id, 0) + in.getIntExtra("d", 0))).apply();
            draw(c, AppWidgetManager.getInstance(c), id);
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
        for (int id : ids) e.remove("mode" + id).remove("n" + id).remove("off" + id);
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
        v.setTextColor(R.id.title, done ? muted : red ? warn : fg);
        v.setTextViewText(R.id.side, t.optString("dl", ""));
        v.setTextColor(R.id.side, warn);
        // Casilla como en la app (roja si es el día límite y no está hecha); tocar la fila la marca
        v.setImageViewResource(R.id.box, done ? R.drawable.box_on : R.drawable.box_off);
        v.setInt(R.id.box, "setColorFilter", done ? accent : red ? warn : fg);
        return v;
    }

    static final int ROW_DP = 30, TOP_DP = 4 + 26 + 5 + 4; // alto de fila y de cabecera+separador+márgenes

    // Cuántas filas caben según el alto que el launcher da al widget
    static int rowsFit(AppWidgetManager m, int id) {
        android.os.Bundle o = m.getAppWidgetOptions(id);
        int h = o != null ? o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) : 0;
        if (h <= 0) h = 110;
        return Math.max(1, Math.min(20, (h - TOP_DP) / ROW_DP));
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle o) { draw(c, m, id); }

    static void draw(Context c, AppWidgetManager m, int id) {
        JSONObject d = data(c);
        int[] k = colors(d);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(android.R.id.background, "setBackgroundColor", k[0]);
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

        // Página: las filas que caben, desde el desplazamiento guardado
        JSONArray items = items(c, id, d);
        int per = rowsFit(m, id), total = items.length();
        int maxOff = Math.max(0, total - per);
        int off = Math.max(0, Math.min(maxOff, prefs(c).getInt("off" + id, 0)));
        v.removeAllViews(R.id.rows);
        for (int i = off; i < Math.min(total, off + per); i++) {
            JSONObject t = items.optJSONObject(i);
            RemoteViews r = row(c, t != null ? t : new JSONObject(), k);
            Intent tg = new Intent(c, Widget.class).setAction(TOGGLE).putExtra("k", t != null ? t.optString("k") : "")
                .setData(Uri.parse("semana://toggle/" + id + "/" + i));
            r.setOnClickPendingIntent(R.id.row, PendingIntent.getBroadcast(c, 0, tg, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            v.addView(R.id.rows, r);
        }
        v.setViewVisibility(R.id.empty, total == 0 ? android.view.View.VISIBLE : android.view.View.GONE);

        // Flechas solo si no caben todas; la que no lleva a ningún sitio, apagada
        boolean paged = total > per;
        int vis = paged ? android.view.View.VISIBLE : android.view.View.GONE;
        v.setViewVisibility(R.id.up, vis);
        v.setViewVisibility(R.id.down, vis);
        v.setViewVisibility(R.id.page, vis);
        if (paged) {
            v.setTextViewText(R.id.page, (off + 1) + "-" + Math.min(total, off + per) + "/" + total);
            v.setInt(R.id.up, "setColorFilter", k[1]);
            v.setInt(R.id.down, "setColorFilter", k[1]);
            v.setInt(R.id.up, "setImageAlpha", off > 0 ? 255 : 70);
            v.setInt(R.id.down, "setImageAlpha", off < maxOff ? 255 : 70);
            v.setOnClickPendingIntent(R.id.up, page(c, id, -per));
            v.setOnClickPendingIntent(R.id.down, page(c, id, per));
        }

        PendingIntent open = PendingIntent.getActivity(c, 0,
            new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(android.R.id.background, open);
        v.setOnClickPendingIntent(R.id.head, open);
        m.updateAppWidget(id, v);
    }

    private static PendingIntent page(Context c, int id, int delta) {
        Intent in = new Intent(c, Widget.class).setAction(PAGE).putExtra("id", id).putExtra("d", delta)
            .setData(Uri.parse("semana://page/" + id + "/" + (delta > 0 ? "down" : "up")));
        return PendingIntent.getBroadcast(c, 0, in, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
