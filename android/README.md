# Android build

The Android project contains the phone app (**app/**), shared Java code
(**shared/**), and offline tests (**tests/**). The app supports Android 8.0
(API 26) and later and targets API 36.

## Commands

Restore the upstream cache as shown in the [root README](../README.md). Run
**./run-tests.sh**, **./lint.sh**, or **./build.sh** from a Bash shell. The
build script uses Gradle 9.6.1 via the wrapper, creates a local signing key if
needed, and writes a signed APK and checksum to **android/dist/**.

On Windows with Gradle 9.6.1 on PATH, run:

~~~powershell
gradle -p android :app:assembleDebug :app:lintRelease
~~~

The debug APK is suitable for a fresh test install. For a locally signed
release, run **./build.sh** from Bash or supply your own PKCS#12 keystore at
**android/.local-signing/codex-meter-local.p12** (alias **codexmeter**) with
the matching password in **android/.local-signing/password**. Keep both files
private. Android requires the same package and signing key for an in-place
update. The Gradle properties **demoVersionCode** and **demoVersionName**
override the local build version.

The Windows emulator smoke test is **tests/run-phone-smoke.ps1**. It uses a
locally signed release and synthetic credentials and quota data.

## App networking

The Android HTTP client permits these requests and disables redirects.

| Method | Endpoint |
| --- | --- |
| GET | https://chatgpt.com/backend-api/wham/usage |
| GET | https://chatgpt.com/backend-api/wham/rate-limit-reset-credits |
| POST | https://auth.openai.com/oauth/token |
| POST | https://auth.openai.com/oauth/revoke |

Sign-in opens https://auth.openai.com/oauth/authorize in the system browser.
The allowlist covers the app's HTTP transport. Device-wide restrictions
require a firewall or equivalent system policy.

## Third-party sources and licenses

The pinned upstream cache supplies the One UI/SESL build artifacts. The
source repositories document their terms.

- [OneUI Design](https://github.com/tribalfs/oneui-design)
- [SESL AndroidX](https://github.com/tribalfs/sesl-androidx)
- [SESL Material Components](https://github.com/tribalfs/sesl-material-components-android)
- [One UI Icons](https://github.com/OneUIProject/oneui-icons)

The upstream AARs include Samsung font assets. Verify their redistribution
terms before making a compiled APK a public release.
