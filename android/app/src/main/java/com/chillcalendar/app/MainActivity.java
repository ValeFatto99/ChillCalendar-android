package com.chillcalendar.app;

import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.BridgeWebViewClient;
import com.getcapacitor.ServerPath;
import java.io.File;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(ShellPlugin.class);
        registerPlugin(WidgetPlugin.class);
        File downloaded = ShellPlugin.pick(this);
        if (downloaded != null) {
            bridgeBuilder.setServerPath(new ServerPath(ServerPath.PathType.BASE_PATH, downloaded.getAbsolutePath()));
        }
        super.onCreate(savedInstanceState);
        // Da Android 15 l'app arriva da sola fino ai bordi dello schermo; così lo fa anche prima,
        // e in alto non resta una fascia nera. Ai margini pensa SystemBars di Capacitor.
        EdgeToEdge.enable(this);
        if (bridge == null) return; // telefono senza WebView

        // Le pagine sono nell'app, i dati sul server: quello che sta sotto /api va
        // in rete, con i cookie e la cache della WebView, come farebbe un browser.
        bridge.setWebViewClient(
            new BridgeWebViewClient(bridge) {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    Uri url = request.getUrl();
                    String path = url.getPath();
                    if (path != null && path.startsWith("/api/") && bridge.getHost().equals(url.getHost())) return null;
                    return super.shouldInterceptRequest(view, request);
                }
            }
        );
    }

    /** Quello che è cambiato nell'app si vede anche nei widget. */
    @Override
    public void onStop() {
        super.onStop();
        WidgetJob.run(this);
    }
}
