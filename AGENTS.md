# Repository guidance

This branch contains Codex Meter Local, the Android phone fork. For build and
test commands, see [README.md](README.md) and [android/README.md](android/README.md).

Keep the app's requests in the centralized OpenAI connection policy. Preserve
settings for existing widget IDs and test the launcher with synthetic data.
Never commit signing keys, test account state, Android build output, or APKs.

Keep general widget improvements in focused commits so they can be adapted
for upstream. Keep changes to the fork's product scope and network policy in
separate commits. Refer to the upstream repository for its current contribution
and release process.
