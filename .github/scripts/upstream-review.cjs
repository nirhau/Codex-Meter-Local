const { execFileSync } = require('node:child_process');
const { createHash } = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const baseline = require('../upstream-review-baseline.json');

const slug = 'BenItBuhner/Codex-Meter';
const upstream = `https://github.com/${slug}`;

function classify(file) {
  if (/^android\/(?:gradle\/(?:wrapper\/gradle-wrapper\.properties|libs\.versions\.toml)|(?:(?:app|shared)\/)?(?:build\.gradle(?:\.kts)?|settings\.gradle(?:\.kts)?|gradle\.properties))$/.test(file)) {
    return 'Android build and dependencies';
  }
  if (!/^android\/(?:app|shared)\/src\/main\//.test(file)) return null;

  const name = file.split('/').at(-1);
  if (name === 'AndroidManifest.xml' || /network_security_config/i.test(name)) {
    return 'Permissions and networking';
  }
  if (/^(?:SamsungLock|LockWidget|Wear|NowBar|LiveMonitor)|^widget_lock|^Reset(?:Credit)?(?:Auto|Consume|Redeem)/i.test(name)) {
    return null;
  }
  if (/^(?:CodexUsageWidget|Widget|AppWidget|activity_widget|widget_)/i.test(name)) {
    return 'Android home widgets';
  }
  if (/^Codex.*(?:Usage|Limit)|^Usage(?:Api|Snapshot|Parser|Window|Limit|Format)|^ResetCredit(?:Api|Parser|Snapshot|Reminder)|^ResetNotification|^RefreshScheduler|^UsageRefreshJob/i.test(name)) {
    return 'Codex quota, credits, and refresh';
  }
  if (/^(?:Codex.*)?(?:OAuth|Auth|SecureToken|OpenAiConnection|SignIn|Account|Session|Pkce)|Keystore/i.test(name)) {
    return 'Sign-in and token storage';
  }
  return null;
}

function parseChanges(raw) {
  const fields = raw.split('\0');
  const found = [];
  for (let i = 0; i < fields.length - 1; i += 2) {
    const [metadata, file] = [fields[i], fields[i + 1]];
    const category = classify(file);
    if (category) found.push({ category, file, metadata });
  }
  return found;
}

function fingerprint(releaseTag, changes) {
  const signatures = changes.map(({ metadata, file }) => `${metadata}\0${file}`).sort();
  return createHash('sha256').update(JSON.stringify([releaseTag, signatures])).digest('hex');
}

function report({ channel, base, head, release, changes }) {
  const lines = [
    `# Upstream review · ${channel}`,
    '',
    `[Compare ${base.slice(0, 7)} with ${head.slice(0, 7)}](${upstream}/compare/${base}...${head})`,
  ];
  if (release) lines.push('', `New stable release [${release}](${upstream}/releases/tag/${encodeURIComponent(release)}).`);

  const order = ['Sign-in and token storage', 'Permissions and networking',
    'Codex quota, credits, and refresh', 'Android home widgets', 'Android build and dependencies'];
  for (const category of order) {
    const group = changes.filter((change) => change.category === category);
    if (!group.length) continue;
    lines.push('', `## ${category} (${group.length})`, '');
    for (const { file, metadata } of group.slice(0, 8)) {
      const revision = metadata.endsWith(' D') ? base : head;
      const url = file.split('/').map(encodeURIComponent).join('/');
      const label = file.replace(/[\[\]\\]/g, '\\$&').replace(/[\r\n]/g, ' ');
      lines.push(`- [${label}](${upstream}/blob/${revision}/${url})`);
    }
    if (group.length > 8) lines.push(`- ${group.length - 8} more in the comparison`);
  }
  lines.push('', 'Review the linked changes to decide which fixes to port or whether to evaluate a broader upgrade.');
  return `${lines.join('\n')}\n`;
}

async function github(endpoint) {
  const headers = { Accept: 'application/vnd.github+json' };
  if (process.env.GH_TOKEN) headers.Authorization = `Bearer ${process.env.GH_TOKEN}`;
  const response = await fetch(`https://api.github.com/repos/${slug}/${endpoint}`, {
    headers, signal: AbortSignal.timeout(20_000),
  });
  if (!response.ok) throw new Error(`GitHub ${endpoint} returned HTTP ${response.status}`);
  return response.json();
}

function sha(value) {
  if (!/^[a-f0-9]{40}$/.test(value)) throw new Error('Expected a Git commit SHA');
  return value;
}

function diff(base, head, temp) {
  if (base === head) return [];
  const directory = fs.mkdtempSync(path.join(temp, 'upstream-review-git-'));
  const git = (...args) => execFileSync('git', ['-C', directory, ...args], {
    encoding: 'utf8', timeout: 90_000, maxBuffer: 12 * 1024 * 1024,
  });
  git('init', '--bare');
  git('-c', 'protocol.version=2', 'fetch', '--depth=1', '--filter=blob:none', '--no-tags',
    `${upstream}.git`, base, head);
  return parseChanges(git('diff', '--raw', '--no-abbrev', '--no-renames', '--no-ext-diff', '-z',
    base, head, '--', 'android'));
}

async function run() {
  const channel = process.env.REVIEW_CHANNEL || 'main';
  if (channel !== 'main' && channel !== 'alpha') throw new Error(`Unknown channel ${channel}`);
  const temp = process.env.RUNNER_TEMP || os.tmpdir();
  const [ref, stableRelease] = await Promise.all([
    github(`git/ref/heads/${channel}`),
    channel === 'main' ? github('releases/latest') : null,
  ]);
  const head = sha(ref.object.sha);
  const base = channel === 'main' ? sha(baseline.mainCommit)
    : sha((await github(`compare/main...${head}?per_page=1`)).merge_base_commit.sha);
  const release = stableRelease && stableRelease.tag_name !== baseline.stableTag
    ? stableRelease.tag_name : '';
  if (release && !/^[\w.-]+$/.test(release)) throw new Error('Unexpected release tag format');
  const changes = diff(base, head, temp);
  const hasChanges = Boolean(release || changes.length);
  if (process.env.GITHUB_OUTPUT) {
    fs.appendFileSync(process.env.GITHUB_OUTPUT, `channel=${channel}\nhas_changes=${hasChanges}\n`);
  }
  if (!hasChanges) {
    console.log('No changes flagged for review.');
    return;
  }

  const summary = report({ channel, base, head, release, changes });
  if (!process.env.GITHUB_OUTPUT) {
    process.stdout.write(summary);
    return;
  }
  const key = fingerprint(release, changes);
  fs.writeFileSync(path.join(temp, 'upstream-review.md'), summary);
  fs.writeFileSync(path.join(temp, 'upstream-review-seen'), `${key}\n`);
  fs.appendFileSync(process.env.GITHUB_OUTPUT, `fingerprint=${key}\n`);
}

if (require.main === module) {
  run().catch((error) => {
    console.error(error.message);
    process.exitCode = 1;
  });
}

module.exports = { classify, parseChanges, fingerprint, report };
