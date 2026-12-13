// Fails closed unless every required protocol requirement and every E2E cell
// is represented in the generated evidence manifest with PASS status.
//
// Usage:
//   node scripts/check-conformance-evidence.mjs target/conformance-evidence.json
//   npm run verify:conformance-evidence
//
// CI additionally sets CONFORMANCE_EXPECTED_SHA to prevent reusing a manifest
// built for another commit.

import fs from 'node:fs';
import path from 'node:path';

import { readE2eSpecs, splitTransportList } from './lib/compliance.mjs';

const file = process.argv[2] ?? process.env.CONFORMANCE_EVIDENCE_PATH ?? 'target/conformance-evidence.json';
const manifestPath = path.resolve(process.cwd(), file);

if (!fs.existsSync(manifestPath)) {
  console.error(`Conformance evidence FAILED: ${file} not found. Run scripts/generate-conformance-evidence.mjs first.`);
  process.exit(2);
}

let manifest;
try {
  manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
} catch (error) {
  console.error(`Conformance evidence FAILED: ${file} is not valid JSON (${error.message}).`);
  process.exit(2);
}

const problems = [];

if (manifest.schema_version !== 1) {
  problems.push(`unsupported schema_version: ${manifest.schema_version}`);
}
if (!manifest.source_sha || !manifest.workflow?.run_id || !manifest.workflow?.run_attempt) {
  problems.push('manifest is missing source SHA, workflow run id or run attempt');
}

const expectedSha = process.env.CONFORMANCE_EXPECTED_SHA;
if (expectedSha && manifest.source_sha !== expectedSha) {
  problems.push(`manifest SHA ${manifest.source_sha} does not match expected ${expectedSha}`);
}

const protocol = manifest.protocol ?? [];
for (const requirement of protocol) {
  if (requirement.status !== 'passed') {
    problems.push(`${requirement.id}: ${requirement.status}`);
  }
  for (const [transport, status] of Object.entries(requirement.transports ?? {})) {
    if (status !== 'passed') problems.push(`${requirement.id}/${transport}: ${status}`);
  }
}

const e2e = manifest.e2e ?? [];
const expectedScenarios = readE2eSpecs(process.cwd());
const actualScenarios = new Map(e2e.map((scenario) => [scenario.id, scenario]));

for (const expected of expectedScenarios) {
  const actual = actualScenarios.get(expected.id);
  if (!actual) {
    problems.push(`${expected.id}: missing from generated evidence`);
    continue;
  }
  for (const cell of splitTransportList(expected.cells)) {
    const status = actual.cells?.[cell]?.status;
    if (status !== 'passed') problems.push(`${expected.id}/${cell}: ${status ?? 'missing'}`);
  }
}

if (problems.length > 0) {
  console.error(`Conformance evidence FAILED for ${manifest.source_sha ?? 'unknown SHA'}:`);
  for (const problem of problems) console.error(` - ${problem}`);
  process.exit(1);
}

const protocolPass = protocol.filter((item) => item.status === 'passed').length;
const e2ePass = e2e.filter((scenario) =>
  Object.values(scenario.cells).every((cell) => cell.status === 'passed')).length;

console.log(
  `Conformance evidence OK for ${manifest.source_sha}: `
  + `C100 ${protocolPass}/${protocol.length}, `
  + `E2E scenarios fully green ${e2ePass}/${e2e.length}.`,
);