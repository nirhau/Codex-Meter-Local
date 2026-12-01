# Codex Meter Local

An unofficial Android client for viewing Codex quota and banked reset credits
on a signed-in ChatGPT account. This is a fork of [Bennett's Codex Meter][upstream]
based on [v2.8.0][base]. Its Android package is **dev.codexmeter.local**, so it
can be installed alongside the upstream app.

- View quota renewals and the next banked reset expiry. Set local reminders for
  expiry and quota resets.
- Customize the home-screen widget by size, layout, background opacity, accent,
  and date format. Android 12+ can provide a Material You accent.
- Preview several widget sizes and optionally pin the preview while editing.
  Large progress bars can show a refresh button, last updated time, or both.
  Tapping the widget has its own action.
- Banked resets are read-only. The phone app omits automatic APK updates,
  settings and credential exports, telemetry, and companion apps.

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

## License

[MIT](LICENSE). Upstream copyright and attribution are retained. Build
dependencies have their own terms. See [third-party sources and
licenses](android/README.md#third-party-sources-and-licenses).

[upstream]: https://github.com/BenItBuhner/Codex-Meter
[base]: https://github.com/BenItBuhner/Codex-Meter/tree/v2.8.0
