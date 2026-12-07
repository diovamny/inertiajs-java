// Validate the check-runs for a release SHA against docs/release-gates.yml.
//
// Usage: node scripts/verify-release-checks.mjs <check-runs.jsonl>
//
// The workflow collects check-runs with:
//   gh api --paginate ".../commits/<sha>/check-runs?per_page=100" \
//     --jq '.check_runs[] | {name: .name, status: .status, conclusion: .conclusion}'
// Every required check must appear at least once, be `completed`, and every
// matching run must conclude `success`. A single failed/queued/cancelled run
// for a required name fails the gate (no "last one wins").

import fs from 'node:fs';
import path from 'node:path';

import { parseReleaseGates } from './lib/release-gates.mjs';

const input = process.argv[2];
if (!input) {
  console.error('usage: node scripts/verify-release-checks.mjs <check-runs.jsonl>');
  process.exit(2);
}

const expected = (fs.readFileSync(path.join(process.cwd(), 'version.properties'), 'utf8').match(
  /^project\.version\s*=\s*(.+?)\s*$/m,
) || [])[1];

const gates = parseReleaseGates(fs.readFileSync(path.join(process.cwd(), 'docs/release-gates.yml'), 'utf8'));

const runs = fs
  .readFileSync(input, 'utf8')
  .split(/\r?\n/)
  .map((line) => line.trim())
  .filter(Boolean)
  .map((line) => {
    try {
      return JSON.parse(line);
    } catch {
      return null;
    }
  })
  .filter((run) => run && typeof run.name === 'string');

const required = [...(gates.required_checks ?? [])];
if (gates.live_props_broker_e2e_claim === true) {
  for (const check of gates.optional_checks ?? []) {
    if (check.required_when_claim === true) required.push(check);
  }
}

function matches(check, run) {
  const name = run.name.toLowerCase();
  const target = check.name.toLowerCase();
  if (check.match === 'exact') return name === target;
  return name === target || name.startsWith(`${target} `);
}

const problems = [];

for (const check of required) {
  const matching = runs.filter((run) => matches(check, run));
  if (matching.length === 0) {
    problems.push(`missing required check "${check.name}" (${check.workflow})`);
    continue;
  }
  for (const run of matching) {
    if (run.status !== 'completed') {
      problems.push(`required check "${run.name}" is ${run.status || 'unknown'}`);
    } else if (run.conclusion !== 'success') {
      problems.push(`required check "${run.name}" concluded "${run.conclusion}"`);
    }
  }
}

if (gates.live_props_broker_e2e_claim === false) {
  const brokerRuns = runs.filter((run) => /live-props-broker-real/i.test(run.name));
  if (brokerRuns.length > 0) {
    console.log(
      `note: live-props-broker-real ran informationally (${brokerRuns.length} run(s)); claim is false, not gating the release.`,
    );
  }
}

if (problems.length > 0) {
  console.error(`Release gate FAILED for ${expected}:`);
  for (const problem of problems) console.error(` - ${problem}`);
  process.exit(1);
}

console.log(`Release gate OK for ${expected}: ${required.length} required check group(s) are green.`);
