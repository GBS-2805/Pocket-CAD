import test from 'node:test';
import assert from 'node:assert/strict';
import { analyzeKernelMetrics, formatKernelPerfMarkdown, median, parseMetricsFromText } from './kernel_perf.mjs';

const baseline = {
  test: 'webViewLargeMeshUnion',
  engine: 'Manifold 3.5.5 WASM',
  apiLevel: 34,
  webViewVersion: 'com.google.android.webview:130.0',
  sourceTriangles: 8192,
  resultTriangles: 10400,
  elapsedMs: 1200,
  pssGrowthKb: 20000,
};

test('parseMetricsFromText reads marker JSON lines and ignores malformed lines', () => {
  const text = [
    '01-01 00:00:00.000 I/FormiaKernelPerf: FORMIA_KERNEL_METRIC {"test":"t","engine":"e","apiLevel":34,"webViewVersion":"v","sourceTriangles":1,"resultTriangles":2,"elapsedMs":3,"pssGrowthKb":4}',
    'FORMIA_KERNEL_METRIC {not json',
    'FORMIA_KERNEL_METRIC {"test":"missing-fields"}',
    'unrelated log line',
  ].join('\n');
  const metrics = parseMetricsFromText(text);
  assert.equal(metrics.length, 1);
  assert.equal(metrics[0].elapsedMs, 3);
  assert.equal(metrics[0].apiLevel, 34);
});

test('first run is a baseline with no regression; repeated run is stable', () => {
  const first = analyzeKernelMetrics([], [baseline]);
  assert.equal(first.metrics[0].trend, 'baseline');
  assert.equal(first.regressions.length, 0);
  const second = analyzeKernelMetrics([baseline], [{ ...baseline, elapsedMs: 1300, pssGrowthKb: 21000 }]);
  assert.equal(second.metrics[0].trend, 'stable');
  assert.equal(second.regressions.length, 0);
  assert.equal(second.metrics[0].baselineElapsedMs, 1200);
});

test('time and memory trend regressions produce warnings and markdown', () => {
  const analysis = analyzeKernelMetrics(
    [baseline, { ...baseline, elapsedMs: 1100, pssGrowthKb: 18000 }],
    [{ ...baseline, elapsedMs: 5000, pssGrowthKb: 90000 }],
  );
  assert.equal(analysis.metrics[0].trend, 'regression');
  assert.equal(analysis.regressions.length, 1);
  assert.match(analysis.regressions[0].flags.join(' '), /elapsed 5000ms/);
  assert.match(analysis.regressions[0].flags.join(' '), /PSS growth 90000KB/);
  const markdown = formatKernelPerfMarkdown(analysis, [{ ...baseline, elapsedMs: 5000, pssGrowthKb: 90000 }]);
  assert.match(markdown, /\| Manifold 3\.5\.5 WASM \| 34 \| webViewLargeMeshUnion \|/);
  assert.match(markdown, /regression/);
});

test('median handles odd and even counts and markdown explains missing metrics', () => {
  assert.equal(median([]), null);
  assert.equal(median([3]), 3);
  assert.equal(median([10, 2, 8, 4]), 6);
  const markdown = formatKernelPerfMarkdown({ metrics: [], regressions: [] }, []);
  assert.match(markdown, /No `FORMIA_KERNEL_METRIC` lines/);
});
