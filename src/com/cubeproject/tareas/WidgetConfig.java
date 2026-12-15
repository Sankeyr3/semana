package com.cubeproject.tareas;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;

// Al poner el widget: elegir si muestra las tareas de hoy o las primeras X pendientes
public class WidgetConfig extends Activity {
    private int id;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setResult(RESULT_CANCELED);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("Qué mostrar")
            .setItems(new String[]{"Tareas de hoy", "Tareas pendientes"}, (d, w) -> {
                if (w == 0) done("today", 0);
                else askCount();
            })
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void askCount() {
        // De 1 a 10; se ven las que quepan enteras según el alto del widget
        String[] opts = new String[Widget.MAX];
        for (int i = 0; i < opts.length; i++) opts[i] = String.valueOf(i + 1);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("Cuántas pendientes")
            .setItems(opts, (d, w) -> done("pend", w + 1))
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void done(String mode, int n) {
        Widget.prefs(this).edit().putString("mode" + id, mode).putInt("n" + id, n).apply();
        Widget.draw(this, AppWidgetManager.getInstance(this), id);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        finish();
    }
}
