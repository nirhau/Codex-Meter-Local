# Codex Meter Local

An unofficial Android client for viewing Codex quota and banked reset credits
on a signed-in ChatGPT account. This is a fork of [Bennett's Codex Meter][upstream]
based on [v2.8.0][base]. Its Android package is **dev.codexmeter.local**, so it
can be installed alongside the upstream app.

## Differences from upstream Android v2.8.0

- **Banked resets are read-only.** The dashboard still shows the credit count,
  upcoming expiries, and local expiry reminders. The fork removes the actions
  that spend a reset from the dashboard and widgets.
- **The app restricts its HTTP requests.** Its transport allows only the
  documented usage, credit inventory, token and revocation routes with their
  exact methods and HTTPS paths, and disables redirects. Browser sign-in and
  local token encryption use the upstream approach.
- **Progress-bar widgets put reset information on each meter.** The quota
  bars show their own renewals and the credits bar shows the nearest expiry.
  The fork removes the standalone next-reset meter. Each widget can use a
  countdown for events within 24 hours and a weekday/date for later events.
- **The widget editor adds a 36% opacity stop and a Material You accent.**
  It also previews the current size or three presets, and can pin the preview
  while you scroll. Large progress bars have separate switches for the refresh
  button and the last successful update time. The tap action is independent.
- **This fork builds the Android phone app and home-screen widgets.** Wear OS,
  Samsung lock-screen/AOD widgets, Now Bar, the APK updater, long-term usage
  history, and settings, credential and diagnostic exports are outside its scope.

## Connection and account data

Sign-in uses the system browser, OAuth with PKCE, and a loopback callback. The
app encrypts the renewable session with an Android Keystore–backed key. Usage
and credit reads and OAuth refresh and revocation go directly to chatgpt.com
and auth.openai.com. The app transport checks the method and exact HTTPS path
and disables redirects. See [Android networking](android/README.md#app-networking).

The ChatGPT backend routes are implementation details. Changes to the service
can affect sign-in or data retrieval. The project is independent of OpenAI
and Samsung.

## Build and verify

Use JDK 21, Android SDK Platform 36, and Build Tools 36.0.0. Set **JAVA_HOME**
and **ANDROID_SDK_ROOT**. From a Git checkout, restore the pinned upstream
One UI/SESL build cache and run:

~~~sh
git archive b36c70e6948b241c6f760fca2ce927a907e00f7a android/vendor/m2 | tar -xf -
./run-tests.sh
./lint.sh
./build.sh
~~~

If the base commit is missing from a shallow clone, fetch [upstream v2.8.0][base]
first. The APK lands under **android/dist/** and uses your local signing key.
See [Android build instructions](android/README.md) for Windows and update
compatibility.

## Upstream review

The **Upstream review** workflow runs daily at 09:17 Israel time. It checks
upstream's latest stable release and compares `main` with the last reviewed
baseline. It flags changes to Android home widgets, Codex usage and credits,
sign-in, app permissions and dependencies, with links in the run summary.
Runs with no relevant changes or a previously reported set leave the summary
empty. The filter is a starting point for manual review.

Use **Actions → Upstream review → Run workflow** to run the same check on
demand. Select `alpha` to see relevant development changes since its common
ancestor with upstream `main`. After reviewing `main`, update
[`upstream-review-baseline.json`](.github/upstream-review-baseline.json) to the
reviewed commit and stable tag. Review results stay in Actions. The workflow
has read-only repository permissions and leaves branch contents untouched.

## License

[MIT](LICENSE). Upstream copyright and attribution are retained. Build
dependencies have their own terms. See [third-party sources and
licenses](android/README.md#third-party-sources-and-licenses).

[upstream]: https://github.com/BenItBuhner/Codex-Meter
[base]: https://github.com/BenItBuhner/Codex-Meter/tree/v2.8.0
