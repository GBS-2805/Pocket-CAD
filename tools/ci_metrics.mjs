#!/usr/bin/env node
/**
 * Measures recent GitHub Actions job health, durations, pass rate, reruns, and flake signals.
 * Usage: node tools/ci_metrics.mjs [--repo owner/name] [--workflow android-ci.yml]
 *        [--job android-webview-matrix] [--limit 15] [--json out.json]
 *        [--include-cancelled] [--markdown]
 * Set GITHUB_TOKEN to avoid low unauthenticated API rate limits.
 */
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const EXCLUDED_FROM_PASS_RATE = new Set(['cancelled', 'skipped', 'neutral']);
const FAILURE_LIKE = new Set(['failure', 'timed_out', 'startup_failure', 'action_required']);

export function percentile(sorted, fraction) {
  if (!sorted.length) return null;
  const index = Math.min(sorted.length - 1, Math.max(0, Math.round((sorted.length - 1) * fraction)));
  return sorted[index];
}

function round(value) {
  return value === null || value === undefined ? null : Math.round(value * 10) / 10;
}

function durationStats(durations) {
  const sorted = [...durations].sort((a, b) => a - b);
  return {
    count: sorted.length,
    min: round(sorted.at(0) ?? null),
    median: round(percentile(sorted, 0.5)),
    p90: round(percentile(sorted, 0.9)),
    max: round(sorted.at(-1) ?? null),
    average: sorted.length
      ? round(sorted.reduce((sum, value) => sum + value, 0) / sorted.length)
      : null,
  };
}

function countBy(values) {
  const counts = {};
  for (const value of values) counts[value ?? 'unknown'] = (counts[value ?? 'unknown'] ?? 0) + 1;
  return counts;
}

export function analyzeCiMetrics({ runs = [], jobs = [], jobPrefix = '', includeCancelled = false } = {}) {
  const normalizedJobs = jobs
    .filter((job) => !jobPrefix || String(job.name ?? '').startsWith(jobPrefix))
    .map((job) => {
      const started = job.startedAt ? Date.parse(job.startedAt) : (job.started_at ? Date.parse(job.started_at) : null);
      const completed = job.completedAt ? Date.parse(job.completedAt) : (job.completed_at ? Date.parse(job.completed_at) : null);
      return {
        runId: job.runId,
        runNumber: job.runNumber,
        headSha: job.headSha,
        event: job.event,
        runAttempt: job.runAttempt ?? 1,
        name: job.name,
        conclusion: job.conclusion ?? 'unknown',
        startedAt: job.startedAt ?? job.started_at ?? null,
        completedAt: job.completedAt ?? job.completed_at ?? null,
        durationSeconds: started && completed ? Math.max(0, (completed - started) / 1000) : null,
      };
    });

  const counts = countBy(normalizedJobs.map((job) => job.conclusion));
  const total = normalizedJobs.length;
  const decisiveJobs = normalizedJobs.filter((job) => !EXCLUDED_FROM_PASS_RATE.has(job.conclusion));
  const passRate = decisiveJobs.length
    ? round((decisiveJobs.filter((job) => job.conclusion === 'success').length / decisiveJobs.length) * 100)
    : null;
  const rawPassRate = total ? round(((counts.success ?? 0) / total) * 100) : null;

  const successfulDurations = normalizedJobs
    .filter((job) => job.conclusion === 'success' && job.durationSeconds !== null)
    .map((job) => job.durationSeconds);
  const allDurations = normalizedJobs
    .filter((job) => job.durationSeconds !== null)
    .map((job) => job.durationSeconds);

  const sortedRuns = [...runs].sort(
    (a, b) => (b.runNumber ?? b.run_number ?? 0) - (a.runNumber ?? a.run_number ?? 0),
  );
  const latestRunRecord = sortedRuns[0] ?? null;
  const latestRunId = latestRunRecord?.id ?? latestRunRecord?.runId ?? null;
  const latestJobs = normalizedJobs.filter((job) => job.runId === latestRunId);
  const latestConclusionCounts = countBy(latestJobs.map((job) => job.conclusion));
  let latestHealth = 'unknown';
  if (latestJobs.length) {
    if (latestJobs.some((job) => FAILURE_LIKE.has(job.conclusion))) {
      latestHealth = 'failed';
    } else if (
      latestJobs.every((job) => job.conclusion === 'success' || job.conclusion === 'skipped' || job.conclusion === 'neutral') &&
      latestJobs.some((job) => job.conclusion === 'success')
    ) {
      latestHealth = 'success';
    } else {
      latestHealth = 'incomplete';
    }
  }
  const latestRun = latestRunRecord
    ? {
        runId: latestRunId,
        runNumber: latestRunRecord.runNumber ?? latestRunRecord.run_number ?? null,
        headSha: latestRunRecord.headSha ?? latestRunRecord.head_sha ?? null,
        event: latestRunRecord.event ?? null,
        runAttempt: latestRunRecord.runAttempt ?? latestRunRecord.run_attempt ?? 1,
        health: latestHealth,
        jobs: latestJobs.length,
        conclusions: latestConclusionCounts,
      }
    : null;

  const flakeGroups = [];
  const groups = new Map();
  for (const job of normalizedJobs) {
    if (!job.headSha) continue;
    const key = `${job.headSha}|${job.name}`;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(job);
  }
  for (const [key, groupJobs] of groups) {
    const successes = groupJobs.filter((job) => job.conclusion === 'success').length;
    const failures = groupJobs.filter((job) => FAILURE_LIKE.has(job.conclusion)).length;
    if (successes > 0 && failures > 0) {
      const [headSha, name] = key.split('|');
      flakeGroups.push({ headSha, name, successes, failures });
    }
  }
  const failureLikeJobs = normalizedJobs.filter((job) => FAILURE_LIKE.has(job.conclusion)).length;
  const flakeFailures = flakeGroups.reduce((sum, group) => sum + group.failures, 0);
  const flakeRate = failureLikeJobs ? round((flakeFailures / failureLikeJobs) * 100) : 0;

  const perJob = [...new Set(normalizedJobs.map((job) => job.name))].sort().map((name) => {
    const nameJobs = normalizedJobs.filter((job) => job.name === name);
    const nameDecisive = nameJobs.filter((job) => !EXCLUDED_FROM_PASS_RATE.has(job.conclusion));
    const latestJob = [...nameJobs].sort((a, b) => (b.runNumber ?? 0) - (a.runNumber ?? 0))[0];
    return {
      name,
      jobs: nameJobs.length,
      conclusions: countBy(nameJobs.map((job) => job.conclusion)),
      passRate: nameDecisive.length
        ? round((nameDecisive.filter((job) => job.conclusion === 'success').length / nameDecisive.length) * 100)
        : null,
      latestConclusion: latestJob?.conclusion ?? null,
      durations: durationStats(
        nameJobs
          .filter((job) => job.conclusion === 'success' && job.durationSeconds !== null)
          .map((job) => job.durationSeconds),
      ),
    };
  });

  return {
    repository: null,
    workflow: null,
    jobPrefix,
    runsInspected: runs.length,
    jobs: total,
    conclusions: counts,
    excludedFromPassRate: [...EXCLUDED_FROM_PASS_RATE],
    decisiveJobs: decisiveJobs.length,
    passRate: includeCancelled ? rawPassRate : passRate,
    passRateExcludingCancelled: passRate,
    rawPassRate,
    latestRun,
    flakeSignals: flakeGroups.length,
    flakeRate,
    flakeGroups,
    rerunJobs: normalizedJobs.filter((job) => (job.runAttempt ?? 1) > 1).length,
    perJob,
    durationSeconds: {
      successful: durationStats(successfulDurations),
      all: durationStats(allDurations),
    },
    recentJobs: normalizedJobs,
  };
}

