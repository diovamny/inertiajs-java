// E02: a simple Java class name is a lookup hint, not a sufficient criterion.
// Resolve every documented test reference to a module + fully-qualified class
// name. A name that exists in more than one module is only acceptable when the
// same matrix row explicitly covers both transports; otherwise the reference
// is ambiguous and fails closed.

import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const matrixPath = path.join(root, 'docs', 'protocol-compatibility.md');
const text = fs.readFileSync(matrixPath, 'utf8');

// Table layout: # | Category | Requirement | Source | Status | Spring | Quarkus
// | E2E | Test | Notes (generated from specs/inertia-v3-compliance.yaml).
const rows = [...text.matchAll(/^\|\s*\d+\s*\|(.*)\|\s*$/gm)]
  .map((match) => match[1].split('|').map((cell) => cell.trim()));

const covered = (cell) => Boolean(cell) && !/^[—–-]$/.test(cell.trim());

const testRefs = [];
for (const cells of rows) {
  const testCell = cells[7] ?? '';
  const names = testCell.split(',').map((part) => part.trim())
    .map((name) => name.replace(/\s*\(.*?\)\s*$/, '').trim())
    .filter((name) => /^[A-Za-z0-9_]+$/.test(name));
  testRefs.push({ names, spring: covered(cells[4]), quarkus: covered(cells[5]) });
}

// FQCN is derived from the path relative to <module>/src/test/java.
// Identical non-test stubs (e.g. jakarta.persistence.Entity in two modules)
// are not obligations; only test references from the matrix are validated.
const bySimple = new Map();
for (const dir of ['spring-inertia/src/test/java', 'quarkus-inertia/src/test/java', 'inertia-core/src/test/java', 'inertia-tck/src/test/java']) {
  const fullDir = path.join(root, dir);
  if (!fs.existsSync(fullDir)) continue;

  const walk = (current) => {
    for (const entry of fs.readdirSync(current, { withFileTypes: true })) {
      const next = path.join(current, entry.name);
      if (entry.isDirectory()) {
        walk(next);
      } else if (entry.isFile() && entry.name.endsWith('.java')) {
        const fqcn = path.relative(fullDir, next).replace(/\\/g, '/').replace(/\.java$/, '').split('/').join('.');
        const simple = path.basename(entry.name, '.java');
        if (!bySimple.has(simple)) bySimple.set(simple, []);
        bySimple.get(simple).push({ fqcn, module: dir.split('/')[0] });
      }
    }
  };

  walk(fullDir);
}

const missing = [];
const ambiguous = [];
let resolved = 0;
let crossModule = 0;
for (const row of testRefs) {
  for (const name of row.names) {
    const matches = bySimple.get(name) ?? [];
    if (matches.length === 0) {
      missing.push(name);
      continue;
    }
    resolved += 1;
    if (matches.length > 1) {
      if (!(row.spring && row.quarkus)) {
        ambiguous.push(`${name} -> ${matches.map((m) => m.fqcn).join(', ')} (row does not cover both transports)`);
      } else {
        crossModule += 1;
      }
    }
  }
}

const problems = [];
if (missing.length > 0) {
  problems.push(`missing documented test classes: ${[...new Set(missing)].join(', ')}`);
}
if (ambiguous.length > 0) {
  problems.push(`ambiguous simple class names: ${[...new Set(ambiguous)].join('; ')}`);
}

if (problems.length > 0) {
  console.error('Matrix validation FAILED:');
  for (const problem of problems) console.error(` - ${problem}`);
  process.exit(1);
}

console.log(`Matrix validation OK: ${resolved} test references resolved to fully-qualified classes `
  + `(${crossModule} explicitly cross-module, ${bySimple.size} unique class names).`);
