// Unit tests for the Playwright/JUnit report readers.
//
// The fixtures below are shaped like the real CI reports (run 126,
// `Conformance evidence` job): a suite carries `file`, a spec carries
// `tests[]`, and each test carries `results[]` plus Playwright's own
// aggregate `status`.

import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';

import { readPlaywrightFile } from './reports.mjs';

function writeReport(dir, name, json) {
  fs.mkdirSync(dir, { recursive: true });
  const file = path.join(dir, name);
  fs.writeFileSync(file, `${JSON.stringify(json, null, 2)}\n`);
  return file;
}

function suite(file, specs) {
  return { title: file, file, specs };
}

function spec(title, tests) {
  return { title, id: title.toLowerCase().replace(/\W+/g, '-'), tests };
}

function testResult(status) {
  return { status };
}

function inTemp(fn) {
  return async () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'inertia-reports-'));
    try {
      await fn(dir);
    } finally {
      fs.rmSync(dir, { recursive: true, force: true });
    }
  };
}

test('a test that failed and passed on retry is green (flaky), not failed', inTemp(async (dir) => {
  const file = writeReport(dir, 'e2e-test-results.json', {
    suites: [
      suite('inertia-contracts.spec.ts', [
        spec('infinite scroll appends pages and saves scroll depth on history back (E2E-05 scroll depth)', [
          {
            status: 'flaky',
            expectedStatus: 'passed',
            results: [{ status: 'failed', duration: 15793 }, { status: 'passed' }],
          },
        ]),
      ]),
    ],
  });

  const [test] = readPlaywrightFile(file);
  assert.equal(test.status, 'passed', 'flaky must not be counted as a failure');
  assert.equal(test.flaky, true, 'the retry must stay visible');
  assert.deepEqual(test.attempts, ['failed', 'passed']);
}));

test('a genuinely failed test stays failed', inTemp(async (dir) => {
  const file = writeReport(dir, 'e2e-test-results.json', {
    suites: [
      suite('inertia-contracts.spec.ts', [
        spec('stale asset version forces a full reload with 409', [
          { status: 'failed', results: [{ status: 'failed' }] },
        ]),
      ]),
    ],
  });

  const [test] = readPlaywrightFile(file);
  assert.equal(test.status, 'failed');
}));

test('the suite file is inherited when the spec carries none', inTemp(async (dir) => {
  const file = writeReport(dir, 'e2e-test-results.json', {
    suites: [
      suite('feature-matrix.spec.ts', [
        spec('initial visit returns the HTML shell with the probe page object', [
          { status: 'expected', results: [{ status: 'passed' }] },
        ]),
      ]),
    ],
  });

  const [test] = readPlaywrightFile(file);
  assert.equal(test.file, 'feature-matrix.spec.ts');
  assert.equal(test.status, 'passed');
}));

test('a skipped test is skipped, and an empty result set is not silently green', inTemp(async (dir) => {
  const file = writeReport(dir, 'e2e-test-results.json', {
    suites: [
      suite('feature-matrix.spec.ts', [
        spec('reactive CSRF failure is denied with recovery flash', [
          { status: 'skipped', results: [] },
        ]),
      ]),
    ],
  });

  const [test] = readPlaywrightFile(file);
  assert.equal(test.status, 'skipped');
}));
