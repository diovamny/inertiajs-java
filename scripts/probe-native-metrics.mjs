// A03.4: identical-load latency and memory probe for a booted native or JVM
// server. Emits a JSON record that is uploaded as a CI artifact so "antes" and
// "después" runs can be compared commit by commit.
//
// Usage:
//   node scripts/probe-native-metrics.mjs \
//     --url http://localhost:8080/ --label native-quarkus \
//     --requests 300 --warmup 30 --concurrency 4 \
//     --pid <pid> --binary target/native-quarkus-1.0-SNAPSHOT-runner \
//     --output target/native-metrics.json
//
// The probe is deliberately dumb on purpose: one fixed path, fixed method and
// fixed request count, so two runs over two commits differ only in what changed
// in the server. Never infer an improvement without the "antes" record.

import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';

function parseArgs(argv) {
  const args = {};
  for (let i = 0; i < argv.length; i += 1) {
    const item = argv[i];
    if (!item.startsWith('--')) continue;
    const key = item.slice(2);
    const value = argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[++i] : 'true';
    args[key] = value;
  }
  return args;
}

const args = parseArgs(process.argv.slice(2));

const url = args.url ?? process.env.PROBE_URL ?? '';
const label = args.label ?? process.env.PROBE_LABEL ?? 'server';
const requests = Number(args.requests ?? process.env.PROBE_REQUESTS ?? 300);
const warmup = Number(args.warmup ?? process.env.PROBE_WARMUP ?? 30);
const concurrency = Number(args.concurrency ?? process.env.PROBE_CONCURRENCY ?? 4);
const method = args.method ?? process.env.PROBE_METHOD ?? 'GET';
const pid = args.pid ? Number(args.pid) : Number(process.env.PROBE_PID ?? 0);
const binary = args.binary ?? process.env.PROBE_BINARY ?? '';
const output = args.output ?? process.env.PROBE_OUTPUT ?? 'target/native-metrics.json';
const totalBudgetMs = Number(args['budget-ms'] ?? process.env.PROBE_BUDGET_MS ?? 300000);

if (!url) {
  console.error('metrics probe FAILED: --url (or PROBE_URL) is required (fails closed).');
  process.exit(2);
}
if (!Number.isFinite(requests) || requests < 1) {
  console.error('metrics probe FAILED: --requests must be a positive integer (fails closed).');
  process.exit(2);
}

/**
 * One measured request. `http.request` is used instead of the global `fetch`
 * so the socket, the redirect policy and the timeout are all explicit and the
 * elapsed time is bounded: a stalled server fails the probe instead of hanging
 * CI forever.
 */
function once() {
  const target = new URL(url);
  const port = target.port ? Number(target.port) : 80;
  return new Promise((resolve, reject) => {
    const started = process.hrtime.bigint();
    const request = http.request({
      hostname: target.hostname,
      port,
      path: target.pathname + target.search,
      method,
      headers: { host: target.host },
    }, (response) => {
      let bytes = 0;
      response.on('data', (chunk) => { bytes += chunk.length; });
      response.on('end', () => {
        const elapsedMs = Number(process.hrtime.bigint() - started) / 1_000_000;
        resolve({ status: response.statusCode, elapsedMs });
      });
      response.on('error', reject);
    });
    request.setTimeout(15000, () => {
      request.destroy(new Error('request timed out after 15000ms'));
    });
    request.on('error', reject);
    request.end();
  });
}

function percentile(sorted, fraction) {
  if (sorted.length === 0) return null;
  const index = Math.min(sorted.length - 1, Math.ceil(fraction * sorted.length) - 1);
  return sorted[Math.max(0, index)];
}

async function readRss() {
  if (!pid || process.platform !== 'linux') return null;
  try {
    const status = await fs.promises.readFile(`/proc/${pid}/status`, 'utf8');
    const line = status.split(/\r?\n/).find((entry) => entry.startsWith('VmRSS:'));
    if (!line) return null;
    const kb = Number(line.split(/\s+/)[1]);
    return Number.isFinite(kb) ? Math.round(kb * 1024) : null;
  } catch {
    return null;
  }
}

function binaryBytes() {
  if (!binary) return null;
  try {
    return fs.statSync(path.resolve(process.cwd(), binary)).size;
  } catch {
    return null;
  }
}

async function main() {
  const budget = setTimeout(() => {
    console.error(`metrics probe FAILED: exceeded the ${totalBudgetMs}ms total budget.`);
    process.exit(1);
  }, totalBudgetMs);
  budget.unref();

  // 1. Warm-up with the identical load: the first requests populate caches,
  //    JIT/native code paths and connection pools. They are recorded but never
  //    included in the stats.
  const warm = [];
  for (let i = 0; i < warmup; i += 1) {
    try {
      warm.push((await once()).elapsedMs);
    } catch (failure) {
      console.error(`metrics probe FAILED: warm-up request to ${url} did not succeed (${failure}).`);
      process.exit(1);
    }
  }

  // 2. Measured phase with fixed concurrency.
  const measured = [];
  const statuses = new Map();
  let peakRss = 0;
  const started = Date.now();
  let cursor = 0;
  const workers = [];
  for (let worker = 0; worker < concurrency; worker += 1) {
    workers.push((async () => {
      for (;;) {
        const index = cursor;
        cursor += 1;
        if (index >= requests) return;
        const sample = await once();
        measured.push(sample.elapsedMs);
        const status = String(sample.status);
        statuses.set(status, (statuses.get(status) ?? 0) + 1);
        const rss = await readRss();
        if (rss != null && rss > peakRss) peakRss = rss;
      }
    })());
  }
  await Promise.all(workers);
  const wallMs = Date.now() - started;

  measured.sort((a, b) => a - b);
  const failures = [...statuses.entries()]
    .filter(([status]) => !/^2/.test(status))
    .map(([status, count]) => ({ status, count }));

  const record = {
    label,
    url,
    method,
    probe: { requests, warmup, concurrency, client: `node ${process.version}` },
    started_at: new Date(Date.now() - wallMs).toISOString(),
    wall_ms: wallMs,
    throughput_rps: Number((requests / (wallMs / 1000)).toFixed(2)),
    latency_ms: {
      min: measured[0] ?? null,
      p50: percentile(measured, 0.5),
      p95: percentile(measured, 0.95),
      p99: percentile(measured, 0.99),
      max: measured[measured.length - 1] ?? null,
    },
    warmup_ms: { min: warm[0] ?? null, max: Math.max(...warm, 0) },
    memory: { peak_rss_bytes: pid && peakRss ? peakRss : null, pid: pid || null },
    binary_size_bytes: binaryBytes(),
    statuses: Object.fromEntries([...statuses.entries()]),
  };

  const resolved = path.resolve(process.cwd(), output);
  fs.mkdirSync(path.dirname(resolved), { recursive: true });
  fs.writeFileSync(resolved, `${JSON.stringify(record, null, 2)}\n`);

  if (failures.length > 0) {
    console.error(`metrics probe FAILED: non-2xx responses under identical load: ${JSON.stringify(failures)}`);
    process.exit(1);
  }
  console.log(`metrics: ${record.throughput_rps} rps, p50=${record.latency_ms.p50}ms, p99=${record.latency_ms.p99}ms, peakRss=${record.memory.peak_rss_bytes}`);
}

await main();
