#!/usr/bin/env node
/**
 * Collects kernel performance metrics from AndroidTest logcat files and compares them
 * with cached history. Usage:
 *   node tools/kernel_perf.mjs collect --logcat-dir app/build/outputs/androidTest-results/connected --out kernel-perf.json
 *   node tools/kernel_perf.mjs append --history .kernel-perf-history.json --current kernel-perf.json \
 *        --out .kernel-perf-history.json --summary kernel-perf-summary.md
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const METRIC_PREFIX = 'FORMIA_KERNEL_METRIC ';
const REQUIRED_FIELDS = ['test', 'engine', 'apiLevel', 'webViewVersion', 'sourceTriangles', 'resultTriangles', 'elapsedMs', 'pssGrowthKb'];

export function parseMetricsFromText(text) {
  const metrics = [];
  for (const line of String(text).split(/\r?\n/)) {
    const index = line.indexOf(METRIC_PREFIX);
    if (index < 0) continue;
    const payload = line.slice(index + METRIC_PREFIX.length).trim();
    try {
      const metric = JSON.parse(payload);
      if (!metric || typeof metric !== 'object') continue;
      if (!REQUIRED_FIELDS.every((field) => metric[field] !== undefined && metric[field] !== null)) continue;
      metrics.push(metric);
    } catch {
      // Ignore partial or non-JSON log lines.
    }
  }
  return metrics;
}

function walkFiles(dir, out = []) {
  if (!fs.existsSync(dir)) return out;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walkFiles(full, out);
    } else if (/^logcat.*\.txt$/i.test(entry.name)) {
      out.push(full);
    }
  }
  return out;
}

export function collectMetricsFromDirectory(dir) {
  const metrics = [];
  const seen = new Set();
  for (const file of walkFiles(dir).sort()) {
    const text = fs.readFileSync(file, 'utf8');
    for (const metric of parseMetricsFromText(text)) {
      const key = JSON.stringify(metric);
      if (seen.has(key)) continue;
      seen.add(key);
      metrics.push(metric);
    }
  }
  return metrics;
}

export function median(values) {
  if (!values.length) return null;
  const sorted = [...values].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 0 ? (sorted[mid - 1] + sorted[mid]) / 2 : sorted[mid];
}

function metricKey(metric) {
  return `${metric.engine}|${metric.apiLevel}|${metric.test}`;
}

export function analyzeKernelMetrics(previousMetrics = [], currentMetrics = [], options = {}) {
  const timeRegressionFactor = options.timeRegressionFactor ?? 1.5;
  const minTimeRegressionMs = options.minTimeRegressionMs ?? 500;
  const memoryRegressionFactor = options.memoryRegressionFactor ?? 2.0;
  const minMemoryRegressionKb = options.minMemoryRegressionKb ?? 16_384;

  const baselineByKey = new Map();
  for (const metric of previousMetrics) {
    const key = metricKey(metric);
    if (!baselineByKey.has(key)) baselineByKey.set(key, []);
    baselineByKey.get(key).push(metric);
  }

  const regressions = [];
  const metrics = currentMetrics.map((metric) => {
    const baseline = baselineByKey.get(metricKey(metric)) ?? [];
    const baselineElapsedMs = baseline.length ? median(baseline.map((entry) => Number(entry.elapsedMs))) : null;
    const baselinePssGrowthKb = baseline.length ? median(baseline.map((entry) => Number(entry.pssGrowthKb))) : null;
    const flags = [];
    if (
      baselineElapsedMs !== null &&
      baselineElapsedMs > 0 &&
      Number(metric.elapsedMs) > baselineElapsedMs * timeRegressionFactor &&
      Number(metric.elapsedMs) - baselineElapsedMs > minTimeRegressionMs
    ) {
      flags.push(
        `elapsed ${Math.round(metric.elapsedMs)}ms is ${(metric.elapsedMs / baselineElapsedMs).toFixed(2)}x baseline median ${Math.round(baselineElapsedMs)}ms`,
      );
    }
    if (
      baselinePssGrowthKb !== null &&
      baselinePssGrowthKb > 0 &&
      Number(metric.pssGrowthKb) > baselinePssGrowthKb * memoryRegressionFactor &&
      Number(metric.pssGrowthKb) - baselinePssGrowthKb > minMemoryRegressionKb
    ) {
      flags.push(
        `PSS growth ${Math.round(metric.pssGrowthKb)}KB is ${(metric.pssGrowthKb / baselinePssGrowthKb).toFixed(2)}x baseline median ${Math.round(baselinePssGrowthKb)}KB`,
      );
    }
    if (flags.length) {
      regressions.push({
        key: metricKey(metric),
        test: metric.test,
        engine: metric.engine,
        apiLevel: metric.apiLevel,
        webViewVersion: metric.webViewVersion,
        flags,
      });
    }
    return {
      ...metric,
      baselineRuns: baseline.length,
      baselineElapsedMs,
      baselinePssGrowthKb,
      trend: flags.length ? 'regression' : baseline.length ? 'stable' : 'baseline',
      flags,
    };
  });

  return { metrics, regressions };
}

export function formatKernelPerfMarkdown(analysis, currentMetrics = []) {
  const lines = [];
  lines.push('### Kernel performance');
  lines.push('');
  if (!currentMetrics.length) {
    lines.push('No `FORMIA_KERNEL_METRIC` lines were found in this run (strict WebView tests may be skipped on old WebViews).');
    return lines.join('\n');
  }
  lines.push('| Engine | API | Test | Source tris | Result tris | Time (ms) | Baseline (ms) | PSS growth (KB) | Baseline (KB) | Trend |');
  lines.push('| --- | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |');
  for (const metric of analysis.metrics) {
    lines.push(
      `| ${metric.engine} | ${metric.apiLevel} | ${metric.test} | ${metric.sourceTriangles} | ${metric.resultTriangles} | ` +
        `${Math.round(metric.elapsedMs)} | ${metric.baselineElapsedMs === null ? 'n/a' : Math.round(metric.baselineElapsedMs)} | ` +
        `${Math.round(metric.pssGrowthKb)} | ${metric.baselinePssGrowthKb === null ? 'n/a' : Math.round(metric.baselinePssGrowthKb)} | ` +
        `${metric.trend}${metric.flags.length ? `: ${metric.flags.join('; ')}` : ''} |`,
    );
  }
  if (analysis.regressions.length) {
    lines.push('');
    lines.push(`**Trend alerts:** ${analysis.regressions.length} metric group(s) exceeded the trend threshold.`);
  }
  return lines.join('\n');
}

function readJson(file, fallback) {
  if (!fs.existsSync(file)) return fallback;
  return JSON.parse(fs.readFileSync(file, 'utf8'));
}

function argValue(argv, flag, fallback = null) {
  const index = argv.indexOf(flag);
  return index >= 0 && index + 1 < argv.length ? argv[index + 1] : fallback;
}

function cmdCollect(argv) {
  const logcatDir = argValue(argv, '--logcat-dir');
  const inputs = [];
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--input' && argv[i + 1]) inputs.push(argv[i + 1]);
  }
  const outPath = argValue(argv, '--out');
  if (!outPath) throw new Error('collect requires --out');
  const metrics = [];
  const seen = new Set();
  if (logcatDir) {
    for (const metric of collectMetricsFromDirectory(logcatDir)) {
      const key = JSON.stringify(metric);
      if (!seen.has(key)) {
        seen.add(key);
        metrics.push(metric);
      }
    }
  }
  for (const input of inputs) {
    for (const metric of parseMetricsFromText(fs.readFileSync(input, 'utf8'))) {
      const key = JSON.stringify(metric);
      if (!seen.has(key)) {
        seen.add(key);
        metrics.push(metric);
      }
    }
  }
  fs.mkdirSync(path.dirname(path.resolve(outPath)), { recursive: true });
  fs.writeFileSync(outPath, JSON.stringify({ schema: 1, generatedAt: new Date().toISOString(), metrics }, null, 2) + '\n');
  console.log(`Collected ${metrics.length} kernel performance metric(s) into ${outPath}`);
}

function cmdAppend(argv) {
  const historyPath = argValue(argv, '--history');
  const currentPath = argValue(argv, '--current');
  const outPath = argValue(argv, '--out', historyPath);
  const summaryPath = argValue(argv, '--summary');
  if (!historyPath || !currentPath || !outPath) throw new Error('append requires --history, --current, and --out');
  const history = readJson(historyPath, { schema: 1, metrics: [] });
  const current = readJson(currentPath, { schema: 1, metrics: [] });
  const previous = Array.isArray(history.metrics) ? history.metrics : [];
  const currentMetrics = Array.isArray(current.metrics) ? current.metrics : [];
  const analysis = analyzeKernelMetrics(previous, currentMetrics);
  const markdown = formatKernelPerfMarkdown(analysis, currentMetrics);
  fs.mkdirSync(path.dirname(path.resolve(outPath)), { recursive: true });
  fs.writeFileSync(
    outPath,
    JSON.stringify(
      {
        schema: 1,
        updatedAt: new Date().toISOString(),
        metrics: [...previous, ...currentMetrics].slice(-500),
      },
      null,
      2,
    ) + '\n',
  );
  if (summaryPath) {
    fs.mkdirSync(path.dirname(path.resolve(summaryPath)), { recursive: true });
    fs.writeFileSync(summaryPath, markdown + '\n');
  }
  for (const regression of analysis.regressions) {
    console.log(`::warning title=Kernel performance trend::${regression.test} (${regression.engine}, API ${regression.apiLevel}): ${regression.flags.join('; ')}`);
  }
  console.log(markdown);
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  const [command, ...argv] = process.argv.slice(2);
  try {
    if (command === 'collect') cmdCollect(argv);
    else if (command === 'append') cmdAppend(argv);
    else {
      console.error('Usage: kernel_perf.mjs <collect|append> ...');
      process.exitCode = 2;
    }
  } catch (error) {
    console.error(`Kernel metrics failed: ${String(error?.stack ?? error)}`);
    process.exitCode = 1;
  }
}
