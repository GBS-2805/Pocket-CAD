#!/usr/bin/env node
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const argv = process.argv.slice(2);

function argValue(flag, fallback = null) {
  const index = argv.indexOf(flag);
  return index >= 0 && index + 1 < argv.length ? argv[index + 1] : fallback;
}

const reportPath = argValue('--report');
const jsonPath = argValue('--json');
const failOnDrift = argv.includes('--fail-on-drift');

function readRoot(relativePath) {
  return fs.readFileSync(path.join(root, relativePath), 'utf8');
}

function parseSemver(value) {
  const match = String(value).match(/(\d+)\.(\d+)(?:\.(\d+))?/);
  if (!match) return null;
  return [Number(match[1]), Number(match[2]), Number(match[3] ?? 0)];
}

function compareSemver(a, b) {
  const pa = parseSemver(a);
  const pb = parseSemver(b);
  if (!pa || !pb) return 0;
  for (let i = 0; i < 3; i++) {
    if (pa[i] !== pb[i]) return pa[i] - pb[i];
  }
  return 0;
}

function isStableVersion(version) {
  return /^\d+\.\d+(?:\.\d+)?$/.test(String(version).trim());
}

function maxStable(versions) {
  const stable = versions.filter(isStableVersion);
  stable.sort(compareSemver);
  return stable.at(-1) ?? null;
}

async function fetchText(url) {
  const response = await fetch(url, {
    headers: { 'user-agent': 'formia-toolchain-drift-check' },
    signal: AbortSignal.timeout(30_000),
  });
  if (!response.ok) {
    throw new Error(`${response.status} ${response.statusText} for ${url}`);
  }
  return await response.text();
}

async function fetchJson(url) {
  return JSON.parse(await fetchText(url));
}

