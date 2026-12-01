package dev.bennett.codexmeter;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import javax.net.ssl.HttpsURLConnection;

/* JADX INFO: loaded from: classes.dex */
public final class ResetCreditApi {

    private ResetCreditApi() {
    }

    public static ResetCreditsSnapshot refreshAndCache(Context context) throws Exception {
        ResetCreditsSnapshot resetCreditsSnapshotRefreshAndCacheLocked;
        synchronized (UsageApi.NETWORK_LOCK) {
            UsageApi.installCookieManager();
            resetCreditsSnapshotRefreshAndCacheLocked = refreshAndCacheLocked(context, UsageApi.usableTokens(context));
        }
        return resetCreditsSnapshotRefreshAndCacheLocked;
    }

    static ResetCreditsSnapshot refreshAndCacheLocked(Context context, AuthTokens authTokens) throws Exception {
        long started = SystemClock.elapsedRealtime();
        DiagnosticLog.info(context, "refresh", "reset_credit_refresh_started");
        if (authTokens == null) {
            authTokens = UsageApi.usableTokens(context);
        }
        Response responseRequest = request(context, authTokens);
        if (responseRequest.status == 401) {
            DiagnosticLog.warn(context, "auth", "reset_credit_token_rejected_refreshing");
            AuthTokens authTokensRefresh = OAuthClient.refresh(context, authTokens);
            SecureTokenStore.save(context, authTokensRefresh);
            responseRequest = request(context, authTokensRefresh);
        }
        ensureSuccess(responseRequest, "Could not load Codex reset credits");
        ResetCreditsSnapshot resetCreditsSnapshot = ResetCreditsParser.parse(responseRequest.body, System.currentTimeMillis());
        if (!AppPreferences.saveResetCredits(context, resetCreditsSnapshot)) {
            throw new Exception("Reset credits were received, but could not be saved on this device.");
        }
        ResetNotificationManager.onResetCreditsUpdated(context, resetCreditsSnapshot);
        notifyUpdated(context);
        DiagnosticLog.info(context, "refresh", "reset_credit_refresh_succeeded",
                "duration_ms", SystemClock.elapsedRealtime() - started,
                "available", resetCreditsSnapshot.availableCount);
        return resetCreditsSnapshot;
    }

    private static Response request(Context context, AuthTokens authTokens) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new java.net.URL(AppConstants.RESET_CREDITS_URL).openConnection();
        try {
            UsageApi.applyHeaders(connection, authTokens);
            int status = connection.getResponseCode();
            return new Response(status, OAuthClient.readBody(connection, status));
        } finally {
            connection.disconnect();
        }
    }

    private static void ensureSuccess(Response response, String str) throws Exception {
        String str2;
        if (response.status < 200 || response.status >= 300) {
            if (response.status == 403) {
                str2 = str + ": this account is not allowed to use reset credits.";
            } else if (response.status == 404) {
                str2 = str + ": the reset-credit endpoint is unavailable.";
            } else {
                str2 = str + " (HTTP " + response.status + ").";
            }
            throw new Exception(OAuthClient.readError(response.body, str2));
        }
    }

    private static void notifyUpdated(Context context) {
        try {
            context.sendBroadcast(new Intent(AppConstants.ACTION_RESET_CREDITS_UPDATED).setPackage(context.getPackageName()), AppConstants.INTERNAL_PERMISSION);
        } catch (RuntimeException e) {
        }
    }

    private static final class Response {
        final String body;
        final int status;

        Response(int i, String str) {
            this.status = i;
            this.body = str == null ? "" : str;
        }
    }
}
