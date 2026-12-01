package dev.bennett.codexmeter;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.IOException;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;

/** Emulator-only smoke test. Run on a disposable, offline Android device. */
public final class PhoneSmoke extends Instrumentation {
    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            checkNetworkPolicy();
            Context app = getTargetContext();
            AuthTokens existing = SecureTokenStore.load(app);
            if (app.getSystemService(android.net.ConnectivityManager.class)
                    .getActiveNetwork() != null
                    || (existing != null && !"synthetic-access".equals(existing.accessToken))) {
                throw new AssertionError("Test requires an offline emulator with only test data");
            }
            checkReminder(app);
            verifyWidget(app);
            verifyDashboard(app);
            result.putString("stream", "\nPASS: HTTP policy, exact alarm, expiry notification, deduplication, widget dates and read-only dashboard\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "\nFAIL: " + android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private static void checkNetworkPolicy() throws Exception {
        checkConnection("GET", AppConstants.USAGE_URL);
        checkConnection("GET", AppConstants.RESET_CREDITS_URL);
        checkConnection("POST", AppConstants.TOKEN_URL);
        checkConnection("POST", AppConstants.REVOKE_URL);
        reject("POST", AppConstants.USAGE_URL);
        reject("GET", AppConstants.TOKEN_URL);
        reject("POST", AppConstants.RESET_CREDITS_URL + "/consume");
        reject("GET", AppConstants.USAGE_URL + "?unexpected=true");
        reject("GET", AppConstants.USAGE_URL.replace("https:", "http:"));
        reject("GET", AppConstants.USAGE_URL.replace("chatgpt.com", "chatgpt.com.example.org"));
        reject("GET", AppConstants.USAGE_URL.replace("chatgpt.com", "chatgpt.com:443"));
        reject("GET", "https://api.github.com/");
    }

    private static void checkConnection(String method, String endpoint) throws Exception {
        HttpsURLConnection connection = OpenAiConnection.open(method, endpoint);
        check(method.equals(connection.getRequestMethod()), "Wrong request method");
        check(!connection.getInstanceFollowRedirects(), "Redirects enabled");
        connection.disconnect();
    }

    private static void reject(String method, String endpoint) throws Exception {
        try {
            OpenAiConnection.open(method, endpoint).disconnect();
            throw new AssertionError("Unexpected route allowed");
        } catch (IOException expected) {
            check(!OpenAiConnection.permits(method, endpoint), "Policy disagreement");
        }
    }

    private static void checkReminder(Context app) throws Exception {
        long now = System.currentTimeMillis();
        long lead = ResetAlertPreferences.DEFAULT_RESET_CREDIT_EXPIRY_LEAD_TIME_MS;
        long expires = now + lead + 2500L;
        String id = "emulator-fixture";
        SecureTokenStore.save(app, new AuthTokens("synthetic-access", "synthetic-refresh",
                "", now + 3_600_000L, "", ""));
        check(SecureTokenStore.isSignedIn(app), "Keystore session round trip failed");
        RateLimitResetCredit credit = new RateLimitResetCredit(id, "full",
                RateLimitResetCredit.STATUS_AVAILABLE, now, expires, "Test credit", "");
        ResetCreditsSnapshot credits = new ResetCreditsSnapshot(1, Arrays.asList(credit), now);
        check(AppPreferences.saveResetCredits(app, credits), "Could not save test inventory");
        ResetAlertPreferences.save(app, ResetAlertPreferences.STYLE_SILENT,
                ResetAlertPreferences.METRIC_BOTH, 25);
        ResetAlertPreferences.setResetCreditExpiryEnabled(app, true);
        check(app.getSystemService(AlarmManager.class).canScheduleExactAlarms(),
                "Exact alarms must be enabled for this test");
        NotificationManager notifications = app.getSystemService(NotificationManager.class);
        notifications.cancelAll();
        ResetCreditExpiryScheduler.scheduleFromSnapshot(app, credits);
        long deadline = SystemClock.elapsedRealtime() + 12000L;
        while (SystemClock.elapsedRealtime() < deadline) {
            for (android.service.notification.StatusBarNotification shown
                    : notifications.getActiveNotifications()) {
                Notification notification = shown.getNotification();
                if ("Codex reset credit expires soon".contentEquals(
                        notification.extras.getCharSequence(Notification.EXTRA_TITLE, ""))) {
                    check(notification.actions == null || notification.actions.length == 0,
                            "Expiry notification exposed an action");
                    check(notification.contentIntent != null, "Expiry details link missing");
                    check(!ResetNotificationManager.showResetCreditExpiryNotification(
                            app, id, expires, lead), "Duplicate expiry notification posted");
                    return;
                }
            }
            SystemClock.sleep(180L);
        }
        throw new AssertionError("Scheduled expiry notification did not arrive");
    }

