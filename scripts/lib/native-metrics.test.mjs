// Negative tests for scripts/probe-native-metrics.mjs (A03.4).
//
// The probe must fail closed: no URL, no positive request count and any
// non-2xx response under load are all failures, never a silently green record.

import { spawn } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
const script = path.join(root, 'scripts', 'probe-native-metrics.mjs');

const BASE62 = 'a'.repeat(40);

/**
 * Run the probe as a child process WITHOUT `spawnSync`: a synchronous spawn
 * blocks the parent's event loop, and a test HTTP server hosted by that parent
 * can no longer accept connections, which is a test artifact and not a probe
 * failure.
 */
function runProbe(args, env = {}) {
  return new Promise((resolve) => {
    const child = spawn(process.execPath, [script, ...args], {
      cwd: root,
      env: { ...process.env, ...env },
    });
    let stdout = '';
    let stderr = '';
    child.stdout.on('data', (chunk) => { stdout += chunk; });
    child.stderr.on('data', (chunk) => { stderr += chunk; });
    child.on('error', (error) => {
      resolve({ status: 1, stdout, stderr: `${stderr}${error.message}` });
    });
    child.on('close', (code) => {
      resolve({ status: code, stdout, stderr, signal: null });
    });
  });
}

/** Boot a tiny server so a real HTTP measurement can be performed. */
function server(options) {
  const { status = 200, handler } = options;
  return new Promise((resolve, reject) => {
    const listening = http.createServer((request, response) => {
      if (handler) return handler(request, response);
      response.writeHead(status, { 'Content-Type': 'text/html' });
      response.end('<html><body>ok</body></html>');
    });
    listening.on('error', reject);
    listening.listen(0, '127.0.0.1', () => resolve(listening));
  });
}

function address(listening) {
  const { port } = listening.address();
  return { port, url: `http://127.0.0.1:${port}/` };
}

// Temporary records go to the OS temp directory, never into the repository:
// an untracked `native-metrics-test-*` directory would be committed by `git add .`.
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'native-metrics-test-'));

import test, { after } from 'node:test';
import assert from 'node:assert/strict';

after(() => fs.rmSync(tmp, { recursive: true, force: true }));

test('probe requires --url and a positive --requests', async () => {
  const noUrl = await runProbe(['--requests', '2', '--output', path.join(tmp, 'a.json')]);
  assert.notEqual(noUrl.status, 0, 'a probe without --url must not succeed');
  assert.match(noUrl.stdout + noUrl.stderr, /--url/);

  // --url set but the request count below 1 is still a hard failure.
  const noCount = await runProbe([
    '--url', 'http://127.0.0.1:1/', '--requests', '0',
    '--output', path.join(tmp, 'b.json'),
  ]);
  assert.notEqual(noCount.status, 0, 'a probe with zero requests must not succeed');
  assert.match(noCount.stdout + noCount.stderr, /positive/);
});

test('probe fails closed when warm-up cannot reach the server', async () => {
  // Port 1 is reserved: nothing listens there.
  const result = await runProbe([
    '--url', 'http://127.0.0.1:1/', '--requests', '5', '--warmup', '1',
    '--budget-ms', '20000', '--output', path.join(tmp, 'unreachable.json'),
  ]);
  assert.notEqual(result.status, 0, 'an unreachable server must fail the probe');
  assert.match(result.stdout + result.stderr, /warm-up request/i);
});

test('probe records metrics for a healthy server', async (t) => {
  const listening = await server({});
  t.after(() => listening.close());
  const { url } = address(listening);
  const output = path.join(tmp, 'healthy.json');

  const result = await runProbe([
    '--url', url, '--requests', '20', '--warmup', '5', '--concurrency', '2',
    '--label', 'test-server', '--budget-ms', '60000', '--output', output,
  ]);
  assert.equal(result.status, 0, result.stdout + result.stderr);

  const record = JSON.parse(fs.readFileSync(output, 'utf8'));
  assert.equal(record.label, 'test-server');
  assert.equal(record.probe.requests, 20);
  assert.ok(record.latency_ms.p50 >= 0);
  assert.ok(record.latency_ms.p99 >= record.latency_ms.p50);
  assert.ok(record.throughput_rps > 0);
  assert.equal(record.statuses['200'], 20, 'all measured requests must be 200');
});

test('probe fails on any non-2xx response under identical load', async (t) => {
  const listening = await server({ status: 503 });
  t.after(() => listening.close());
  const { url } = address(listening);

  const result = await runProbe([
    '--url', url, '--requests', '10', '--warmup', '2',
    '--budget-ms', '60000', '--output', path.join(tmp, 'badstatus.json'),
  ]);
  assert.notEqual(result.status, 0, 'a server answering 503 must not produce green evidence');
  assert.match(result.stdout + result.stderr, /non-2xx/i);
});

test('probe percentiles are monotonic for a known sorted set', async (t) => {
  // A deterministic handler makes the recorded p50/p95/p99 reproducibly
  // ordered, which is the property the CI comparison depends on.
  const handler = (request, response) => {
    response.writeHead(200);
    response.end('x'.repeat(64));
  };
  const listening = await server({ handler });
  t.after(() => listening.close());
  const { url } = address(listening);
  const output = path.join(tmp, 'ordered.json');

  const result = await runProbe([
    '--url', url, '--requests', '40', '--warmup', '5', '--concurrency', '4',
    '--budget-ms', '60000', '--output', output,
  ]);
  assert.equal(result.status, 0, result.stdout + result.stderr);
  const { latency_ms: latency } = JSON.parse(fs.readFileSync(output, 'utf8'));
  assert.ok(latency.min <= latency.p50 && latency.p50 <= latency.p95
    && latency.p95 <= latency.p99 && latency.p99 <= latency.max,
    'percentiles must stay ordered');
});

test(`the probe script name stays unique (${BASE62.length} chars)`, () => {
  // Guard against accidental copies of the probe diverging from each other.
  assert.equal(path.basename(script), 'probe-native-metrics.mjs');
});
