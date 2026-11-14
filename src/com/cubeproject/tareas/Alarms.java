package com.cubeproject.tareas;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

// Avisos de tareas: la web manda la lista [{at, title, text}] y aquí se programan con AlarmManager.
// La lista se guarda para reprogramar tras reiniciar el móvil.
final class Alarms {
    static final String CHANNEL = "avisos";
    private static final String PREFS = "alarms";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Avisos de tareas", NotificationManager.IMPORTANCE_HIGH);
        ch.enableVibration(true);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    private static PendingIntent pi(Context c, int code, String title, String text, int flags) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction("com.cubeproject.tareas.AVISO");
        if (title != null) i.putExtra("title", title).putExtra("text", text).putExtra("id", code);
        return PendingIntent.getBroadcast(c, code, i, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    static synchronized void schedule(Context c, String json) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        SharedPreferences p = prefs(c);
        int old = p.getInt("count", 0);
        for (int k = 0; k < old; k++) {
            PendingIntent x = pi(c, k, null, null, PendingIntent.FLAG_NO_CREATE);
            if (x != null) { am.cancel(x); x.cancel(); }
        }
        int n = 0;
        long now = System.currentTimeMillis();
        try {
            JSONArray a = new JSONArray(json);
            boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            for (int k = 0; k < a.length() && n < 300; k++) {
                JSONObject o = a.getJSONObject(k);
                long at = o.getLong("at");
                if (at <= now) continue;
                PendingIntent x = pi(c, n++, o.optString("title"), o.optString("text"), PendingIntent.FLAG_UPDATE_CURRENT);
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, x);
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, x);
            }
        } catch (Exception ignored) {}
        p.edit().putInt("count", n).putString("json", json).apply();
    }
}
