package dev.bennett.codexmeter;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

/** Rebinds the home-screen widget after APK replacement or restore. */
public final class WidgetUpgradeRepair {
    private static final int JOB_ID = 73500;
    private static final String PREFS = "codex_meter_migrations_v1";
    private static final String KEY_REPAIRED_VERSION = "widget_repaired_version";

    private WidgetUpgradeRepair() {
    }

    public static void runIfNeeded(Context context) {
        Context app = application(context);
        long version = versionCode(app);
        android.content.SharedPreferences preferences = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (version <= 0L || preferences.getLong(KEY_REPAIRED_VERSION, -1L) != version) {
            schedule(app);
        }
    }

    static void perform(Context context) {
        Context app = application(context);
        long version = versionCode(app);
        android.content.SharedPreferences preferences = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (version <= 0L || preferences.getLong(KEY_REPAIRED_VERSION, -1L) != version) {
            try {
                app.getPackageManager().setComponentEnabledSetting(new ComponentName(app, CodexUsageWidget.class), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            } catch (RuntimeException ignored) {
            }
            WidgetRenderer.updateAll(app);
            if (version > 0L) preferences.edit().putLong(KEY_REPAIRED_VERSION, version).apply();
        }
    }

    private static void schedule(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, WidgetRepairJobService.class)).setMinimumLatency(0L).setOverrideDeadline(60_000L).build());
        } catch (RuntimeException ignored) {
        }
    }

    private static long versionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static Context application(Context context) {
        Context app = context.getApplicationContext();
        return app == null ? context : app;
    }
}
