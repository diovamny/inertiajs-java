// Computes I100 from the real report-derived evidence manifest.
//
// Unlike specs/e2e-compliance.yaml `verified_cells`, this gate cannot be
// edited by hand: every required client x transport cell must be PASS in
// target/conformance-evidence.json. Skipped, failed and missing cells fail.
//
// Usage:
//   node scripts/check-e2e-matrix.mjs target/conformance-evidence.json
//   npm run verify:e2e-matrix

import fs from 'node:fs';
import path from 'node:path';

import { readE2eSpecs, splitTransportList } from './lib/compliance.mjs';

const file = process.argv[2] ?? process.env.CONFORMANCE_EVIDENCE_PATH ?? 'target/conformance-evidence.json';
const manifestPath = path.resolve(process.cwd(), file);

if (!fs.existsSync(manifestPath)) {
  console.error(`E2E matrix FAILED: ${file} not found; no cells can be counted.`);
  process.exit(2);
}

let manifest;
try {
  manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
} catch (error) {
  console.error(`E2E matrix FAILED: ${file} is not valid JSON (${error.message}).`);
  process.exit(2);
}

const scenarios = readE2eSpecs(process.cwd());
const actual = new Map((manifest.e2e ?? []).map((scenario) => [scenario.id, scenario]));
const problems = [];
let total = 0;
let pass = 0;

for (const scenario of scenarios) {
  const cells = splitTransportList(scenario.cells);
  const evidence = actual.get(scenario.id)?.cells ?? {};

  for (const cell of cells) {
    total += 1;
    const status = evidence[cell]?.status;
    if (status === 'passed') {
      pass += 1;
    } else if (!status) {
      problems.push(`${scenario.id}/${cell}: missing evidence`);
    } else {
      problems.push(`${scenario.id}/${cell}: ${status}`);
    }
  }
}

if (problems.length > 0) {
  console.error(`E2E matrix FAILED: I100 ${pass}/${total} cells proven by reports.`);
  for (const problem of problems) console.error(` - ${problem}`);
  process.exit(1);
}

console.log(`E2E matrix OK: I100 ${pass}/${total} cells proven by report evidence from SHA ${manifest.source_sha}.`);