    private void verifyWidget(Context app) {
        long now = System.currentTimeMillis();
        long futureSeconds = now / 1000L + 3600L;
        UsageWindow fiveHour = new UsageWindow(27, 18000, 3600, futureSeconds);
        UsageWindow weekly = new UsageWindow(56, 604800, 0L, futureSeconds + 5 * 86400L);
        check(AppPreferences.saveSnapshot(app,
                new UsageSnapshot("pro", false, true, fiveHour, weekly, 1, now)),
                "Could not save test quota");
        WidgetRenderer.updateAll(app);
        AppWidgetManager manager = app.getSystemService(AppWidgetManager.class);
        check(manager.getInstalledProvidersForPackage(app.getPackageName(), null).stream()
                .anyMatch(widget -> widget.provider.equals(
                        new ComponentName(app, CodexUsageWidget.class))),
                "Home-screen widget provider is missing");
        Bundle dimensions = new Bundle();
        dimensions.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360);
        dimensions.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 240);
        runOnMainSync(() -> {
            for (String layout : Arrays.asList(WidgetOptions.STYLE_AUTO,
                    WidgetOptions.STYLE_DIALS, WidgetOptions.STYLE_BARS)) {
                WidgetOptions options = new WidgetOptions(layout, WidgetOptions.DENSITY_AUTO,
                        WidgetOptions.SURFACE_ONE_UI, WidgetOptions.GRAPHIC_AUTO,
                        WidgetOptions.THEME_DARK, WidgetOptions.ACCENT_BLUE,
                        WidgetOptions.DEFAULT_OPACITY, WidgetOptions.RESET_HIDDEN,
                        WidgetOptions.DISPLAY_REMAINING, WidgetOptions.METRIC_BOTH,
                        false, false, true, true, true, false)
                        .withVisibleMeters("five_hour,weekly,next_reset,reset_credits");
                android.widget.RemoteViews widget = WidgetRenderer.buildPreview(
                        app, 12345, options, dimensions);
                android.view.View view = widget.apply(app, new android.widget.FrameLayout(app));
                check(view.findViewById(android.R.id.background) != null,
                        "Could not inflate " + layout + " widget");
                check(!hasVisibleText(view, "use reset"), "Widget exposed reset redemption");
                if (WidgetOptions.STYLE_BARS.equals(layout)) {
                    check(meterText(view, app, "primary_list_value").startsWith("Resets "),
                            "Five-hour reset missing in the quota row");
                    check(meterText(view, app, "secondary_list_value").startsWith("Resets "),
                            "Weekly reset missing in the quota row");
                    check(hasVisibleText(view, "expires "), "Credit expiry missing in wide bars");
                    check(view.findViewById(app.getResources().getIdentifier(
                            "reset_count_section", "id", app.getPackageName()))
                            .getVisibility() == View.GONE, "Retired countdown left a fourth row");
                    check(hasVisibleText(view, "updated "), "Last successful update missing");
                    int refreshId = app.getResources().getIdentifier(
                            "refresh_button", "id", app.getPackageName());
                    View refresh = view.findViewById(refreshId);
                    check(refresh != null && refresh.getVisibility() == View.VISIBLE
                                    && refresh.hasOnClickListeners(),
                            "Large widget refresh control is unavailable");
                    WidgetOptions nearby = new WidgetOptions(layout, WidgetOptions.DENSITY_AUTO,
                            WidgetOptions.SURFACE_ONE_UI, WidgetOptions.GRAPHIC_AUTO,
                            WidgetOptions.THEME_DARK, WidgetOptions.ACCENT_BLUE,
                            36, WidgetOptions.RESET_ADAPTIVE, WidgetOptions.DISPLAY_REMAINING,
                            WidgetOptions.METRIC_BOTH, false, false, true, false, true, false);
                    AppPreferences.saveWidgetOptions(app, 12345, nearby);
                    WidgetOptions restored = AppPreferences.loadWidgetOptions(app, 12345);
                    check(restored.opacity == 36 && WidgetOptions.RESET_ADAPTIVE.equals(restored.resetMode),
                            "Widget did not retain the new settings");
                    View adaptive = WidgetRenderer.buildPreview(app, 12345, restored, dimensions)
                            .apply(app, new android.widget.FrameLayout(app));
                    check(hasVisibleText(adaptive, "updated ")
                                    && adaptive.findViewById(refreshId).getVisibility() == View.GONE,
                            "Turning off the refresh button also hid the timestamp");
                    AppPreferences.saveWidgetTapAction(app, 12345, WidgetOptions.TAP_REFRESH);
                    check(WidgetOptions.TAP_REFRESH.equals(AppPreferences.getWidgetTapAction(app, 12345)),
                            "Hiding the refresh button changed the tap action");
                    check(meterText(adaptive, app, "primary_list_value").matches(
                                    "Resets in [0-9]+m · 73%"),
                            "Under-an-hour reset did not show minutes");
                    String weeklyLabel = meterText(adaptive, app, "secondary_list_value");
                    check(weeklyLabel.startsWith("Resets ") && !weeklyLabel.startsWith("Resets in "),
                            "Longer weekly reset did not keep the date");
                    check(hasVisibleText(adaptive, "expires in "), "Nearby expiry did not show a countdown");
                    WidgetOptions weekday = new WidgetOptions(layout, WidgetOptions.DENSITY_AUTO,
                            WidgetOptions.SURFACE_ONE_UI, WidgetOptions.GRAPHIC_AUTO,
                            WidgetOptions.THEME_DARK, WidgetOptions.ACCENT_MATERIAL_YOU, 36,
                            WidgetOptions.RESET_ADAPTIVE_WEEKDAY, WidgetOptions.DISPLAY_REMAINING,
                            WidgetOptions.METRIC_BOTH, false, false, false, true, true, false);
                    AppPreferences.saveWidgetOptions(app, 12346, weekday);
                    WidgetOptions savedWeekday = AppPreferences.loadWidgetOptions(app, 12346);
                    check(WidgetOptions.RESET_ADAPTIVE_WEEKDAY.equals(savedWeekday.resetMode),
                            "Weekday format did not persist");
                    check(WidgetOptions.RESET_ADAPTIVE.equals(
                                    AppPreferences.loadWidgetOptions(app, 12345).resetMode),
                            "Changing one widget affected another widget");
                    View weekView = WidgetRenderer.buildPreview(app, 12346, savedWeekday, dimensions)
                            .apply(app, new android.widget.FrameLayout(app));
                    check(WidgetOptions.ACCENT_MATERIAL_YOU.equals(savedWeekday.accent)
                                    && WidgetGraphics.accentColor(app, savedWeekday.accent, true)
                                    == Ui.materialYouAccent(app, true),
                            "Widget did not retain or resolve the Material You accent");
                    check(!hasVisibleText(weekView, "updated ")
                                    && weekView.findViewById(refreshId).getVisibility() == View.VISIBLE,
                            "Turning off the timestamp also hid the refresh button");
                    AppPreferences.saveWidgetOptions(app, 12347, new WidgetOptions(layout,
                            WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                            WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_DARK,
                            WidgetOptions.ACCENT_BLUE, 36, WidgetOptions.RESET_HIDDEN,
                            WidgetOptions.DISPLAY_REMAINING, WidgetOptions.METRIC_BOTH,
                            false, false, false, false, true, false));
                    View noFooter = WidgetRenderer.buildPreview(app, 12347,
                            AppPreferences.loadWidgetOptions(app, 12347), dimensions)
                            .apply(app, new android.widget.FrameLayout(app));
                    check(noFooter.findViewById(app.getResources().getIdentifier(
                            "battery_footer", "id", app.getPackageName())).getVisibility() == View.GONE,
                            "Disabled footer still reserved space");
                    check(meterText(weekView, app, "secondary_list_value").matches(
                                    ".+ [0-9]{1,2}/[0-9]{1,2} .+ · 44%"),
                            "Wide weekday format did not show day, date and time");
                    check(meterText(weekView, app, "primary_list_value").startsWith("Resets in "),
                            "Weekday format did not keep the nearby countdown");
                    check(UsageFormat.reset(app, weekly, WidgetOptions.RESET_RELATIVE, now)
                                    .startsWith("Resets in "),
                            "Dashboard countdown changed when widget format was saved");
                    dimensions.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 190);
                    dimensions.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130);
                    View compact = WidgetRenderer.buildPreview(app, 12345, options, dimensions)
                            .apply(app, new android.widget.FrameLayout(app));
                    check(hasVisibleText(compact, "5d · 44%"), "Weekly reset missing in narrow bars");
                    check(hasVisibleText(compact, "23h · 1"), "Credit expiry missing in narrow bars");
                    check(!hasVisibleText(compact, "updated "), "Refresh footer crowded compact bars");
                }
            }
        });
    }

    private static String meterText(View root, Context context, String name) {
        int id = context.getResources().getIdentifier(name, "id", context.getPackageName());
        return ((TextView) root.findViewById(id)).getText().toString();
    }

    private void verifyDashboard(Context app) {
        AppPreferences.completeOnboarding(app);
        AppPreferences.setRefreshOnLaunch(app, false);
        Activity dashboard = startActivitySync(new Intent(app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();
        runOnMainSync(() -> {
            View screen = dashboard.getWindow().getDecorView();
            check(hasVisibleText(screen, "1 reset available"), "Dashboard credit count missing");
            check(hasVisibleText(screen, "next expires"), "Dashboard expiry missing");
            check(!hasVisibleText(screen, "use 1 reset"), "Dashboard exposed the obsolete button");
        });
    }

    private static boolean hasVisibleText(View view, String text) {
        if (view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof TextView
                && ((TextView) view).getText().toString().toLowerCase(java.util.Locale.ROOT)
                .contains(text)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                if (hasVisibleText(group.getChildAt(index), text)) return true;
            }
        }
        return false;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
