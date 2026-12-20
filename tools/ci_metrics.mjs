#!/usr/bin/env node
/**
 * Measures recent GitHub Actions job duration and pass rate without third-party packages.
 * Usage: node tools/ci_metrics.mjs [--repo owner/name] [--workflow android-ci.yml]
 *        [--job android-webview-test] [--limit 15] [--json out.json]
 * Set GITHUB_TOKEN to avoid low unauthenticated API rate limits.
 */
const argv = process.argv.slice(2);

function argValue(flag, fallback = null) {
  const index = argv.indexOf(flag);
  return index >= 0 && index + 1 < argv.length ? argv[index + 1] : fallback;
}

const repo = argValue('--repo', 'GBS-2805/Pocket-CAD');
const workflow = argValue('--workflow', 'android-ci.yml');
const jobPrefix = argValue('--job', 'android-webview-matrix');
const limit = Math.max(1, Math.min(50, Number(argValue('--limit', '15')) || 15));
const jsonPath = argValue('--json');
const token = process.env.GITHUB_TOKEN || process.env.GH_TOKEN || '';

async function getJson(url) {
  const headers = {
    accept: 'application/vnd.github+json',
    'user-agent': 'formia-ci-metrics',
    'x-github-api-version': '2022-11-28',
  };
  if (token) headers.authorization = `Bearer ${token}`;
  const response = await fetch(url, { headers, signal: AbortSignal.timeout(30_000) });
  if (!response.ok) {
    const body = await response.text();
    throw new Error(`GitHub API ${response.status} for ${url}: ${body.slice(0, 300)}`);
  }
  return await response.json();
}

function percentile(sorted, fraction) {
  if (!sorted.length) return null;
  const index = Math.min(sorted.length - 1, Math.max(0, Math.round((sorted.length - 1) * fraction)));
  return sorted[index];
}

function round(value) {
  return value === null ? null : Math.round(value * 10) / 10;
}

async function main() {
  const runsUrl =
    `https://api.github.com/repos/${repo}/actions/workflows/${encodeURIComponent(workflow)}` +
    `/runs?per_page=${Math.min(100, limit * 2)}&status=completed`;
  const runsResponse = await getJson(runsUrl);
  const runs = (runsResponse.workflow_runs ?? []).slice(0, limit);
  const jobs = [];
  for (const run of runs) {
    const url = `https://api.github.com/repos/${repo}/actions/runs/${run.id}/jobs?per_page=100`;
    const jobResponse = await getJson(url);
    for (const job of jobResponse.jobs ?? []) {
      if (!job.name.startsWith(jobPrefix)) continue;
      const started = job.started_at ? Date.parse(job.started_at) : null;
      const completed = job.completed_at ? Date.parse(job.completed_at) : null;
      jobs.push({
        runId: run.id,
        runNumber: run.run_number,
        headSha: run.head_sha,
        event: run.event,
        name: job.name,
        conclusion: job.conclusion,
        startedAt: job.started_at,
        completedAt: job.completed_at,
        durationSeconds: started && completed ? Math.max(0, (completed - started) / 1000) : null,
      });
    }
  }

  const counts = {};
  for (const job of jobs) {
    counts[job.conclusion ?? 'unknown'] = (counts[job.conclusion ?? 'unknown'] ?? 0) + 1;
  }
  const total = jobs.length;
  const durations = jobs
    .filter((job) => job.conclusion === 'success' && job.durationSeconds !== null)
    .map((job) => job.durationSeconds)
    .sort((a, b) => a - b);
  const allDurations = jobs
    .filter((job) => job.durationSeconds !== null)
    .map((job) => job.durationSeconds)
    .sort((a, b) => a - b);
  const summary = {
    repository: repo,
    workflow,
    jobPrefix,
    runsInspected: runs.length,
    jobs: total,
    conclusions: counts,
    passRate: total
      ? Math.round(((counts.success ?? 0) / total) * 1000) / 10
      : null,
    durationSeconds: {
      successful: {
        min: round(durations.at(0) ?? null),
        median: round(percentile(durations, 0.5)),
        p90: round(percentile(durations, 0.9)),
        max: round(durations.at(-1) ?? null),
        average: durations.length
          ? round(durations.reduce((sum, value) => sum + value, 0) / durations.length)
          : null,
      },
      all: {
        min: round(allDurations.at(0) ?? null),
        median: round(percentile(allDurations, 0.5)),
        max: round(allDurations.at(-1) ?? null),
      },
    },
    recentJobs: jobs,
  };

  if (jsonPath) {
    const fs = await import('node:fs');
    fs.writeFileSync(jsonPath, JSON.stringify(summary, null, 2) + '\n');
  }

  console.log(`CI metrics: ${repo} / ${workflow} / ${jobPrefix}*`);
  console.log(`Completed runs inspected: ${runs.length}; matching jobs: ${total}`);
  console.log(`Pass rate: ${summary.passRate ?? 'n/a'}% (${JSON.stringify(counts)})`);
  if (durations.length) {
    console.log(
      `Successful job duration (s): avg ${summary.durationSeconds.successful.average}, ` +
        `median ${summary.durationSeconds.successful.median}, p90 ${summary.durationSeconds.successful.p90}, ` +
        `min ${summary.durationSeconds.successful.min}, max ${summary.durationSeconds.successful.max}`,
    );
  } else {
    console.log('Successful job duration (s): no successful jobs in the inspected runs');
  }
  console.log('Recent matching jobs:');
  for (const job of jobs.slice(-20)) {
    console.log(
      `  run #${job.runNumber} ${job.event} ${job.name}: ${job.conclusion} ` +
        `(${job.durationSeconds === null ? 'n/a' : Math.round(job.durationSeconds) + 's'})`,
    );
  }
}

main().catch((error) => {
  console.error(`CI metrics failed: ${String(error?.stack ?? error)}`);
  process.exitCode = 1;
});
