package com.cubeproject.tareas;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import org.json.JSONArray;
import org.json.JSONObject;

// Filas de la lista deslizable del widget
public class WidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent in) {
        return new Factory(getApplicationContext(), in.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0));
    }

    static class Factory implements RemoteViewsFactory {
        private final Context c;
        private final int id;
        private JSONArray items = new JSONArray();
        private int[] colors;
        private float rowH = 30f;

        Factory(Context c, int id) { this.c = c; this.id = id; }

        @Override public void onCreate() {}
        @Override public void onDestroy() {}

        @Override
        public void onDataSetChanged() {
            JSONObject d = Widget.data(c);
            items = Widget.items(c, id, d);
            colors = Widget.colors(d);
            rowH = Widget.prefs(c).getFloat("rh" + id, 30f);
        }

        @Override public int getCount() { return items.length(); }

        @Override
        public RemoteViews getViewAt(int i) {
            JSONObject t = items.optJSONObject(i);
            RemoteViews r = Widget.row(c, t != null ? t : new JSONObject(), colors);
            if (android.os.Build.VERSION.SDK_INT >= 31)
                r.setViewLayoutHeight(R.id.row, rowH, android.util.TypedValue.COMPLEX_UNIT_DIP);
            r.setOnClickFillInIntent(R.id.row, new Intent().putExtra("k", t != null ? t.optString("k") : ""));
            return r;
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int i) { return i; }
        @Override public boolean hasStableIds() { return false; }
        // (fila fija de 30dp: el widget enseña las que caben enteras y el resto se ve deslizando)
    }
}
