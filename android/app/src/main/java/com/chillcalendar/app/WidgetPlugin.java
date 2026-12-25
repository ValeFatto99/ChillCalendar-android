package com.chillcalendar.app;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Il widget si può mettere anche da dentro l'app, dalla pagina del profilo. */
@CapacitorPlugin(name = "Widget")
public class WidgetPlugin extends Plugin {

    /** Android chiede se aggiungerlo. `ok` è falso se questa schermata Home non lo permette. */
    @PluginMethod
    public void add(PluginCall call) {
        AppWidgetManager manager = AppWidgetManager.getInstance(getContext());
        boolean ok = manager.isRequestPinAppWidgetSupported() && manager.requestPinAppWidget(new ComponentName(getContext(), NextWidget.class), null, null);
        call.resolve(new JSObject().put("ok", ok));
    }
}
