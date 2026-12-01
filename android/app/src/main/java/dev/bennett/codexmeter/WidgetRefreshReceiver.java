package dev.bennett.codexmeter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/* JADX INFO: loaded from: classes.dex */
public final class WidgetRefreshReceiver extends BroadcastReceiver {
    @Override // android.content.BroadcastReceiver
    public void onReceive(Context context, Intent intent) {
        if (intent != null && AppConstants.ACTION_REFRESH_WIDGET.equals(intent.getAction())) {
            if (SecureTokenStore.isSignedIn(context)) {
                boolean scheduled = RefreshScheduler.scheduleImmediate(context);
                Toast.makeText(context, scheduled ? "Refresh requested" : "Could not request refresh",
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, "Open Codex Meter to sign in", Toast.LENGTH_SHORT).show();
            }
            WidgetRenderer.updateAll(context);
        }
    }
}
