// Fail-closed guard against unprovable marketing claims in user-facing content.
// The project has its own conformance suite but is not externally certified and
// is not endorsed by the Inertia.js team, so these phrases must never ship as
// project claims. Historical documents may quote them only if explicitly
// allowlisted here.

import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();

const BANNED = [
  { name: 'most complete', pattern: /most complete/i },
  { name: 'most feature-complete', pattern: /most feature-complete/i },
  { name: 'protocol-certified', pattern: /protocol-certified/i },
  { name: 'TCK-certified', pattern: /TCK-certified/i },
];

// Historical/audit documents are allowed to quote past wording.
const ALLOWED_FILES = new Set([
  'CHANGELOG.md',
  'docs/migration.md',
  'docs/archetype-certification.md',
  'docs/demo-certification.md',
  'docs-site/reference/changelog.md',
  'docs-site/reference/migration.md',
]);

const ROOTS = ['README.md', 'docs', 'docs-site', 'scripts/generate-llms-full.mjs'];
const SKIP_DIRS = new Set(['node_modules', '.git', 'dist', 'cache', 'target']);
const SKIP_FILES = new Set(['docs-site/public/llms-full.txt']);
const EXTENSIONS = new Set(['.md', '.mdx', '.mjs', '.mts', '.txt', '.json']);

function toPosix(p) {
  return p.split(path.sep).join('/');
}

const failures = [];

function inspectFile(file) {
  const rel = toPosix(path.relative(root, file));
  if (SKIP_FILES.has(rel)) return;
  if (ALLOWED_FILES.has(rel)) return;
  // Frozen audit reports quote historical marketing wording verbatim.
  if (rel.startsWith('docs/audits/')) return;
  if (!EXTENSIONS.has(path.extname(file).toLowerCase())) return;

  const text = fs.readFileSync(file, 'utf8');
  const lines = text.split(/\r?\n/);
  for (let i = 0; i < lines.length; i += 1) {
    for (const banned of BANNED) {
      if (banned.pattern.test(lines[i])) {
        failures.push(`${rel}:${i + 1}: "${banned.name}" -> ${lines[i].trim()}`);
      }
    }
  }
}

function walk(target) {
  const full = path.join(root, target);
  if (!fs.existsSync(full)) return;
  const stat = fs.statSync(full);
  if (stat.isFile()) {
    inspectFile(full);
    return;
  }
  for (const entry of fs.readdirSync(full, { withFileTypes: true })) {
    if (SKIP_DIRS.has(entry.name)) continue;
    const child = path.join(full, entry.name);
    if (entry.isDirectory()) walk(path.relative(root, child));
    else inspectFile(child);
  }
}

for (const target of ROOTS) walk(target);

if (failures.length > 0) {
  console.error('Found unsupported claims (official/certification wording):');
  for (const failure of failures) console.error(` - ${failure}`);
  console.error('');
  console.error('Rewrite as "community-maintained" / "own conformance suite", or allowlist a historical quote.');
  process.exit(1);
}

console.log('Forbidden-claims guard OK: no unprovable certification/“most complete” claims in source content.');
