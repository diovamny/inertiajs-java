// Validates that each release module declares the PIT floors fixed by the
// 0.0.8 plan. The root thresholds remain a guard for future modules; this
// script fails closed when a module diverges from the versioned plan map.
//
// Usage:
//   node scripts/check-pit-floors.mjs
//   npm run verify:pit-floors

import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const expected = {
  'inertia-core': [60, 75],
  'spring-inertia': [45, 65],
  'quarkus-inertia': [45, 65],
  'spring-inertia-security': [35, 60],
  'quarkus-inertia-security': [10, 10],
  'inertia-tck': [25, 25],
};

const rootPom = fs.readFileSync(path.join(root, 'pom.xml'), 'utf8');
const modules = [...rootPom.matchAll(/<module>\s*([^<]+?)\s*<\/module>/g)]
  .map((match) => match[1]);

if (modules.length === 0) {
  console.error('PIT floor check FAILED: no Maven modules declared in the root pom.xml.');
  process.exit(2);
}

function property(pom, name) {
  const match = pom.match(new RegExp(`<${name}>\\s*([^<]+?)\\s*</${name}>`));
  return match ? Number(match[1]) : null;
}

const problems = [];
for (const [module, [mutation, coverage]] of Object.entries(expected)) {
  if (!modules.includes(module)) {
    problems.push(`${module}: missing from root modules`);
    continue;
  }
  const pom = fs.readFileSync(path.join(root, module, 'pom.xml'), 'utf8');
  const actualMutation = property(pom, 'pit.mutation.minimum');
  const actualCoverage = property(pom, 'pit.coverage.minimum');

  if (actualMutation !== mutation) {
    problems.push(`${module}: pit.mutation.minimum is ${actualMutation ?? 'missing'}, expected ${mutation}`);
  }
  if (actualCoverage !== coverage) {
    problems.push(`${module}: pit.coverage.minimum is ${actualCoverage ?? 'missing'}, expected ${coverage}`);
  }
}

if (problems.length > 0) {
  console.error('PIT floor reconciliation FAILED:');
  for (const problem of problems) console.error(` - ${problem}`);
  process.exit(1);
}

console.log(`PIT floors OK: ${Object.keys(expected).length} modules match the 0.0.8 plan (mutation/coverage).`);