export function formatText(summary) {
  const lines = [];
  lines.push(`CI metrics: ${summary.repository ?? 'repo'} / ${summary.workflow ?? 'workflow'} / ${summary.jobPrefix || '*'}*`);
  lines.push(`Completed runs inspected: ${summary.runsInspected}; matching jobs: ${summary.jobs}`);
  if (summary.latestRun) {
    const latest = summary.latestRun;
    lines.push(
      `Latest run: #${latest.runNumber} ${String(latest.headSha ?? '').slice(0, 7)} ${latest.event} -> ${latest.health} ` +
        `(${JSON.stringify(latest.conclusions)})`,
    );
  }
  lines.push(
    `Pass rate (excluding cancelled/skipped/neutral): ${summary.passRateExcludingCancelled ?? 'n/a'}% ` +
      `(${summary.decisiveJobs}/${summary.jobs} decisive; raw ${summary.rawPassRate ?? 'n/a'}% ${JSON.stringify(summary.conclusions)})`,
  );
  lines.push(
    `Flake signals: ${summary.flakeSignals} (mixed pass/fail on the same commit); ` +
      `flake failure share: ${summary.flakeRate ?? 0}%; rerun attempts inspected: ${summary.rerunJobs}`,
  );
  const success = summary.durationSeconds.successful;
  lines.push(
    `Successful job duration (s): avg ${success.average ?? 'n/a'}, median ${success.median ?? 'n/a'}, ` +
      `p90 ${success.p90 ?? 'n/a'}, min ${success.min ?? 'n/a'}, max ${success.max ?? 'n/a'}`,
  );
  lines.push('Per job:');
  for (const job of summary.perJob) {
    lines.push(
      `  ${job.name}: pass ${job.passRate ?? 'n/a'}% (${job.jobs} jobs ${JSON.stringify(job.conclusions)}), ` +
        `avg ${job.durations.average ?? 'n/a'}s, latest ${job.latestConclusion}`,
    );
  }
  lines.push('Recent matching jobs:');
  for (const job of summary.recentJobs.slice(-20)) {
    lines.push(
      `  run #${job.runNumber} ${job.event} ${job.name}: ${job.conclusion} ` +
        `(${job.durationSeconds === null ? 'n/a' : Math.round(job.durationSeconds) + 's'})`,
    );
  }
  return lines.join('\n');
}

