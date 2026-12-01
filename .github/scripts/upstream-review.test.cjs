const { test } = require('node:test');
const assert = require('node:assert/strict');
const { classify, parseChanges, fingerprint, report } = require('./upstream-review.cjs');

const source = 'android/app/src/main/java/dev/bennett/codexmeter/';
const oldBlob = 'a'.repeat(40);
const newBlob = 'b'.repeat(40);
const modification = (file, blob = newBlob) => `:100644 100644 ${oldBlob} ${blob} M\0${file}\0`;

test('matches relevant Android files and leaves unrelated platform and redemption files out', () => {
  assert.equal(classify(`${source}OAuthClient.java`), 'Sign-in and token storage');
  assert.equal(classify(`${source}UsageParser.java`), 'Codex quota, credits, and refresh');
  assert.equal(classify(`${source}CodexUsageWidget.java`), 'Android home widgets');
  assert.equal(classify('android/app/src/main/res/xml/network_security_config.xml'), 'Permissions and networking');
  assert.equal(classify('android/gradle/libs.versions.toml'), 'Android build and dependencies');
  assert.equal(classify(`${source}ResetCreditAutoUse.java`), null);
  assert.equal(classify(`${source}SamsungLockWidgetSupport.java`), null);
  assert.equal(classify('android/wear/build.gradle.kts'), null);
  assert.equal(classify('ios/WidgetRenderer.swift'), null);
});

test('the report key follows relevant content and stable releases, regardless of unrelated changes', () => {
  const file = `${source}WidgetRenderer.java`;
  const changes = parseChanges(modification(file));
  assert.equal(changes.length, 1);
  assert.deepEqual(parseChanges(''), []);
  assert.equal(fingerprint('', changes), fingerprint('', parseChanges(
    modification(`${source}ClaudeClient.java`) + modification(file))));
  assert.notEqual(fingerprint('', changes), fingerprint('', parseChanges(modification(file, 'c'.repeat(40)))));
  assert.notEqual(fingerprint('', changes), fingerprint('v3.0.0', changes));
});

test('deleted files link to the reviewed revision and a stable release links to its tag', () => {
  const file = `${source}WidgetRenderer.java`;
  const markdown = report({
    channel: 'main', base: oldBlob, head: newBlob, release: 'v3.0.0',
    changes: parseChanges(`:100644 000000 ${oldBlob} ${'0'.repeat(40)} D\0${file}\0`),
  });
  assert.ok(markdown.includes(`/blob/${oldBlob}/${file}`));
  assert.ok(markdown.includes('/releases/tag/v3.0.0'));
});
