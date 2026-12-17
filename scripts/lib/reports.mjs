// Report readers for the release evidence bundle.
//
// The gate is deliberately fail-closed: an unreadable, empty or malformed
// report produces items with status FAILED/NOT_RUN instead of silently
// becoming evidence.

import fs from 'node:fs';
import path from 'node:path';

export function walkFiles(root, extensions = []) {
  if (!fs.existsSync(root)) return [];
  const files = [];
  const walk = (current) => {
    for (const entry of fs.readdirSync(current, { withFileTypes: true })) {
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (extensions.length === 0 || extensions.includes(path.extname(entry.name))) files.push(full);
    }
  };
  walk(root);
  return files.sort();
}

function decodeAttribute(tag, attribute) {
  const match = tag.match(new RegExp(`\\b${attribute}\\s*=\\s*"([^"]*)"`, 'i'))
    ?? tag.match(new RegExp(`\\b${attribute}\\s*=\\s*'([^']*)'`, 'i'));
  return match ? match[1] : undefined;
}

function normalizeJunitStatus(body) {
  if (/<failure[\s>]/.test(body) || /<error[\s>]/.test(body)) return 'failed';
  if (/<skipped[\s>]/.test(body)) return 'skipped';
  return 'passed';
}

export function readJUnitFile(file) {
  const text = fs.readFileSync(file, 'utf8');
  const tests = [];
  const testCase = /<testcase\b([^>]*?)(\/>|>([\s\S]*?)<\/testcase>)/g;

  for (const match of text.matchAll(testCase)) {
    const attributes = match[1] ?? '';
    const body = match[3] ?? '';
    const className = decodeAttribute(attributes, 'classname') ?? '';
    const name = decodeAttribute(attributes, 'name') ?? '';
    if (!className || !name) continue;
    tests.push({
      kind: 'java',
      source: path.basename(file),
      sourcePath: file,
      className,
      name,
      status: normalizeJunitStatus(body),
    });
  }

  return tests;
}

// A cell's verdict comes from Playwright's OWN final verdict (test.status),
// never from the per-attempt results array. A test that fails once and passes
// on retry is reported by Playwright as `status: "flaky"` with `spec.ok: true`
// and does NOT fail the job; reading attempts instead turned exactly that test
// (inertia-contracts "infinite scroll appends pages ...", run 126, leg
// `quarkus`) into 18 phantom `failed` cells — one green job, 9 scenarios x
// 2 vue cells contradicted. `attempts` is kept so retries stay visible.
function normalizePlaywrightStatus(statuses) {
  const values = statuses.map((status) => String(status).toLowerCase());
  if (values.some((status) => ['failed', 'timedout', 'interrupted', 'unexpected'].includes(status))) {
    return 'failed';
  }
  if (values.some((status) => ['passed', 'expected', 'flaky'].includes(status))) return 'passed';
  if (values.some((status) => ['skipped', 'conditional'].includes(status))) return 'skipped';
  return 'failed';
}

function collectPlaywrightNode(node, tests, sourcePath, inheritedFile = '') {
  if (!node || typeof node !== 'object') return;

  if (Array.isArray(node.suites)) {
    for (const suite of node.suites) collectPlaywrightNode(suite, tests, sourcePath, inheritedFile);
    return;
  }

  // Playwright's JSON reporter puts the spec file on the SUITE, not on each
  // spec: a suite reads { title, file, specs: [...] } and spec.tests[] carries
  // no `file` at all. Inheriting it keeps scenario matching working on real CI
  // reports, where every spec.file was previously undefined. A spec-level
  // `file` still wins when a reporter does set it, so nothing regresses.
  const file = String(node.file ?? '') || inheritedFile;

  if (Array.isArray(node.specs)) {
    for (const spec of node.specs) {
      const specFile = String(spec.file ?? '') || file;
      for (const test of spec.tests ?? []) {
        const attempts = (test.results ?? [])
          .map((result) => result.status || 'unknown');
        const final = String(test.status ?? '').toLowerCase()
          || attempts[attempts.length - 1]
          || 'unknown';
        tests.push({
          kind: 'playwright',
          source: path.basename(sourcePath),
          sourcePath,
          id: String(spec.id ?? ''),
          title: String(spec.title ?? ''),
          file: specFile,
          // Retries are not failures: Playwright's own verdict decides.
          statuses: [final],
          attempts,
          flaky: final === 'flaky',
          status: normalizePlaywrightStatus([final]),
        });
      }
    }
    return;
  }

  if (Array.isArray(node)) {
    for (const child of node) collectPlaywrightNode(child, tests, sourcePath, inheritedFile);
  }
}

export function readPlaywrightFile(file) {
  const json = JSON.parse(fs.readFileSync(file, 'utf8'));
  const tests = [];
  collectPlaywrightNode(json, tests, file);
  return tests;
}

export function readJUnitReports(directory) {
  return walkFiles(directory, ['.xml'])
    .filter((file) => /(surefire|failsafe)-reports/.test(path.normalize(file)))
    .flatMap((file) => {
      try {
        return readJUnitFile(file);
      } catch (error) {
        return [
          {
            kind: 'java',
            source: path.basename(file),
            className: path.relative(process.cwd(), file),
            name: 'report-parse-error',
            status: 'failed',
            error: error.message,
          },
        ];
      }
    });
}

export function readPlaywrightReports(directory) {
  return walkFiles(directory, ['.json'])
    .filter((file) => /e2e-test-results\.json$/.test(file))
    .flatMap((file) => {
      try {
        return readPlaywrightFile(file);
      } catch (error) {
        return [
          {
            kind: 'playwright',
            source: path.basename(file),
            id: '',
            title: 'report-parse-error',
            file: path.relative(process.cwd(), file),
            statuses: ['failed'],
            status: 'failed',
            error: error.message,
          },
        ];
      }
    });
}
