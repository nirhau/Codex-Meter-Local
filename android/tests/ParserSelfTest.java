package dev.bennett.codexmeter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

public final class ParserSelfTest {
    public static void main(String[] args) throws Exception {
        testStandardUsage();
        testMonthlyWindow();
        testWindowIdentification();
        testAdditionalLimits();
        testPrimaryLimitWinsOverAdditional();
        testOptionalUsageSections();
        testUsageCredits();
        testUsageCreditsAutoHide();
        testResetCreditsAutoHide();
        testDashboardSectionOrder();
        testMalformedWindowIgnored();
        testZeroDurationWindowIgnored();
        testNextResetSelection();
        testCelebrationDetection();
        testResetCreditExpiryReminders();
        testResetCreditExpiryOrdering();
        testFullWindowHidesResetCountdown();
        testLowUsageAlertDedup();
        testAdaptiveRefreshPolicy();
        testJwtMerge();
        testPkce();
        testWidgetOptions();
        testWidgetMeters();
        testOnboardingFlow();
        testOAuthBrowserPage();
        System.out.println("All retained parser, reset reminder, OAuth, onboarding, and widget-option self-tests passed.");
    }

    private static void testFullWindowHidesResetCountdown() {
        UsageWindow full = new UsageWindow(0, 18000L, 600L, 2000000000L);
        UsageWindow almostFull = new UsageWindow(1, 18000L, 600L, 2000000000L);
        UsageWindow used = new UsageWindow(37, 18000L, 600L, 2000000000L);
        check(full.remainingPercent() == 100, "full window remaining");
        check(!full.showsResetCountdown(), "100% remaining hides drifting reset countdown");
        check(almostFull.remainingPercent() == 99, "1% used is 99% remaining");
        check(almostFull.showsResetCountdown(), "99% remaining still shows reset countdown");
        check(used.showsResetCountdown(), "partial usage shows reset countdown");
        System.out.println("Reset-countdown demo: hide at 100% remaining, show again at 99% or less.");
    }

    private static void testLowUsageAlertDedup() {
        long windowSeconds = TimeUnit.HOURS.toSeconds(5);
        long reset = 2_000_000_000_000L;
        check(UsageWindow.shouldAnnounceLowUsage(0L, reset, windowSeconds),
                "first low-usage sighting announces");
        check(!UsageWindow.shouldAnnounceLowUsage(reset, reset, windowSeconds),
                "exact same reset does not re-announce");
        check(!UsageWindow.shouldAnnounceLowUsage(reset, reset + TimeUnit.SECONDS.toMillis(1),
                        windowSeconds),
                "one-second reset drift does not re-announce");
        check(!UsageWindow.shouldAnnounceLowUsage(reset, reset + TimeUnit.MINUTES.toMillis(1),
                        windowSeconds),
                "one-minute reset drift does not re-announce");
        check(!UsageWindow.shouldAnnounceLowUsage(reset, reset + TimeUnit.MINUTES.toMillis(14),
                        windowSeconds),
                "sub-tolerance drift does not re-announce");
        check(UsageWindow.shouldAnnounceLowUsage(reset,
                        reset + TimeUnit.HOURS.toMillis(5), windowSeconds),
                "next five-hour window announces again");
        check(UsageWindow.sameResetWindow(reset, windowSeconds,
                        reset + TimeUnit.SECONDS.toMillis(45), windowSeconds),
                "nearby resets are the same window");
        check(!UsageWindow.sameResetWindow(reset, windowSeconds,
                        reset + TimeUnit.HOURS.toMillis(5), windowSeconds),
                "hours-apart resets are distinct windows");
        long fetchedAt = reset - TimeUnit.HOURS.toMillis(2);
        UsageWindow relative = new UsageWindow(75, windowSeconds,
                TimeUnit.HOURS.toSeconds(2), 0L);
        long computed = relative.effectiveResetAtMillis(fetchedAt);
        check(computed == reset, "reset-after fallback yields absolute reset");
        check(!UsageWindow.shouldAnnounceLowUsage(reset,
                        relative.effectiveResetAtMillis(fetchedAt + 500L), windowSeconds),
                "millisecond fetch skew with reset-after does not re-announce");
        System.out.println("Low-usage alert dedupe: one shot per window despite reset drift.");
    }

