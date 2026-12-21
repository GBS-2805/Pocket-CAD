import test from 'node:test';
import assert from 'node:assert/strict';
import { analyzeCiMetrics, formatMarkdown, percentile } from './ci_metrics.mjs';

function job(overrides) {
  return {
    runId: 1,
    runNumber: 1,
    headSha: 'aaaaaaa',
    event: 'pull_request',
    runAttempt: 1,
    name: 'android-webview-matrix (api34-x86_64)',
    conclusion: 'success',
    startedAt: '2026-12-20T16:00:00Z',
    completedAt: '2026-12-20T16:04:00Z',
    ...overrides,
  };
}

test('percentile handles empty and sorted values', () => {
  assert.equal(percentile([], 0.5), null);
  assert.equal(percentile([10, 20, 30], 0), 10);
  assert.equal(percentile([10, 20, 30], 0.5), 20);
  assert.equal(percentile([10, 20, 30], 0.9), 30);
});

test('latest run health, pass rate, and per-job stats exclude cancelled jobs', () => {
  const runs = [
    { id: 1, runNumber: 1, headSha: 'old', event: 'push' },
    { id: 2, runNumber: 2, headSha: 'new', event: 'pull_request' },
  ];
  const jobs = [
    job({ runId: 1, runNumber: 1, headSha: 'old', name: 'android-webview-matrix (api24)', conclusion: 'failure' }),
    job({ runId: 1, runNumber: 1, headSha: 'old', name: 'android-webview-matrix (api28)', conclusion: 'success' }),
    job({ runId: 1, runNumber: 1, headSha: 'old', name: 'android-webview-matrix (api28)', conclusion: 'cancelled', event: 'push' }),
    job({ runId: 2, runNumber: 2, headSha: 'new', name: 'android-webview-matrix (api24)', conclusion: 'success' }),
    job({ runId: 2, runNumber: 2, headSha: 'new', name: 'android-webview-matrix (api28)', conclusion: 'success', completedAt: '2026-12-20T16:05:00Z' }),
  ];
  const summary = analyzeCiMetrics({ runs, jobs, jobPrefix: 'android-webview-matrix' });
  assert.equal(summary.jobs, 5);
  assert.equal(summary.latestRun.runNumber, 2);
  assert.equal(summary.latestRun.health, 'success');
  assert.equal(summary.latestRun.jobs, 2);
  assert.equal(summary.latestRun.conclusions.success, 2);
  assert.equal(summary.decisiveJobs, 4);
  assert.equal(summary.passRateExcludingCancelled, 75);
  assert.equal(summary.conclusions.cancelled, 1);
  assert.equal(summary.perJob.length, 2);
  const api24 = summary.perJob.find((entry) => entry.name.endsWith('(api24)'));
  assert.equal(api24.passRate, 50);
  assert.equal(api24.conclusions.failure, 1);
  assert.equal(api24.conclusions.success, 1);
  const api28 = summary.perJob.find((entry) => entry.name.endsWith('(api28)'));
  assert.equal(api28.passRate, 100);
  assert.equal(api28.durations.average, 270);
  assert.equal(api28.latestConclusion, 'success');
});

test('latest run fails when any job fails even if others pass', () => {
  const runs = [{ id: 9, runNumber: 3, headSha: 'abc1234', event: 'pull_request' }];
  const jobs = [
    job({ runId: 9, runNumber: 3, headSha: 'abc1234', name: 'android-webview-matrix (api24)', conclusion: 'success' }),
    job({ runId: 9, runNumber: 3, headSha: 'abc1234', name: 'android-webview-matrix (api28)', conclusion: 'failure' }),
  ];
  const summary = analyzeCiMetrics({ runs, jobs, jobPrefix: 'android-webview-matrix' });
  assert.equal(summary.latestRun.health, 'failed');
  assert.equal(summary.latestRun.conclusions.failure, 1);
  assert.equal(summary.passRateExcludingCancelled, 50);
});

test('flake signals detect a job that fails and passes on the same commit; cancelled runs do not count as flakes', () => {
  const runs = [{ id: 5, runNumber: 5, headSha: 'samecommit', event: 'pull_request' }];
  const jobs = [
    job({ runId: 5, runNumber: 5, headSha: 'samecommit', name: 'android-webview-matrix (api34)', conclusion: 'success', runAttempt: 2 }),
    job({ runId: 5, runNumber: 5, headSha: 'samecommit', name: 'android-webview-matrix (api34)', conclusion: 'failure' }),
    job({ runId: 5, runNumber: 5, headSha: 'samecommit', name: 'android-webview-matrix (api35)', conclusion: 'success' }),
    job({ runId: 5, runNumber: 5, headSha: 'samecommit', name: 'android-webview-matrix (api35)', conclusion: 'cancelled' }),
  ];
  const summary = analyzeCiMetrics({ runs, jobs, jobPrefix: 'android-webview-matrix' });
  assert.equal(summary.flakeSignals, 1);
  assert.equal(summary.flakeGroups[0].name, 'android-webview-matrix (api34)');
  assert.equal(summary.flakeGroups[0].failures, 1);
  assert.equal(summary.flakeRate, 100);
  assert.equal(summary.rerunJobs, 1);
});

test('markdown summary includes latest health and per-job rows', () => {
  const runs = [{ id: 3, runNumber: 7, headSha: 'abc1234567', event: 'schedule' }];
  const jobs = [
    job({ runId: 3, runNumber: 7, headSha: 'abc1234567', event: 'schedule', name: 'android-webview-matrix (api34)', conclusion: 'success' }),
  ];
  const summary = analyzeCiMetrics({ runs, jobs, jobPrefix: 'android-webview-matrix' });
  summary.repository = 'GBS-2805/Pocket-CAD';
  summary.workflow = 'android-ci.yml';
  const markdown = formatMarkdown(summary);
  assert.match(markdown, /Latest run:\*\* #7/);
  assert.match(markdown, /Pass rate \(excluding cancelled\/skipped\):\*\* 100%/);
  assert.match(markdown, /\| android-webview-matrix \(api34\) \| 100% \| 1 \|/);
});
