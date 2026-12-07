import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';

import { parseReleaseGates, validateReleaseGates } from './release-gates.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(here, '..', '..');

const goodYaml = `schema_version: 1
project_version: 0.0.8
live_props_broker_e2e_claim: false
required_checks:
  - name: Java 21 / unit + quality
    workflow: ci.yml
    match: exact
  - name: E2E contracts
    workflow: ci.yml
    match: prefix
optional_checks:
  - name: live-props-broker-real
    workflow: ci.yml
    match: prefix
    required_when_claim: true
`;

test('parses mappings, sequences of mappings and scalars', () => {
  const gates = parseReleaseGates(goodYaml);
  assert.equal(gates.schema_version, 1);
  assert.equal(gates.project_version, '0.0.8');
  assert.equal(gates.live_props_broker_e2e_claim, false);
  assert.equal(gates.required_checks.length, 2);
  assert.deepEqual(gates.required_checks[0], {
    name: 'Java 21 / unit + quality',
    workflow: 'ci.yml',
    match: 'exact',
  });
  assert.deepEqual(gates.optional_checks[0], {
    name: 'live-props-broker-real',
    workflow: 'ci.yml',
    match: 'prefix',
    required_when_claim: true,
  });
});

test('accepts a consistent policy', () => {
  const problems = validateReleaseGates(parseReleaseGates(goodYaml), {
    expectedVersion: '0.0.8',
    requiredWorkflowFiles: ['ci.yml'],
  });
  assert.deepEqual(problems, []);
});

test('rejects claim true without the broker check in required_checks', () => {
  const gates = parseReleaseGates(goodYaml);
  gates.live_props_broker_e2e_claim = true;
  const problems = validateReleaseGates(gates, { expectedVersion: '0.0.8' });
  assert.ok(problems.some((p) => p.includes('is true but "live-props-broker-real"')));
});

test('rejects claim false while the broker check is required', () => {
  const gates = parseReleaseGates(goodYaml);
  gates.required_checks.push({
    name: 'live-props-broker-real',
    workflow: 'ci.yml',
    match: 'prefix',
  });
  const problems = validateReleaseGates(gates, { expectedVersion: '0.0.8' });
  assert.ok(problems.some((p) => p.includes('is false but "live-props-broker-real"')));
});

test('rejects non-boolean claim, wrong version and unknown workflows', () => {
  const gates = parseReleaseGates(goodYaml);
  gates.live_props_broker_e2e_claim = 'false';
  gates.project_version = '9.9.9';
  const problems = validateReleaseGates(gates, {
    expectedVersion: '0.0.8',
    requiredWorkflowFiles: ['docs.yml'],
  });
  assert.ok(problems.some((p) => p.includes('must be an explicit boolean')));
  assert.ok(problems.some((p) => p.includes('project_version')));
  assert.ok(problems.some((p) => p.includes('unknown workflow "ci.yml"')));
});

test('the repository release-gates policy is valid', () => {
  const expected = (fs.readFileSync(path.join(root, 'version.properties'), 'utf8').match(
    /^project\.version\s*=\s*(.+?)\s*$/m,
  ) || [])[1];
  const gates = parseReleaseGates(fs.readFileSync(path.join(root, 'docs', 'release-gates.yml'), 'utf8'));
  const workflowFiles = fs
    .readdirSync(path.join(root, '.github', 'workflows'))
    .filter((name) => /\.ya?ml$/.test(name));
  const problems = validateReleaseGates(gates, {
    expectedVersion: expected,
    requiredWorkflowFiles: workflowFiles,
  });
  assert.deepEqual(problems, []);
  assert.equal(gates.live_props_broker_e2e_claim, false);
});