export function formatMarkdown(summary) {
  const lines = [];
  lines.push('### CI health summary');
  lines.push('');
  if (summary.latestRun) {
    const latest = summary.latestRun;
    lines.push(
      `- **Latest run:** #${latest.runNumber} (\`${String(latest.headSha ?? '').slice(0, 7)}\`, ${latest.event}) is **${latest.health}** ` +
        `with ${latest.jobs} matching jobs: ${JSON.stringify(latest.conclusions)}`,
    );
  }
  lines.push(
    `- **Pass rate (excluding cancelled/skipped):** ${summary.passRateExcludingCancelled ?? 'n/a'}% ` +
      `(${summary.decisiveJobs}/${summary.jobs} decisive; raw ${summary.rawPassRate ?? 'n/a'}%)`,
  );
  lines.push(
    `- **Flake signals:** ${summary.flakeSignals} mixed pass/fail job groups on the same commit; ` +
      `flake failure share ${summary.flakeRate ?? 0}%; rerun attempts inspected ${summary.rerunJobs}`,
  );
  lines.push(`- **Runs inspected:** ${summary.runsInspected}`);
  lines.push('');
  lines.push('| Job | Pass rate | Jobs | Avg success (s) | Median (s) | P90 (s) | Latest |');
  lines.push('| --- | ---: | ---: | ---: | ---: | ---: | --- |');
  for (const job of summary.perJob) {
    lines.push(
      `| ${job.name} | ${job.passRate ?? 'n/a'}% | ${job.jobs} | ${job.durations.average ?? 'n/a'} | ` +
        `${job.durations.median ?? 'n/a'} | ${job.durations.p90 ?? 'n/a'} | ${job.latestConclusion} |`,
    );
  }
  if (summary.flakeGroups.length) {
    lines.push('');
    lines.push('Flake signals (same commit has both pass and fail for a job):');
    for (const group of summary.flakeGroups) {
      lines.push(
        `- \`${String(group.headSha).slice(0, 7)}\` ${group.name}: ${group.successes} pass / ${group.failures} fail`,
      );
    }
  }
  return lines.join('\n');
}

function argValue(argv, flag, fallback = null) {
  const index = argv.indexOf(flag);
  return index >= 0 && index + 1 < argv.length ? argv[index + 1] : fallback;
}

async function fetchJson(url, token) {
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

export async function collectFromGitHub({ repo, workflow, jobPrefix, limit, token = '' }) {
  const runsUrl =
    `https://api.github.com/repos/${repo}/actions/workflows/${encodeURIComponent(workflow)}` +
    `/runs?per_page=${Math.min(100, limit * 2)}&status=completed`;
  const runsResponse = await fetchJson(runsUrl, token);
  const runs = (runsResponse.workflow_runs ?? []).slice(0, limit).map((run) => ({
    id: run.id,
    runNumber: run.run_number,
    headSha: run.head_sha,
    event: run.event,
    runAttempt: run.run_attempt ?? 1,
  }));
  const jobs = [];
  for (const run of runs) {
    const jobResponse = await fetchJson(
      `https://api.github.com/repos/${repo}/actions/runs/${run.id}/jobs?per_page=100`,
      token,
    );
    for (const job of jobResponse.jobs ?? []) {
      if (!job.name.startsWith(jobPrefix)) continue;
      jobs.push({
        runId: run.id,
        runNumber: run.runNumber,
        headSha: run.headSha,
        event: run.event,
        runAttempt: run.runAttempt,
        name: job.name,
        conclusion: job.conclusion,
        startedAt: job.started_at,
        completedAt: job.completed_at,
      });
    }
  }
  return { runs, jobs };
}

async function main(argv = process.argv.slice(2)) {
  const repo = argValue(argv, '--repo', 'GBS-2805/Pocket-CAD');
  const workflow = argValue(argv, '--workflow', 'android-ci.yml');
  const jobPrefix = argValue(argv, '--job', 'android-webview-matrix');
  const limit = Math.max(1, Math.min(50, Number(argValue(argv, '--limit', '15')) || 15));
  const jsonPath = argValue(argv, '--json');
  const token = process.env.GITHUB_TOKEN || process.env.GH_TOKEN || '';
  const markdown = argv.includes('--markdown');
  const includeCancelled = argv.includes('--include-cancelled');

  const { runs, jobs } = await collectFromGitHub({ repo, workflow, jobPrefix, limit, token });
  const summary = analyzeCiMetrics({ runs, jobs, jobPrefix, includeCancelled });
  summary.repository = repo;
  summary.workflow = workflow;

  if (jsonPath) fs.writeFileSync(jsonPath, JSON.stringify(summary, null, 2) + '\n');
  console.log(markdown ? formatMarkdown(summary) : formatText(summary));
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  main().catch((error) => {
    console.error(`CI metrics failed: ${String(error?.stack ?? error)}`);
    process.exitCode = 1;
  });
}