    private static void testAdaptiveRefreshPolicy() {
        long now = 2_000_000_000_000L;
        UsageWindow healthy = new UsageWindow(5, TimeUnit.HOURS.toSeconds(5), 0L,
                (now + TimeUnit.HOURS.toMillis(4)) / 1000L);
        UsageWindow mid = new UsageWindow(60, TimeUnit.HOURS.toSeconds(5), 0L,
                (now + TimeUnit.HOURS.toMillis(2)) / 1000L);
        UsageWindow low = new UsageWindow(92, TimeUnit.HOURS.toSeconds(5), 0L,
                (now + TimeUnit.HOURS.toMillis(2)) / 1000L);
        UsageWindow nearReset = new UsageWindow(20, TimeUnit.HOURS.toSeconds(5), 0L,
                (now + TimeUnit.MINUTES.toMillis(10)) / 1000L);

        check(AdaptiveRefreshPolicy.chooseMinutes(null, 0.0d, 12, 0, now) == 30,
                "automatic refresh uses a balanced interval before data exists");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", true, false, healthy, null, now),
                        0.0d, 12, 0, now) == 60,
                "healthy quota refreshes less often");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", true, false, mid, null, now),
                        0.0d, 12, 0, now) == 15,
                "lower quota increases refresh frequency");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", true, false, low, null, now),
                        0.0d, 12, 0, now) == 5,
                "critical quota uses the fastest interval");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", true, false, healthy, null, now),
                        3.0d, 12, 0, now) == 10,
                "frequent attention increases refresh frequency");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", true, false, healthy, null, now),
                        0.0d, 3, 0, now) == 120,
                "quiet hours reduce healthy unattended polling");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", true, false, nearReset, null, now),
                        0.0d, 12, 0, now) == 5,
                "an approaching used-window reset refreshes precisely");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", true, false, low, null, now),
                        0.0d, 12, 2, now) == 15,
                "consecutive failures back off even when quota is low");
        check(AdaptiveRefreshPolicy.chooseMinutes(
                        new UsageSnapshot("plus", false, true, low, null, now),
                        0.0d, 12, 3, now) == 30,
                "failure backoff remains bounded for a limited account");
        System.out.println("Automatic refresh demo: quota, attention, resets, quiet hours, and failures adapt the cadence.");
    }

    private static void testStandardUsage() throws Exception {
        String json = "{\"plan_type\":\"plus\",\"rate_limit\":{" +
                "\"allowed\":true,\"limit_reached\":false," +
                "\"primary_window\":{\"used_percent\":37,\"limit_window_seconds\":18000,\"reset_after_seconds\":5400,\"reset_at\":2000000000}," +
                "\"secondary_window\":{\"used_percent\":61,\"limit_window_seconds\":604800,\"reset_after_seconds\":200000,\"reset_at\":2000200000}}}";
        UsageSnapshot snapshot = UsageParser.parse(json, 1234L);
        check("plus".equals(snapshot.planType), "plan");
        check(snapshot.fiveHour != null && snapshot.fiveHour.remainingPercent() == 63, "five-hour remaining");
        check(snapshot.weekly != null && snapshot.weekly.remainingPercent() == 39, "weekly remaining");
        check(snapshot.fetchedAtMillis == 1234L, "fetch timestamp");
    }

    /**
     * Free-tier accounts report a single ~30-day Codex window. It must parse into the monthly
     * slot, stay displayable, and adapt every long-window surface (widgets, Wear, Now Bar).
     */
    private static void testMonthlyWindow() throws Exception {
        long now = 2_000_000_000_000L;
        String freeTier = "{\"plan_type\":\"free\",\"rate_limit\":{"
                + "\"allowed\":true,\"limit_reached\":false,"
                + "\"primary_window\":{\"used_percent\":28,\"limit_window_seconds\":2592000,"
                + "\"reset_after_seconds\":1209600,\"reset_at\":"
                + ((now + TimeUnit.DAYS.toMillis(14)) / 1000L) + "}}}";
        UsageSnapshot snapshot = UsageParser.parse(freeTier, now);
        check("free".equals(snapshot.planType), "free plan type preserved");
        check(snapshot.fiveHour == null && snapshot.weekly == null,
                "monthly-only response leaves 5-hour and weekly absent");
        check(snapshot.monthly != null && snapshot.monthly.usedPercent == 28,
                "monthly window classified by its ~30-day duration");
        check(snapshot.hasDisplayableData(),
                "monthly-only response is displayable instead of erroring");
        check(snapshot.longWindow() == snapshot.monthly && snapshot.longWindowIsMonthly(),
                "monthly window fills the long-window slot");
        check(snapshot.nextResetMillis(now) == now + TimeUnit.DAYS.toMillis(14),
                "monthly reset drives the next-reset selection");

        UsageSnapshot restored = UsageSnapshot.fromJson(snapshot.toJson());
        check(restored != null && restored.monthly != null
                        && restored.monthly.usedPercent == 28
                        && restored.monthly.windowSeconds == 2_592_000L,
                "monthly window survives the cache round trip");

        // Calendar months drift between 28 and 31 days; both bounds classify.
        UsageSnapshot shortMonth = UsageParser.parse(
                "{\"plan_type\":\"free\",\"rate_limit\":{\"primary_window\":"
                        + "{\"used_percent\":5,\"limit_window_seconds\":2419200}}}", now);
        check(shortMonth.monthly != null, "28-day window classifies as monthly");
        UsageSnapshot longMonth = UsageParser.parse(
                "{\"plan_type\":\"free\",\"rate_limit\":{\"primary_window\":"
                        + "{\"used_percent\":5,\"limit_window_seconds\":2678400}}}", now);
        check(longMonth.monthly != null, "31-day window classifies as monthly");

        // A Pro-style response after resubscribing keeps its slots; monthly stays empty.
        String proTier = "{\"plan_type\":\"pro\",\"rate_limit\":{"
                + "\"primary_window\":{\"used_percent\":10,\"limit_window_seconds\":18000},"
                + "\"secondary_window\":{\"used_percent\":72,\"limit_window_seconds\":604800}}}";
        UsageSnapshot pro = UsageParser.parse(proTier, now);
        check(pro.fiveHour != null && pro.weekly != null && pro.monthly == null,
                "paid-tier responses keep the 5-hour and weekly slots without a monthly one");
        check(pro.longWindow() == pro.weekly && !pro.longWindowIsMonthly(),
                "weekly stays the long window whenever it is reported");

        // The long-window widget slot follows the monthly allowance on the free tier.
        check(WidgetMeters.meterWindow(WidgetMeters.WEEKLY, snapshot) == snapshot.monthly,
                "weekly widget meter falls back to the monthly window");
        check("Mo".equals(WidgetMeters.shortLabel(WidgetMeters.WEEKLY, snapshot)),
                "weekly widget meter relabels to Mo on the free tier");
        check("Codex · Monthly".equals(
                        WidgetMeters.configLabel(WidgetMeters.WEEKLY, snapshot)),
                "widget config row names the monthly window");
        check("Wk".equals(WidgetMeters.shortLabel(WidgetMeters.WEEKLY, pro)),
                "weekly widget meter keeps its label on paid tiers");
        // Refresh cadence follows the monthly window too.
        check(AdaptiveRefreshPolicy.chooseMinutes(snapshot, 0.0d, 12, 0, now) == 30,
                "72% remaining monthly quota refreshes at a balanced cadence");
        UsageSnapshot lowMonthly = UsageParser.parse(
                "{\"plan_type\":\"free\",\"rate_limit\":{\"primary_window\":"
                        + "{\"used_percent\":92,\"limit_window_seconds\":2592000,"
                        + "\"reset_at\":" + ((now + TimeUnit.DAYS.toMillis(3)) / 1000L)
                        + "}}}", now);
        check(AdaptiveRefreshPolicy.chooseMinutes(lowMonthly, 0.0d, 12, 0, now) == 5,
                "critical monthly quota uses the fastest interval");
        System.out.println("Monthly-window demo: paid and free allowances use the right slots.");
    }

    private static void testWindowIdentification() throws Exception {
        String json = "{\"plan_type\":\"pro\",\"rate_limit\":{" +
                "\"allowed\":true,\"limit_reached\":false," +
                "\"primary_window\":{\"used_percent\":12,\"limit_window_seconds\":604800,\"reset_after_seconds\":1,\"reset_at\":2}," +
                "\"secondary_window\":{\"used_percent\":88,\"limit_window_seconds\":18000,\"reset_after_seconds\":1,\"reset_at\":2}}}";
        UsageSnapshot snapshot = UsageParser.parse(json, 1L);
        check(snapshot.fiveHour.usedPercent == 88, "duration-based five-hour identification");
        check(snapshot.weekly.usedPercent == 12, "duration-based weekly identification");
    }

    private static void testAdditionalLimits() throws Exception {
        String json = "{\"plan_type\":\"team\",\"additional_rate_limits\":[{" +
                "\"rate_limit\":{\"primary_window\":{\"used_percent\":150,\"limit_window_seconds\":18000,\"reset_after_seconds\":1,\"reset_at\":2}," +
                "\"secondary_window\":{\"used_percent\":-5,\"limit_window_seconds\":604800,\"reset_after_seconds\":1,\"reset_at\":3}}}]}";
        UsageSnapshot snapshot = UsageParser.parse(json, 1L);
        check(snapshot.fiveHour == null && snapshot.weekly == null,
                "additional limits do not masquerade as standard limits");
        check(snapshot.additionalLimits.size() == 1, "additional limit preserved");
        check(snapshot.additionalLimits.get(0).primary.remainingPercent() == 0, "upper clamp");
        check(snapshot.additionalLimits.get(0).secondary.remainingPercent() == 100, "lower clamp");
    }



    private static void testPrimaryLimitWinsOverAdditional() throws Exception {
        String json = "{\"plan_type\":\"pro\",\"rate_limit\":{" +
                "\"primary_window\":{\"used_percent\":10,\"limit_window_seconds\":21600,\"reset_after_seconds\":1,\"reset_at\":2}," +
                "\"secondary_window\":{\"used_percent\":20,\"limit_window_seconds\":604800,\"reset_after_seconds\":1,\"reset_at\":3}}," +
                "\"additional_rate_limits\":[{\"rate_limit\":{" +
                "\"primary_window\":{\"used_percent\":90,\"limit_window_seconds\":18000,\"reset_after_seconds\":1,\"reset_at\":4}}}]}";
        UsageSnapshot snapshot = UsageParser.parse(json, 1L);
        check(snapshot.fiveHour != null && snapshot.fiveHour.usedPercent == 10,
                "main Codex limit takes precedence over additional feature limits");
        check(snapshot.weekly != null && snapshot.weekly.usedPercent == 20,
                "main weekly limit takes precedence");
        check(snapshot.additionalLimits.size() == 1
                        && snapshot.additionalLimits.get(0).primary.usedPercent == 90,
                "additional feature limit remains independently available");
    }

    private static void testOptionalUsageSections() throws Exception {
        String weeklyOnly = "{\"plan_type\":\"pro\",\"rate_limit\":{"
                + "\"secondary_window\":{\"used_percent\":25,"
                + "\"limit_window_seconds\":604800,\"reset_at\":2000}}}";
        UsageSnapshot snapshot = UsageParser.parse(weeklyOnly, 1L);
        check(snapshot.fiveHour == null, "missing five-hour limit stays absent");
        check(snapshot.weekly != null && snapshot.weekly.usedPercent == 25,
                "weekly limit remains available without five-hour data");

        String namedAdditional = "{\"additional_rate_limits\":[{"
                + "\"limit_name\":\"GPT-5.3-Codex-Spark\","
                + "\"metered_feature\":\"codex_bengalfox\","
                + "\"rate_limit\":{\"allowed\":false,\"limit_reached\":true,"
                + "\"primary_window\":{\"used_percent\":40,\"limit_window_seconds\":18000}}}]}";
        UsageSnapshot additional = UsageParser.parse(namedAdditional, 2L);
        UsageLimit limit = additional.additionalLimits.get(0);
        check("GPT-5.3-Codex-Spark".equals(limit.displayName()),
                "API-provided additional limit label preserved");
        check(!limit.allowed && limit.limitReached, "additional limit status preserved");
        check(additional.hasDisplayableData(), "additional-only response is displayable");
    }

    private static void testUsageCredits() throws Exception {
        UsageSnapshot snapshot = UsageParser.parse(
                "{\"credits\":{\"has_credits\":true,\"unlimited\":false,"
                        + "\"balance\":\"2500.5\"}}",
                3L);
        check(snapshot.usageCredits != null && snapshot.usageCredits.hasCredits,
                "purchased usage credits parsed");
        check("2500.5".equals(snapshot.usageCredits.balance), "usage-credit balance preserved");
        check(snapshot.hasDisplayableData(), "credit-only response is displayable");
        UsageSnapshot restored = UsageSnapshot.fromJson(snapshot.toJson());
        check(restored != null && restored.usageCredits != null
                        && "2500.5".equals(restored.usageCredits.balance),
                "usage credits survive cache round trip");
        UsageSnapshot empty = UsageParser.parse("{\"credits\":{}}", 4L);
        check(empty.usageCredits == null && !empty.hasDisplayableData(),
                "empty credits object does not become dashboard data");
        UsageSnapshot none = UsageParser.parse(
                "{\"credits\":{\"has_credits\":false,\"balance\":\"0\"}}", 5L);
        check(none.usageCredits != null && none.usageCredits.balance.isEmpty()
                        && !none.hasDisplayableData(),
                "zero balance for an account without purchased credits is not standalone data");
    }

    private static void testUsageCreditsAutoHide() {
        check(new UsageCredits(true, false, "2500").shouldDisplay(),
                "positive usage-credit balance stays visible");
        check(new UsageCredits(true, false, "0.01").shouldDisplay(),
                "smallest renderable balance stays visible");
        check(new UsageCredits(false, true, "").shouldDisplay(),
                "unlimited plans always show the credits card");
        check(new UsageCredits(true, false, "").shouldDisplay(),
                "credits without a reported amount stay visible");
        check(new UsageCredits(true, false, "12k credits").shouldDisplay(),
                "unparseable non-empty balance stays visible rather than silently vanishing");
        check(!new UsageCredits(true, false, "0").shouldDisplay(),
                "zero balance is always hidden");
        check(!new UsageCredits(true, false, "0.00").shouldDisplay(),
                "fractional zero balance is always hidden");
        check(!new UsageCredits(true, false, "0.004").shouldDisplay(),
                "balance that would render as 0 is always hidden");
        check(!new UsageCredits(true, false, "-12.5").shouldDisplay(),
                "negative balance is always hidden");
        check(!new UsageCredits(false, false, "500").shouldDisplay(),
                "no purchased credits hides the card entirely");
        UsageSnapshot zeroOnly = new UsageSnapshot("plus", true, false, null, null,
                java.util.Collections.emptyList(), new UsageCredits(true, false, "0"), -1, 9L);
        check(!zeroOnly.hasDisplayableData(),
                "snapshot with only a zero balance has nothing to display");
        System.out.println("Usage-credit auto-hide: zero, near-zero, and negative balances "
                + "never render.");
    }

    private static void testResetCreditsAutoHide() {
        check(new ResetCreditsSnapshot(3, java.util.Collections.emptyList(), 1L).shouldDisplay(),
                "positive reset-credit inventory stays visible");
        check(new ResetCreditsSnapshot(1, java.util.Collections.emptyList(), 1L).shouldDisplay(),
                "single available reset stays visible");
        check(!new ResetCreditsSnapshot(0, java.util.Collections.emptyList(), 1L).shouldDisplay(),
                "zero available resets always hide the card");
        check(ResetCreditsSnapshot.shouldDisplayCount(2),
                "usage-endpoint summary count above zero stays visible");
        check(!ResetCreditsSnapshot.shouldDisplayCount(0),
                "usage-endpoint summary of zero hides the card");
        check(!ResetCreditsSnapshot.shouldDisplayCount(-1),
                "unknown reset-credit count never displays");
        UsageSnapshot zeroResetsOnly = new UsageSnapshot("plus", true, false, null, null,
                java.util.Collections.emptyList(), null, 0, 10L);
        check(!zeroResetsOnly.hasDisplayableData(),
                "snapshot with only a zero reset-credit count has nothing to display");
        UsageSnapshot positiveResetsOnly = new UsageSnapshot("plus", true, false, null, null,
                java.util.Collections.emptyList(), null, 2, 11L);
        check(positiveResetsOnly.hasDisplayableData(),
                "snapshot with available resets remains displayable");
        System.out.println("Reset-credit shouldDisplay: zero inventory is treated as empty.");
    }

    private static void testDashboardSectionOrder() {
        UsageLimit spark = new UsageLimit("codex-spark", "GPT-5.3-Codex-Spark",
                "codex_bengalfox", true, false,
                new UsageWindow(24, 18000L, 0L, 2_000_000_000L), null);
        String sparkKey = DashboardSections.limitKey(spark);
        check("limit:codex-spark".equals(sparkKey), "limit key prefers the API id");
        check("limit:gpt-5.3-codex-spark".equals(DashboardSections.limitKey(new UsageLimit(
                        "", "GPT-5.3-Codex-Spark", "", true, false,
                        new UsageWindow(1, 18000L, 0L, 2_000_000_000L), null))),
                "limit key falls back to the display name");
        List<String> defaults = DashboardSections.defaultOrder(Arrays.asList(spark));
        check(defaults.equals(Arrays.asList(
                        DashboardSections.FIVE_HOUR, DashboardSections.WEEKLY,
                        DashboardSections.MONTHLY, sparkKey,
                        DashboardSections.USAGE_CREDITS, DashboardSections.RESET_CREDITS)),
                "default order is 5-hour, weekly, monthly, detected limits, credits, resets");

        check(DashboardSections.resolveOrder("", defaults).equals(defaults),
                "no saved order keeps the defaults");
        List<String> saved = DashboardSections.resolveOrder(
                "usage_credits, limit:codex-spark ,five_hour,weekly", defaults);
        check(saved.equals(Arrays.asList(DashboardSections.USAGE_CREDITS, sparkKey,
                        DashboardSections.FIVE_HOUR, DashboardSections.WEEKLY,
                        DashboardSections.MONTHLY, DashboardSections.RESET_CREDITS)),
                "saved order is applied with whitespace tolerated and the monthly "
                        + "and reset-credit sections slot in at their default positions");
        List<String> withoutSpark = DashboardSections.resolveOrder(
                "weekly,five_hour,usage_credits",
                DashboardSections.defaultOrder(Arrays.asList(spark)));
        check(withoutSpark.equals(Arrays.asList(DashboardSections.WEEKLY,
                        DashboardSections.FIVE_HOUR, DashboardSections.MONTHLY, sparkKey,
                        DashboardSections.USAGE_CREDITS, DashboardSections.RESET_CREDITS)),
                "newly detected Spark limit slots in before credits, not at the end");
        List<String> staleKeys = DashboardSections.resolveOrder(
                "limit:old-model,weekly,five_hour",
                Arrays.asList(DashboardSections.FIVE_HOUR, DashboardSections.WEEKLY));
        check(staleKeys.equals(Arrays.asList(DashboardSections.WEEKLY,
                        DashboardSections.FIVE_HOUR)),
                "keys for limits no longer reported are dropped");
        check(DashboardSections.serialize(saved)
                        .equals("usage_credits,limit:codex-spark,five_hour,weekly,monthly,"
                                + "reset_credits"),
                "order round-trips through the stored CSV form");
        check(DashboardSections.resolveOrder(null,
                        Arrays.asList(DashboardSections.FIVE_HOUR))
                        .equals(Arrays.asList(DashboardSections.FIVE_HOUR)),
                "null saved order is tolerated");

        check(!DashboardSections.isHidden("", sparkKey)
                        && !DashboardSections.isHidden(null, sparkKey),
                "no sections are hidden by default");
        String hidden = DashboardSections.setHidden("", sparkKey, true);
        check(sparkKey.equals(hidden) && DashboardSections.isHidden(hidden, sparkKey),
                "hiding a section stores its key");
        hidden = DashboardSections.setHidden(hidden, DashboardSections.RESET_CREDITS, true);
        check(DashboardSections.isHidden(hidden, sparkKey)
                        && DashboardSections.isHidden(hidden, DashboardSections.RESET_CREDITS),
                "multiple hidden sections coexist");
        check(DashboardSections.setHidden(hidden, sparkKey, true).equals(hidden),
                "re-hiding an already hidden section is idempotent");
        hidden = DashboardSections.setHidden(hidden, sparkKey, false);
        check(!DashboardSections.isHidden(hidden, sparkKey)
                        && DashboardSections.isHidden(hidden, DashboardSections.RESET_CREDITS),
                "unhiding removes only the requested key");
        check("".equals(DashboardSections.setHidden(hidden,
                        DashboardSections.RESET_CREDITS, false)),
                "unhiding the last section empties the CSV");
        System.out.println("Dashboard sections: saved order honored, auto-detected limits "
                + "keep a stable slot, and hidden-section keys round-trip.");
    }

    private static void testMalformedWindowIgnored() throws Exception {
        String json = "{\"plan_type\":\"plus\",\"rate_limit\":{" +
                "\"allowed\":true,\"limit_reached\":false," +
                "\"primary_window\":{}," +
                "\"secondary_window\":{\"used_percent\":25,\"limit_window_seconds\":604800,\"reset_after_seconds\":1,\"reset_at\":2}}}";
        UsageSnapshot snapshot = UsageParser.parse(json, 1L);
        check(snapshot.fiveHour == null, "malformed primary window ignored");
        check(snapshot.weekly != null && snapshot.weekly.usedPercent == 25, "valid secondary preserved");
    }


    private static void testZeroDurationWindowIgnored() throws Exception {
        String json = "{\"plan_type\":\"plus\",\"rate_limit\":{" +
                "\"primary_window\":{\"used_percent\":30,\"limit_window_seconds\":0,\"reset_after_seconds\":1,\"reset_at\":2}}}";
        UsageSnapshot snapshot = UsageParser.parse(json, 1L);
        check(snapshot.fiveHour == null && snapshot.weekly == null,
                "zero-duration usage window ignored");
    }

    private static void testNextResetSelection() {
        long now = 1_000_000L;
        UsageWindow fiveHour = new UsageWindow(10, 18_000L, 0L, 1_100L);
        UsageWindow weekly = new UsageWindow(20, 604_800L, 0L, 1_200L);
        check(new UsageSnapshot("pro", true, false, fiveHour, weekly, now)
                        .nextResetMillis(now) == 1_100_000L,
                "earliest active reset ends the live monitor");
        check(new UsageSnapshot("pro", true, false, null, weekly, now)
                        .nextResetMillis(now) == 1_200_000L,
                "weekly-only account still has a monitor end time");

        UsageWindow expiredFiveHour = new UsageWindow(10, 18_000L, 0L, 900L);
        check(new UsageSnapshot("pro", true, false, expiredFiveHour, weekly, now)
                        .nextResetMillis(now) == 1_200_000L,
                "expired five-hour reset falls back to weekly");
        check(UsageSnapshot.currentWindow(expiredFiveHour, now) == null,
                "expired five-hour window is not displayed as current");
        check(UsageSnapshot.currentWindow(weekly, now) == weekly,
                "future weekly window remains available for display");
        check(new UsageSnapshot("pro", true, false, expiredFiveHour, null, now)
                        .nextResetMillis(now) == 0L,
                "no future reset does not create an unbounded monitor");
        UsageWindow fallback = new UsageWindow(10, 18_000L, 600L, 0L);
        UsageSnapshot fallbackSnapshot = new UsageSnapshot(
                "pro", true, false, fallback, null, now);
        check(fallbackSnapshot.nextResetMillis(now) == now + 600_000L,
                "reset-after fallback schedules the monitor from observation time");
        check(UsageSnapshot.currentWindow(fallback, now, now + 600_000L) == null,
                "reset-after fallback expires the current window consistently");
    }

    private static void testCelebrationDetection() {
        long firstFetch = 1_000_000L;
        UsageSnapshot previous = snapshot(2, 1, 3600L, firstFetch);
        UsageSnapshot earlyFull = snapshot(0, 0, 7200L, firstFetch + 1000L);
        int both = CelebrationDetector.detectUnexpectedRefills(previous, earlyFull);
        check(both == (CelebrationDetector.FIVE_HOUR | CelebrationDetector.WEEKLY),
                "98% and 99% remaining refills both celebrate");

        UsageSnapshot fullyUsed = snapshot(100, 50, 3600L, firstFetch);
        UsageSnapshot weeklyOnlyFull = snapshot(0, 0, 7200L, firstFetch + 2000L);
        int refill = CelebrationDetector.detectUnexpectedRefills(fullyUsed, weeklyOnlyFull);
        check(refill == (CelebrationDetector.FIVE_HOUR | CelebrationDetector.WEEKLY),
                "any non-full percentage reaching 100% celebrates");

        UsageSnapshot notFull = snapshot(1, 1, 7200L, firstFetch + 2000L);
        check(CelebrationDetector.detectUnexpectedRefills(previous, notFull) == 0,
                "99% is not a complete refill");

        UsageSnapshot atNaturalReset = snapshot(0, 0, 7200L, firstFetch + 3_600_000L);
        check(CelebrationDetector.detectUnexpectedRefills(previous, atNaturalReset) == 0,
                "countdown expiry is a natural reset");

        UsageSnapshot withoutCountdown = snapshot(50, 50, 0L, firstFetch);
        check(CelebrationDetector.detectUnexpectedRefills(withoutCountdown, earlyFull) == 0,
                "unknown reset time does not guess");
        check(CelebrationDetector.detectUnexpectedRefills(null, earlyFull) == 0,
                "first snapshot establishes a baseline");

        int allRefills = CelebrationDetector.FIVE_HOUR | CelebrationDetector.WEEKLY;
        check(CelebrationDetector.withoutUserResetRefills(allRefills, firstFetch + 1000L,
                firstFetch + 5000L, firstFetch + 5000L) == 0,
                "manual reset suppresses both refill celebrations");
        check(CelebrationDetector.withoutUserResetRefills(allRefills, firstFetch + 6000L,
                firstFetch + 5000L, firstFetch + 5000L) == allRefills,
                "expired manual reset suppression does not hide external refills");
        check(CelebrationDetector.withoutUserResetRefills(CelebrationDetector.MONTHLY,
                firstFetch + 1000L, 0L, 0L, firstFetch + 5000L) == 0,
                "manual reset suppresses a monthly refill celebration");

        UsageSnapshot monthlyUsed = monthlySnapshot(40, 3600L, firstFetch);
        UsageSnapshot monthlyFull = monthlySnapshot(0, 7200L, firstFetch + 1000L);
        check(CelebrationDetector.detectUnexpectedRefills(monthlyUsed, monthlyFull)
                        == CelebrationDetector.MONTHLY,
                "early monthly refill celebrates on the free tier");

        check(CelebrationDetector.resetCreditsAdded(-1, 2) == 0,
                "first reset-credit count establishes a baseline");
        check(CelebrationDetector.resetCreditsAdded(2, 3) == 1,
                "single reset-credit increase");
        check(CelebrationDetector.resetCreditsAdded(2, 5) == 3,
                "multiple reset-credit increase");
        check(CelebrationDetector.resetCreditsAdded(3, 2) == 0,
                "reset-credit decrease is not celebrated");

        System.out.println("Celebration demo: 98% and 99% remaining -> surprise refill for both windows.");
        System.out.println("Celebration demo: countdown elapsed -> natural reset, no surprise notification.");
        System.out.println("Celebration demo: user reset marker -> no surprise notification.");
        System.out.println("Celebration demo: reset credits 2 -> 5 -> notification reports 3 added credits.");
    }

    private static void testResetCreditExpiryReminders() {
        long now = 1_000_000L;
        RateLimitResetCredit soon = new RateLimitResetCredit("soon", "both", "available",
                now - 1, now + TimeUnit.HOURS.toMillis(48), "", "");
        RateLimitResetCredit later = new RateLimitResetCredit("later", "both", "available",
                now - 1, now + TimeUnit.DAYS.toMillis(7), "", "");
        RateLimitResetCredit redeemed = new RateLimitResetCredit("used", "both", "redeemed",
                now - 1, now + TimeUnit.HOURS.toMillis(2), "", "");
        RateLimitResetCredit expired = new RateLimitResetCredit("expired", "both", "available",
                now - 1, now - 1, "", "");
        long ninetyMinutes = TimeUnit.MINUTES.toMillis(90);
        List<ResetCreditExpiryReminder> reminders = ResetCreditExpiryReminder.plan(
                Arrays.asList(soon, later, redeemed, expired),
                Arrays.asList(TimeUnit.HOURS.toMillis(1), TimeUnit.HOURS.toMillis(24),
                        ninetyMinutes, ninetyMinutes, 1L,
                        ResetCreditExpiryReminder.MAX_LEAD_TIME_MS + 1L),
                now);
        check(reminders.size() == 6,
                "every available credit gets each valid unique expiry reminder");
        check(reminders.get(0).creditId.equals("soon")
                        && reminders.get(0).leadTimeMillis == TimeUnit.HOURS.toMillis(24),
                "expiry reminders are sorted by trigger time");
        check(reminders.stream().anyMatch(reminder ->
                        reminder.creditId.equals("later")
                                && reminder.leadTimeMillis == ninetyMinutes),
                "arbitrary whole-minute reminder time is accepted");
        check(reminders.stream().noneMatch(reminder ->
                        reminder.creditId.equals("used")
                                || reminder.creditId.equals("expired")),
                "redeemed and expired credits are excluded");
        check(reminders.stream().map(ResetCreditExpiryReminder::token).distinct().count()
                        == reminders.size(),
                "reminder identities are unique across credits and lead times");
        System.out.println("Reset-credit expiry demo: multiple custom lead times planned for "
                + "every available credit.");
    }

    private static void testResetCreditExpiryOrdering() {
        long now = 2_000_000L;
        RateLimitResetCredit later = new RateLimitResetCredit("later", "both", "available",
                now - 1, now + TimeUnit.DAYS.toMillis(7), "", "");
        RateLimitResetCredit noExpiry = new RateLimitResetCredit("no-expiry", "both",
                "available", now - 1, 0L, "", "");
        RateLimitResetCredit soon = new RateLimitResetCredit("soon", "both", "available",
                now - 1, now + TimeUnit.HOURS.toMillis(4), "", "");
        RateLimitResetCredit redeemed = new RateLimitResetCredit("redeemed", "both",
                "redeemed", now - 1, now + TimeUnit.HOURS.toMillis(1), "", "");
        RateLimitResetCredit expired = new RateLimitResetCredit("expired", "both",
                "available", now - 1, now - 1, "", "");
        ResetCreditsSnapshot snapshot = new ResetCreditsSnapshot(3,
                Arrays.asList(later, noExpiry, redeemed, expired, soon), now);

        List<RateLimitResetCredit> ordered = snapshot.availableCreditsByExpiry(now);
        check(ordered.size() == 3, "only current available reset credits are shown");
        check("soon".equals(ordered.get(0).id), "soonest expiry is shown first");
        check("later".equals(ordered.get(1).id), "later expiry is shown second");
        check("no-expiry".equals(ordered.get(2).id),
                "credit without an expiry is shown last");
        check(snapshot.nextExpiryMillis(now) == soon.expiresAtMillis,
                "dashboard expiry uses the first sorted credit");
        System.out.println("Reset-credit inventory demo: available credits sort by expiry.");
    }

    private static UsageSnapshot snapshot(int fiveHourUsed, int weeklyUsed,
            long resetAfterSeconds, long fetchedAtMillis) {
        return new UsageSnapshot("pro", true, false,
                new UsageWindow(fiveHourUsed, 18_000L, resetAfterSeconds, 0L),
                new UsageWindow(weeklyUsed, 604_800L, resetAfterSeconds, 0L),
                fetchedAtMillis);
    }

    private static UsageSnapshot monthlySnapshot(int monthlyUsed, long resetAfterSeconds,
            long fetchedAtMillis) {
        return new UsageSnapshot("free", true, false, null, null,
                new UsageWindow(monthlyUsed, 2_592_000L, resetAfterSeconds, 0L),
                java.util.Collections.emptyList(), null, -1, fetchedAtMillis);
    }

    private static void testJwtMerge() {
        String id = jwt("{\"email\":\"person@example.com\"}");
        String access = jwt("{\"https://api.openai.com/auth\":{\"chatgpt_account_id\":\"acct_123\"}}");
        JwtClaims claims = JwtClaims.fromTokens(id, access);
        check("person@example.com".equals(claims.email), "JWT email");
        check("acct_123".equals(claims.accountId), "JWT account merge");
    }

    private static void testPkce() throws Exception {
        Pkce pkce = Pkce.generate();
        check(pkce.verifier.length() >= 43 && pkce.verifier.length() <= 128, "PKCE verifier length");
        String expected = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(pkce.verifier.getBytes(StandardCharsets.US_ASCII)));
        check(expected.equals(pkce.challenge), "PKCE S256 challenge");
        check(pkce.state.length() >= 43, "OAuth state entropy");
    }


    private static void testWidgetOptions() {
        WidgetOptions migrated = new WidgetOptions(WidgetOptions.LAYOUT_DETAILED,
                WidgetOptions.THEME_DARK, WidgetOptions.ACCENT_BLUE, 72,
                WidgetOptions.RESET_BOTH, WidgetOptions.DISPLAY_USED);
        check(WidgetOptions.STYLE_BARS.equals(migrated.layout), "legacy detailed migration");
        check(WidgetOptions.DENSITY_AUTO.equals(migrated.density), "default density");
        // 72 is equidistant from 56 and 88; prefer the stronger fill (88).
        check(migrated.opacity == 88, "legacy 72% opacity snaps to medium fill");
        WidgetOptions safe = new WidgetOptions("invalid", "invalid", "invalid", "invalid", 13,
                "invalid", "invalid", true, false, true);
        check(WidgetOptions.STYLE_AUTO.equals(safe.layout), "invalid style fallback");
        check(safe.opacity == 88, "invalid opacity fallback");
        check(WidgetOptions.ACCENT_MINT.equals(safe.accent), "invalid accent fallback");
        check(WidgetOptions.SURFACE_MATERIAL.equals(safe.surfaceStyle), "legacy surface fallback");
        check(WidgetOptions.GRAPHIC_AUTO.equals(safe.graphicScale), "legacy graphic fallback");
        check(!safe.showUpdated && safe.showRefresh, "boolean options");

        check(WidgetOptions.OPACITY_LEVELS.length == 4,
                "Widget opacity includes the more translucent option");
        check(WidgetOptions.snapOpacity(0) == 0, "background-off stays at 0");
        check(WidgetOptions.snapOpacity(36) == 36, "36% opacity has its own stop");
        check(WidgetOptions.snapOpacity(70) == 56, "legacy 70% maps to low fill");
        check(WidgetOptions.snapOpacity(94) == 100, "legacy 94% maps to full fill");
        check(WidgetOptions.opacityIndex(0) == 2, "background-off restores default opacity");
        check(WidgetOptions.opacityIndex(88) == 2, "default opacity keeps the 88% stop");
        long day = java.util.concurrent.TimeUnit.HOURS.toMillis(24);
        check(WidgetOptions.showNearbyCountdown(WidgetOptions.RESET_ADAPTIVE, day - 1),
                "adaptive countdown begins below 24 hours");
        check(!WidgetOptions.showNearbyCountdown(WidgetOptions.RESET_ADAPTIVE, day),
                "exactly 24 hours keeps the date");
        check(WidgetOptions.showNearbyCountdown(WidgetOptions.RESET_ADAPTIVE_WEEKDAY, day - 1)
                        && !WidgetOptions.showNearbyCountdown(WidgetOptions.RESET_ADAPTIVE_WEEKDAY, day),
                "weekday format uses the same 24-hour boundary");
        check(!WidgetOptions.showNearbyCountdown(WidgetOptions.RESET_ABSOLUTE, day - 1),
                "the optional mode preserves existing date formatting when disabled");

        WidgetOptions transparent = new WidgetOptions(WidgetOptions.STYLE_RINGS,
                WidgetOptions.DENSITY_COMFORTABLE, WidgetOptions.SURFACE_ONE_UI,
                WidgetOptions.GRAPHIC_MAX, WidgetOptions.THEME_LIGHT, WidgetOptions.ACCENT_VIOLET,
                0, WidgetOptions.RESET_RELATIVE, WidgetOptions.DISPLAY_REMAINING,
                false, true, false);
        check(transparent.opacity == 0, "transparent background accepted");
        check(WidgetOptions.SURFACE_ONE_UI.equals(transparent.surfaceStyle), "One UI widget style");
        check(WidgetOptions.GRAPHIC_MAX.equals(transparent.graphicScale), "maximum graphic scale");
        check(!WidgetOptions.defaults().showTitle, "widget title defaults off");
        check(WidgetOptions.defaults().opacity == WidgetOptions.DEFAULT_OPACITY,
                "default fill uses medium opacity");

        WidgetOptions low = new WidgetOptions(WidgetOptions.STYLE_RINGS,
                WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_SYSTEM, WidgetOptions.ACCENT_BLUE,
                56, WidgetOptions.RESET_HIDDEN, WidgetOptions.DISPLAY_REMAINING,
                "both", false, false, false, false, false, false);
        WidgetOptions high = new WidgetOptions(WidgetOptions.STYLE_RINGS,
                WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_SYSTEM, WidgetOptions.ACCENT_BLUE,
                100, WidgetOptions.RESET_HIDDEN, WidgetOptions.DISPLAY_REMAINING,
                "both", false, false, false, false, false, false);
        check(low.opacity == 56, "low fill strength accepted");
        check(high.opacity == 100, "full fill strength accepted");
        WidgetOptions fiveOnly = new WidgetOptions(WidgetOptions.STYLE_RINGS,
                WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_SYSTEM, WidgetOptions.ACCENT_BLUE,
                88, WidgetOptions.RESET_HIDDEN, WidgetOptions.DISPLAY_REMAINING,
                WidgetOptions.METRIC_FIVE_HOUR, false, false, false, false, false, false);
        WidgetOptions weeklyOnly = new WidgetOptions(WidgetOptions.STYLE_RINGS,
                WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_SYSTEM, WidgetOptions.ACCENT_BLUE,
                88, WidgetOptions.RESET_HIDDEN, WidgetOptions.DISPLAY_REMAINING,
                WidgetOptions.METRIC_WEEKLY, false, false, false, false, false, false);
        check(fiveOnly.singleMetric() && fiveOnly.showsFiveHour()
                        && !fiveOnly.showsWeekly(),
                "5-hour-only widget exposes one dial");
        check(weeklyOnly.singleMetric() && !weeklyOnly.showsFiveHour()
                        && weeklyOnly.showsWeekly(),
                "weekly-only widget exposes one dial");
        check(WidgetMeters.PREF_AUTO.equals(WidgetOptions.defaults().layoutPreference()),
                "default layout preference is adaptive");
        WidgetOptions dialsPref = new WidgetOptions(WidgetOptions.STYLE_DIALS,
                WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_SYSTEM, WidgetOptions.ACCENT_BLUE,
                88, WidgetOptions.RESET_HIDDEN, WidgetOptions.DISPLAY_REMAINING,
                "both", false, false, false, false, false, false);
        check(WidgetMeters.PREF_DIALS.equals(dialsPref.layoutPreference()),
                "dials layout preference preserved");
        WidgetOptions barsPref = new WidgetOptions(WidgetOptions.STYLE_BARS,
                WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_SYSTEM, WidgetOptions.ACCENT_BLUE,
                88, WidgetOptions.RESET_HIDDEN, WidgetOptions.DISPLAY_REMAINING,
                "both", false, false, false, false, false, false);
        check(WidgetMeters.PREF_BARS.equals(barsPref.layoutPreference()),
                "bars layout preference preserved");
        check(WidgetMeters.PREF_AUTO.equals(
                        new WidgetOptions(WidgetOptions.STYLE_RINGS,
                                WidgetOptions.DENSITY_AUTO, WidgetOptions.SURFACE_ONE_UI,
                                WidgetOptions.GRAPHIC_AUTO, WidgetOptions.THEME_SYSTEM,
                                WidgetOptions.ACCENT_BLUE, 88, WidgetOptions.RESET_HIDDEN,
                                WidgetOptions.DISPLAY_REMAINING, "both", false, false, false,
                                false, false, false).layoutPreference()),
                "legacy rings maps to adaptive preference");
    }

    private static void testWidgetMeters() {
        check(WidgetMeters.serialize(WidgetMeters.defaultVisible())
                        .equals("five_hour,weekly,reset_credits"),
                "default visible meters csv");
        check(WidgetMeters.serialize(WidgetMeters.fromMetricMode("five_hour"))
                        .equals("five_hour"),
                "metric mode five-hour migrates");
        check(WidgetMeters.serialize(WidgetMeters.fromMetricMode("weekly"))
                        .equals("weekly"),
                "metric mode weekly migrates");
        check(WidgetMeters.effectiveVisibleCsv("", "both")
                        .equals("five_hour,weekly,reset_credits"),
                "empty visible meters falls back to metric mode");
        check(WidgetMeters.effectiveVisibleCsv("weekly,five_hour", "both")
                        .equals("weekly,five_hour"),
                "saved visible meters keep order");

        UsageLimit spark = new UsageLimit("codex-spark", "GPT-5.3-Codex-Spark",
                "codex_bengalfox", true, false,
                new UsageWindow(40, 18000L, 600L, 0L),
                new UsageWindow(70, 604800L, 600L, 0L));
        UsageSnapshot snapshot = new UsageSnapshot("plus", true, false,
                new UsageWindow(20, 18000L, 600L, 0L),
                new UsageWindow(50, 604800L, 600L, 0L),
                java.util.Arrays.asList(spark), null, 0, System.currentTimeMillis());
        List<String> available = WidgetMeters.availableKeys(snapshot);
        check(available.equals(java.util.Arrays.asList(
                        WidgetMeters.FIVE_HOUR,
                        WidgetMeters.WEEKLY,
                        WidgetMeters.RESET_CREDITS)),
                "available meters exclude model-specific Spark limits");
        check(WidgetMeters.resolveVisibleForWidget(
                        "weekly,next_reset,five_hour,reset_credits", available, "both")
                        .equals(java.util.Arrays.asList(WidgetMeters.WEEKLY,
                                WidgetMeters.FIVE_HOUR, WidgetMeters.RESET_CREDITS)),
                "existing widgets drop the retired countdown and preserve meter order");
        check(!available.contains(WidgetMeters.limitPrimaryKey(spark))
                        && !available.contains(WidgetMeters.limitSecondaryKey(spark)),
                "Spark limit keys are not offered for widgets");
        List<String> resolved = WidgetMeters.resolveVisible(
                "five_hour,limit:codex-spark:primary,limit:missing:primary,weekly",
                available);
        check(resolved.equals(java.util.Arrays.asList(
                        WidgetMeters.FIVE_HOUR,
                        WidgetMeters.WEEKLY)),
                "resolveVisible drops Spark and stale keys and keeps order");
        check(WidgetMeters.cap(resolved, 2).equals(java.util.Arrays.asList(
                        WidgetMeters.FIVE_HOUR, WidgetMeters.WEEKLY)),
                "capacity truncates to first N meters");
        check(WidgetMeters.resolveVisibleOrDefault(
                        "limit:gone-model:primary", available, "both")
                        .equals(WidgetMeters.defaultVisible()),
                "all-stale Spark-only selection falls back to default meters");
        check(WidgetMeters.resolveVisibleOrDefault(
                        "limit:gone-model:primary", available, "weekly")
                        .equals(WidgetMeters.defaultVisible()),
                "stale Spark-only selection falls back to defaults, not single weekly");
        check(WidgetMeters.resolveVisibleOrDefault(
                        "weekly,five_hour", available, "both")
                        .equals(java.util.Arrays.asList(WidgetMeters.WEEKLY,
                                WidgetMeters.FIVE_HOUR)),
                "valid selection is not replaced by fallback");
        check(WidgetMeters.resolveVisibleForWidget(
                        "five_hour,limit:codex-spark:primary", available, "both")
                        .equals(java.util.Arrays.asList(
                                WidgetMeters.FIVE_HOUR, WidgetMeters.WEEKLY)),
                "dropping Spark restores weekly so adaptive stays multi-meter");
        check(!WidgetMeters.resolvedSingleUsageMetric(
                        "five_hour,limit:codex-spark:primary", available, "both"),
                "Spark-stripped multi selection is not single-metric");
        check(WidgetMeters.VISUAL_BATTERY_LIST.equals(WidgetMeters.resolveHomeVisualStyle(
                        WidgetMeters.PREF_AUTO,
                        WidgetMeters.resolvedSingleUsageMetric(
                                "five_hour,limit:codex-spark:primary", available, "both"),
                        2, 2, 156, 110)),
                "adaptive tall stays bars after Spark keys are stripped");
        check(WidgetMeters.resolvedSingleUsageMetric("five_hour", available, "five_hour"),
                "intentional five-hour-only selection stays single-metric");
        check(WidgetMeters.lockSlotCapacity() == 2, "lock widgets cap at two meters");
        check(WidgetMeters.shortLabel(WidgetMeters.limitPrimaryKey(spark), snapshot)
                        .equals("Spark 5h"),
                "limit primary short label still formats from display name");
        check(WidgetMeters.shortLabel(WidgetMeters.limitSecondaryKey(spark), snapshot)
                        .equals("Spark W"),
                "limit secondary short label still formats from display name");
        check(WidgetMeters.shortLabel(WidgetMeters.FIVE_HOUR, snapshot).equals("5h"),
                "five-hour short label");
        check(WidgetMeters.shortLabel(WidgetMeters.WEEKLY, snapshot).equals("Wk"),
                "weekly short label");

        check(WidgetMeters.VISUAL_RINGS.equals(WidgetMeters.resolveHomeVisualStyle(
                        WidgetMeters.PREF_AUTO, false, 1, 2, 70, 110)),
                "auto short both uses rings");
        check(WidgetMeters.VISUAL_FOUR_DIALS.equals(WidgetMeters.resolveHomeVisualStyle(
                        WidgetMeters.PREF_AUTO, false, 1, 4, 70, 250)),
                "auto wide short both uses four dials");
        check(WidgetMeters.VISUAL_BATTERY_LIST.equals(WidgetMeters.resolveHomeVisualStyle(
                        WidgetMeters.PREF_AUTO, false, 2, 2, 156, 110)),
                "auto tall both uses battery list");
        check(WidgetMeters.VISUAL_DIALS.equals(WidgetMeters.resolveHomeVisualStyle(
                        WidgetMeters.PREF_AUTO, true, 2, 2, 156, 110)),
                "auto tall single uses dials");
        check(WidgetMeters.VISUAL_FOUR_DIALS.equals(WidgetMeters.resolveHomeVisualStyle(
                        WidgetMeters.PREF_DIALS, false, 2, 2, 156, 110)),
                "forced dials never returns battery list");
        check(WidgetMeters.VISUAL_BATTERY_LIST.equals(WidgetMeters.resolveHomeVisualStyle(
                        WidgetMeters.PREF_BARS, true, 1, 2, 70, 110)),
                "forced bars always returns battery list");
        check(WidgetMeters.slotCapacity(WidgetMeters.VISUAL_BATTERY_LIST, 70) == 2,
                "short bars capacity is 2");
        check(WidgetMeters.slotCapacity(WidgetMeters.VISUAL_BATTERY_LIST, 156) == 4,
                "tall bars capacity is 4");
        check(WidgetMeters.slotCapacity(WidgetMeters.VISUAL_FOUR_DIALS, 70) == 4,
                "four dials capacity is 4");
        check(WidgetMeters.slotCapacity(WidgetMeters.VISUAL_RINGS, 70) == 2,
                "rings capacity is 2");
        System.out.println("Widget meter catalog, capacity, and layout preference checks passed.");
    }

    private static void testOnboardingFlow() {
        check(OnboardingFlow.launchAction(false, false, false)
                        == OnboardingFlow.LAUNCH_ONBOARDING,
                "fresh install opens onboarding");
        check(OnboardingFlow.launchAction(false, true, false)
                        == OnboardingFlow.LAUNCH_MAIN_AND_COMPLETE,
                "signed-in upgrade is not interrupted");
        check(OnboardingFlow.launchAction(false, true, true)
                        == OnboardingFlow.LAUNCH_ONBOARDING,
                "OAuth return reaches onboarding completion");
        check(OnboardingFlow.launchAction(true, false, false)
                        == OnboardingFlow.LAUNCH_MAIN,
                "completed onboarding stays completed after sign-out");
        check(OnboardingFlow.initialStep(OnboardingFlow.STEP_USAGE, false, false)
                        == OnboardingFlow.STEP_USAGE,
                "incomplete onboarding resumes saved page");
        check(OnboardingFlow.initialStep(OnboardingFlow.STEP_WELCOME, true, true)
                        == OnboardingFlow.STEP_COMPLETE,
                "successful OAuth opens completion page");
        check(OnboardingFlow.initialStep(OnboardingFlow.STEP_WELCOME, false, true)
                        == OnboardingFlow.STEP_ACCOUNT,
                "failed OAuth returns to account page");
        check(OnboardingFlow.nextStep(OnboardingFlow.STEP_COMPLETE)
                        == OnboardingFlow.STEP_COMPLETE,
                "next step clamps at completion");
        check(OnboardingFlow.previousStep(OnboardingFlow.STEP_WELCOME)
                        == OnboardingFlow.STEP_WELCOME,
                "previous step clamps at welcome");
        check(OnboardingFlow.normalizeStep(99) == OnboardingFlow.STEP_WELCOME,
                "invalid persisted page resets safely");
    }

    private static void testOAuthBrowserPage() {
        String success = OAuthBrowserPage.render(
                "Connected <securely> & ready.", true, "codexmeter://auth/complete");
        check(success.contains("You’re connected"), "browser success title");
        check(success.contains("Codex Meter</a>"), "browser app return action");
        check(success.contains("prefers-color-scheme:dark"), "browser One UI light and dark themes");
        check(success.contains("border-radius:28px"), "browser One UI rounded card");
        check(success.contains("Connected &lt;securely&gt; &amp; ready."),
                "browser message HTML escaping");
        check(success.contains("setTimeout"), "successful browser page automatically returns");

        String failure = OAuthBrowserPage.render(
                "Denied", false, "codexmeter://auth/complete");
        check(failure.contains("Let’s try that again"), "browser failure title");
        check(failure.contains("Back to Codex Meter"), "browser failure return action");
        check(!failure.contains("setTimeout"), "failure page waits for user");

        String escapedScript = OAuthBrowserPage.javascriptString("x'\\\n\u2028");
        check("x\\'\\\\\\n\\u2028".equals(escapedScript), "browser script escaping");
    }

    private static String jwt(String payload) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return encoder.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "." +
                encoder.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".x";
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError("Failed: " + name);
    }
}
