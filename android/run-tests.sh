#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
JSON_JAR="${JSON_JAR:-}"

if [[ -z "$JSON_JAR" ]]; then
  for candidate in /mnt/data/toolcache/json-20250517.jar "$ROOT/build/test-libs/json-20250517.jar"; do
    if [[ -f "$candidate" ]]; then JSON_JAR="$candidate"; break; fi
  done
fi

if [[ -z "$JSON_JAR" ]]; then
  CACHE="$ROOT/build/test-libs"
  mkdir -p "$CACHE"
  JSON_JAR="$CACHE/json-20250517.jar"
  if [[ -n "${CAAS_ARTIFACTORY_MAVEN_REGISTRY:-}" && -n "${CAAS_ARTIFACTORY_READER_USERNAME:-}" ]]; then
    curl -fsSL -u "${CAAS_ARTIFACTORY_READER_USERNAME}:${CAAS_ARTIFACTORY_READER_PASSWORD}" \
      "https://${CAAS_ARTIFACTORY_MAVEN_REGISTRY}/org/json/json/20250517/json-20250517.jar" \
      -o "$JSON_JAR"
  else
    curl -fsSL "https://repo1.maven.org/maven2/org/json/json/20250517/json-20250517.jar" -o "$JSON_JAR"
  fi
fi

mkdir -p "$ROOT/build"
OUT="$(mktemp -d "$ROOT/build/tests.XXXXXX")"
TEST_CLASSPATH="$OUT:$JSON_JAR"
if command -v cygpath >/dev/null 2>&1; then
  TEST_CLASSPATH="$(cygpath -w "$OUT");$(cygpath -w "$JSON_JAR")"
fi

javac -encoding UTF-8 -cp "$JSON_JAR" -d "$OUT" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/UsageWindow.java" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/UsageCredits.java" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/UsageLimit.java" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/DashboardSections.java" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/WidgetMeters.java" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/UsageSnapshot.java" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/UsagePace.java" \
  "$ROOT/shared/src/main/java/dev/bennett/codexmeter/AdaptiveRefreshPolicy.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/UsageParser.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/CelebrationDetector.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/RateLimitResetCredit.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/ResetCreditsSnapshot.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/ResetCreditExpiryReminder.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/Pkce.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/JwtClaims.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/WidgetOptions.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/OnboardingFlow.java" \
  "$ROOT/app/src/main/java/dev/bennett/codexmeter/OAuthBrowserPage.java" \
  "$ROOT/tests/ParserSelfTest.java"

java -ea -cp "$TEST_CLASSPATH" dev.bennett.codexmeter.ParserSelfTest

# Check the application transport and permissions before building the APK.
APP="$ROOT/app/src/main"
MANIFEST="$APP/AndroidManifest.xml"
if grep -Eq 'REQUEST_INSTALL_PACKAGES|POST_PROMOTED_NOTIFICATIONS' "$MANIFEST"; then
  echo "Unexpected permission in Android manifest" >&2
  exit 1
fi
if grep -R -n 'rate-limit-reset-credits/consume' "$APP"; then
  echo "Reset redemption route in application source" >&2
  exit 1
fi
TRANSPORT_COUNT="$(grep -R -l 'openConnection(' "$APP/java" | wc -l | tr -d ' ')"
test "$TRANSPORT_COUNT" -eq 1
grep -Fq 'setInstanceFollowRedirects(false)' "$APP/java/dev/bennett/codexmeter/OpenAiConnection.java"
grep -q 'dev.bennett.codexmeter.CodexUsageWidget' "$MANIFEST"
grep -q 'dev.bennett.codexmeter.ResetCreditExpiryReceiver' "$MANIFEST"
