package com.chillcalendar.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** I widget si possono mettere anche da dentro l'app, dalla pagina del profilo. */
@CapacitorPlugin(name = "Widget")
public class WidgetPlugin extends Plugin {

    /** Android chiede se aggiungerlo. `ok` è falso se questa schermata Home non lo permette. */
    @PluginMethod
    public void add(PluginCall call) {
        ask(call, NextWidget.class);
    }

    /** Lo stesso per il calendario. Metodo a parte: così il sito vede se questa versione dell'app ce l'ha. */
    @PluginMethod
    public void addMonth(PluginCall call) {
        ask(call, MonthWidget.class);
    }

    private void ask(PluginCall call, Class<? extends AppWidgetProvider> which) {
        AppWidgetManager manager = AppWidgetManager.getInstance(getContext());
        boolean ok = manager.isRequestPinAppWidgetSupported() && manager.requestPinAppWidget(new ComponentName(getContext(), which), null, null);
        call.resolve(new JSObject().put("ok", ok));
    }
}
