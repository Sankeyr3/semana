package com.cubeproject.tareas;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.view.View;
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
    private static final int[] ROW = {R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5, R.id.r6, R.id.r7, R.id.r8, R.id.r9};
    private static final int[] TXT = {R.id.t0, R.id.t1, R.id.t2, R.id.t3, R.id.t4, R.id.t5, R.id.t6, R.id.t7, R.id.t8, R.id.t9};
    private static final int[] BOX = {R.id.c0, R.id.c1, R.id.c2, R.id.c3, R.id.c4, R.id.c5, R.id.c6, R.id.c7, R.id.c8, R.id.c9};
    static final String TOGGLE = "com.cubeproject.tareas.TOGGLE";
    private static final int[] SIDE = {R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6, R.id.d7, R.id.d8, R.id.d9};

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("widget", Context.MODE_PRIVATE); }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }

    // Tocar la casilla de una tarea: se marca/desmarca en tareas.json (lo mismo que hace la app) y se redibuja
    @Override
    public void onReceive(Context c, Intent in) {
        if (TOGGLE.equals(in.getAction())) { toggle(c, in.getStringExtra("k")); return; }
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
        for (int id : ids) e.remove("mode" + id).remove("n" + id);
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

    private static JSONObject data(Context c) {
        File f = new File(c.getFilesDir(), "widget.json");
        if (!f.exists()) return new JSONObject();
        try { return new JSONObject(read(f)); } catch (Exception e) { return new JSONObject(); }
    }

    private static int col(JSONObject cs, String k, String def) {
        try { return Color.parseColor(cs.optString(k, def)); } catch (Exception e) { return Color.parseColor(def); }
    }

    static void draw(Context c, AppWidgetManager m, int id) {
        SharedPreferences p = prefs(c);
        String mode = p.getString("mode" + id, "today");
        int n = Math.max(1, Math.min(MAX, p.getInt("n" + id, 5)));
        JSONObject d = data(c), cs = d.optJSONObject("colors");
        if (cs == null) cs = new JSONObject();
        int bg = col(cs, "bg", "#ffffff"), fg = col(cs, "fg", "#000000"), muted = col(cs, "muted", "#777777"),
            warn = col(cs, "warn", "#d32f2f"), time = col(cs, "time", "#e08e00"),
            accent = col(cs, "accent", "#000000");

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(android.R.id.background, "setBackgroundColor", bg);
        v.setTextColor(R.id.head, muted);
        v.setTextColor(R.id.more, muted);

        JSONArray list;
        String empty;
        boolean today = !"pend".equals(mode);
        if (today) {
            String key = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            JSONObject days = d.optJSONObject("days");
            list = days != null ? days.optJSONArray(key) : null;
            v.setTextViewText(R.id.head, "hoy · " + new SimpleDateFormat("EEE d MMM", new Locale("es", "ES")).format(new Date()));
            empty = "libre";
            n = MAX;
        } else {
            list = d.optJSONArray("pend");
            int left = 0;
            for (int i = 0; list != null && i < list.length(); i++) if (!list.optJSONObject(i).optBoolean("done")) left++;
            v.setTextViewText(R.id.head, "pendientes (" + left + ")");
            empty = "nada pendiente";
        }
        if (list == null) list = new JSONArray();

        int shown = Math.min(n, list.length());
        for (int i = 0; i < MAX; i++) {
            if (i >= Math.max(shown, 1)) { v.setViewVisibility(ROW[i], View.GONE); continue; }
            v.setViewVisibility(ROW[i], View.VISIBLE);
            if (shown == 0) {
                v.setTextViewText(TXT[i], empty); v.setTextColor(TXT[i], muted); v.setTextViewText(SIDE[i], "");
                v.setViewVisibility(BOX[i], View.GONE);
                continue;
            }
            JSONObject t = list.optJSONObject(i);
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
            v.setTextViewText(TXT[i], s);
            v.setTextColor(TXT[i], done ? muted : red ? warn : fg);
            v.setTextViewText(SIDE[i], t.optString("dl", ""));
            v.setTextColor(SIDE[i], warn);
            // Casilla: como en la app (roja si es el día límite y no está hecha)
            v.setViewVisibility(BOX[i], View.VISIBLE);
            v.setImageViewResource(BOX[i], done ? R.drawable.box_on : R.drawable.box_off);
            v.setInt(BOX[i], "setColorFilter", done ? accent : red ? warn : fg);
            Intent tg = new Intent(c, Widget.class).setAction(TOGGLE).putExtra("k", t.optString("k"));
            v.setOnClickPendingIntent(BOX[i], PendingIntent.getBroadcast(c, id * 100 + i, tg,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }
        int rest = list.length() - shown;
        v.setViewVisibility(R.id.more, rest > 0 ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.more, "+" + rest + " más");

        PendingIntent open = PendingIntent.getActivity(c, 0,
            new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(android.R.id.background, open);
        m.updateAppWidget(id, v);
    }
}
