package dev.bennett.codexmeter;

import android.content.Context;

/** Compatibility no-op for instrumentation call sites. Diagnostic data is not stored. */
public final class DiagnosticLog {
    private DiagnosticLog() {}
    public static void info(Context context, String category, String event, Object... fields) {}
    public static void warn(Context context, String category, String event, Object... fields) {}
    public static void error(Context context, String category, String event, Object... details) {}
}
