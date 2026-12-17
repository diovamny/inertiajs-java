// Unit tests for the "not applicable on this transport" exemption.
//
// The exemption exists because one test in e2e/feature-matrix.spec.ts asserts
// a contract that only holds on Reactive Routes bases. The guard that matters
// most is the last case: an exemption can only ever remove a SKIPPED report.

import assert from 'node:assert/strict';
import test from 'node:test';

import { parseNaTests, reportIsNotApplicable } from './compliance.mjs';

test('parses a spec::title=>transports declaration', () => {
  const entries = parseNaTests(
    'feature-matrix.spec.ts::reactive CSRF failure is denied with recovery flash=>spring-mvc,quarkus-rest',
  );
  assert.equal(entries.length, 1);
  assert.equal(entries[0].spec, 'feature-matrix.spec.ts');
  assert.equal(entries[0].title, 'reactive csrf failure is denied with recovery flash');
  assert.deepEqual(entries[0].transports, ['spring-mvc', 'quarkus-rest']);
});

test('parses several declarations separated by semicolons', () => {
  const entries = parseNaTests(
    'a.spec.ts::one=>spring-mvc; b.spec.ts::two=>quarkus-rest,quarkus-reactive',
  );
  assert.equal(entries.length, 2);
  assert.deepEqual(entries[1].transports, ['quarkus-rest', 'quarkus-reactive']);
});

test('an empty or absent declaration yields nothing', () => {
  assert.deepEqual(parseNaTests(undefined), []);
  assert.deepEqual(parseNaTests(''), []);
});

test('a malformed declaration fails closed instead of being ignored', () => {
  assert.throws(() => parseNaTests('feature-matrix.spec.ts has no arrows'), /invalid na_tests entry/);
});

test('only a skipped report is excused, and only on a declared transport', () => {
  const entries = parseNaTests(
    'feature-matrix.spec.ts::reactive CSRF failure is denied with recovery flash=>spring-mvc,quarkus-rest',
  );
  const base = { file: 'feature-matrix.spec.ts', title: 'reactive CSRF failure is denied with recovery flash' };

  assert.equal(reportIsNotApplicable({ ...base, status: 'skipped' }, 'spring-mvc', entries), true);
  assert.equal(reportIsNotApplicable({ ...base, status: 'skipped' }, 'quarkus-rest', entries), true);

  // A test that RUNS is never excused -- that is the whole point of the guard.
  assert.equal(reportIsNotApplicable({ ...base, status: 'failed' }, 'spring-mvc', entries), false);
  assert.equal(reportIsNotApplicable({ ...base, status: 'passed' }, 'quarkus-rest', entries), false);

  // A transport that is not declared keeps failing closed.
  assert.equal(reportIsNotApplicable({ ...base, status: 'skipped' }, 'quarkus-reactive', entries), false);
  assert.equal(reportIsNotApplicable({ ...base, status: 'skipped' }, 'spring-mvc', []), false);

  // A different test in the same file is not excused.
  assert.equal(
    reportIsNotApplicable({ file: 'feature-matrix.spec.ts', title: 'another contract', status: 'skipped' }, 'spring-mvc', entries),
    false,
  );
});
