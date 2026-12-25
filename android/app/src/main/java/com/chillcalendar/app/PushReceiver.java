package com.chillcalendar.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Arriva una notifica che riguarda un evento: si aggiornano anche i widget. Mostrarla resta compito di Firebase. */
public class PushReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String link = intent.getStringExtra("link");
        if (link != null && link.contains("event=")) WidgetJob.run(context);
    }
}