function localSettings() {
  const manifest = JSON.parse(readRoot('app/src/main/assets/kernel/kernel-manifest.json'));
  const versionsToml = readRoot('gradle/libs.versions.toml');
  const buildGradle = readRoot('app/build.gradle.kts');
  const wrapperProperties = readRoot('gradle/wrapper/gradle-wrapper.properties');
  const workflow = readRoot('.github/workflows/android-ci.yml');

  const versionValue = (key) => versionsToml.match(new RegExp(`^\\s*${key}\\s*=\\s*"([^"]+)"`, 'm'))?.[1] ?? null;
  const wrapperMatch = wrapperProperties.match(/gradle-([0-9.]+)-(?:bin|all)\.zip/);
  const compileMajor = buildGradle.match(/compileSdk\s*\{\s*version\s*=\s*release\((\d+)\)/)?.[1] ?? null;
  const compileMinor = buildGradle.match(/compileSdk\s*\{[\s\S]*?minorApiLevel\s*=\s*(\d+)/)?.[1] ?? null;
  const targetSdk = buildGradle.match(/targetSdk\s*=\s*(\d+)/)?.[1] ?? null;
  const minSdk = buildGradle.match(/minSdk\s*=\s*(\d+)/)?.[1] ?? null;
  const nodeMatrixMatch = workflow.match(/node-version:\s*\[\s*([0-9,\s]+)\]/);
  const nodeMatrix = nodeMatrixMatch
    ? nodeMatrixMatch[1].split(',').map((part) => Number(part.trim())).filter(Number.isInteger)
    : [];

  return {
    manifoldVersion: manifest.version,
    agp: versionValue('agp'),
    kotlin: versionValue('kotlin'),
    gradle: wrapperMatch?.[1] ?? null,
    compileSdk: compileMajor ? (compileMinor ? `${compileMajor}.${compileMinor}` : compileMajor) : null,
    targetSdk,
    minSdk,
    nodeMatrix,
  };
}

function findUnpinnedActions() {
  const workflowsDir = path.join(root, '.github/workflows');
  const findings = [];
  for (const fileName of fs.readdirSync(workflowsDir).sort()) {
    if (!/\.ya?ml$/.test(fileName)) continue;
    const lines = fs.readFileSync(path.join(workflowsDir, fileName), 'utf8').split('\n');
    lines.forEach((line, index) => {
      const match = line.match(/^\s*-?\s*uses:\s*([^\s#]+)/);
      if (!match) return;
      const spec = match[1].replace(/^['"]|['"]$/g, '');
      if (spec.startsWith('./') || spec.startsWith('docker://')) return;
      if (/@[0-9a-f]{40}$/i.test(spec)) return;
      findings.push({
        area: `CI action pinning (${fileName}:${index + 1})`,
        current: spec,
        latest: 'Pin to a full 40-character commit SHA',
        detail: 'Mutable action tags can change between runs.',
      });
    });
  }
  return findings;
}

async function main() {
  const local = localSettings();
  const findings = [];
  const checks = [];

  const addFinding = (area, current, latest, detail) => {
    findings.push({ area, current, latest, detail });
  };

  const runCheck = async (name, fn) => {
    try {
      await fn();
      checks.push({ name, ok: true });
    } catch (error) {
      checks.push({ name, ok: false, error: String(error?.message ?? error) });
      throw error;
    }
  };

  await runCheck('manifold', async () => {
    const latest = await fetchJson('https://registry.npmjs.org/manifold-3d/latest');
    if (compareSemver(latest.version, local.manifoldVersion) > 0) {
      addFinding(
        'Manifold kernel',
        local.manifoldVersion,
        latest.version,
        'New manifold-3d release. Re-pin JS/WASM/LICENSE, hashes, fixtures, and rerun kernel/parity tests.',
      );
    }
  });

  await runCheck('node', async () => {
    const releases = await fetchJson('https://nodejs.org/dist/index.json');
    const latestByMajor = new Map();
    for (const release of releases) {
      const major = Number(release.version.match(/^v(\d+)\./)?.[1]);
      if (!Number.isInteger(major)) continue;
      if (!latestByMajor.has(major)) latestByMajor.set(major, release);
    }
    // Node keeps up to three LTS lines active at once: Active LTS plus two Maintenance LTS lines.
    const activeLts = [...latestByMajor.values()]
      .filter((release) => release.lts !== false)
      .sort((a, b) => compareSemver(a.version, b.version))
      .slice(-3);
    const expectedMajors = activeLts.map((release) => Number(release.version.match(/^v(\d+)/)[1]));
    const missing = activeLts.filter(
      (release) => !local.nodeMatrix.includes(Number(release.version.match(/^v(\d+)/)[1])),
    );
    if (missing.length > 0) {
      addFinding(
        'Node.js LTS versions',
        local.nodeMatrix.length ? local.nodeMatrix.map((v) => `${v}.x`).join(', ') : 'none parsed',
        activeLts.map((release) => `${release.version} (${release.lts})`).join(', '),
        `CI kernel matrix is missing active LTS line(s): ${missing
          .map((release) => `${release.version} (${release.lts})`)
          .join(', ')}. Expected majors: ${expectedMajors.join(', ')}.`,
      );
    }
  });

  await runCheck('agp', async () => {
    const xml = await fetchText(
      'https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml',
    );
    const versions = [...xml.matchAll(/<version>([^<]+)<\/version>/g)].map((match) => match[1]);
    const latest = maxStable(versions);
    if (latest && local.agp && compareSemver(latest, local.agp) > 0) {
      addFinding('Android Gradle Plugin', local.agp, latest, 'New stable AGP release available.');
    }
  });

  await runCheck('kotlin', async () => {
    const xml = await fetchText(
      'https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-gradle-plugin/maven-metadata.xml',
    );
    const versions = [...xml.matchAll(/<version>([^<]+)<\/version>/g)].map((match) => match[1]);
    const latest = maxStable(versions);
    if (latest && local.kotlin && compareSemver(latest, local.kotlin) > 0) {
      addFinding('Kotlin Gradle plugin', local.kotlin, latest, 'New stable Kotlin release available.');
    }
  });

  await runCheck('gradle', async () => {
    const current = await fetchJson('https://services.gradle.org/versions/current');
    if (current?.version && local.gradle && compareSemver(current.version, local.gradle) > 0) {
      addFinding(
        'Gradle wrapper',
        local.gradle,
        current.version,
        'New stable Gradle release available; update gradle-wrapper.properties and wrapper jar together.',
      );
    }
  });

  await runCheck('androidSdk', async () => {
    const xml = await fetchText('https://dl.google.com/android/repository/repository2-3.xml');
    const platforms = [
      ...new Set([...xml.matchAll(/path="platforms;android-([^"]+)"/g)].map((match) => match[1])),
    ];
    const latest = maxStable(platforms.map((value) => value.replace(/^android-/, '')));
    if (latest && local.compileSdk && compareSemver(latest, local.compileSdk) > 0) {
      addFinding(
        'Android SDK platform',
        `compileSdk ${local.compileSdk}, targetSdk ${local.targetSdk ?? 'unknown'}, minSdk ${local.minSdk ?? 'unknown'}`,
        `platform ${latest}`,
        'Newer stable Android platform is published. Check compileSdk/targetSdk before upgrading.',
      );
    }
  });

  findings.push(...findUnpinnedActions());

  const generatedAt = new Date().toISOString();
  const report = {
    generatedAt,
    repository: process.env.GITHUB_REPOSITORY ?? 'GBS-2805/Pocket-CAD',
    local,
    checks,
    drift: findings.length > 0,
    findings,
  };

  const lines = [
    '# Toolchain drift report',
    '',
    `Generated: ${generatedAt}`,
    '',
    '| Area | Current | Latest | Detail |',
    '| --- | --- | --- | --- |',
    ...findings.map(
      (finding) =>
        `| ${finding.area} | ${String(finding.current).replace(/\|/g, '\\|')} | ${String(
          finding.latest,
        ).replace(/\|/g, '\\|')} | ${String(finding.detail).replace(/\|/g, '\\|')} |`,
    ),
    '',
    findings.length === 0
      ? 'No drift detected.'
      : `${findings.length} drift finding(s). Update pins deliberately, then rerun the full CI workflow.`,
    '',
  ];
  const markdown = lines.join('\n');

  if (reportPath) fs.writeFileSync(reportPath, markdown);
  if (jsonPath) fs.writeFileSync(jsonPath, JSON.stringify(report, null, 2) + '\n');
  process.stdout.write(markdown);

  if (failOnDrift && report.drift) {
    process.exitCode = 1;
  }
}

main().catch((error) => {
  console.error(`Toolchain drift check failed: ${String(error?.stack ?? error)}`);
  process.exitCode = 2;
});
