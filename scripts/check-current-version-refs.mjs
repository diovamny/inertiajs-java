// Fail-closed guard against residual references to the previous release version
// (`0.0.7`) in *current* content. Historical documents, migration/changelog
// entries and frozen audit evidence are allowlisted explicitly below; new
// occurrences of `0.0.7` anywhere else fail the build so a release cannot ship
// with mixed versions.
//
// Generated artifacts (docs/protocol-compatibility.md, docs-site/public/llms-full.txt)
// are validated by regenerating them and checking `git diff --exit-code`, not by
// this scanning guard.

import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const previous = '0.0.7';
const expected = (fs.readFileSync(path.join(root, 'version.properties'), 'utf8').match(
  /^project\.version\s*=\s*(.+?)\s*$/m,
) || [])[1];

if (!expected) {
  console.error('check-current-version-refs: version.properties is missing project.version');
  process.exit(1);
}

const SKIP_DIRS = new Set([
  '.git',
  'node_modules',
  'target',
  'build',
  'dist',
  'site',
  '.vitepress/cache',
  '.vitepress/dist',
]);
const SCAN_EXTENSIONS = new Set([
  '.md',
  '.mdx',
  '.mjs',
  '.js',
  '.ts',
  '.mts',
  '.json',
  '.yaml',
  '.yml',
  '.xml',
  '.java',
  '.properties',
  '.txt',
  '.kt',
]);

// Files whose `0.0.7` references are legitimately historical and must stay.
const ALLOWED_FILES = new Set([
  'CHANGELOG.md',
  'ROADMAP.md', // previous-release sections are handled below
  'scripts/check-current-version-refs.mjs', // defines the previous version itself
  'docs/migration.md',
  // E03: the rollback rehearsal's whole subject is going back to 0.0.7.
  'docs/rollback-drill.md',
  'docs/demo-certification.md',
  'docs/archetype-certification.md',
  'docs-site/reference/migration.md',
  'docs-site/reference/changelog.md',
  'specs/inertia-v3-baseline-2026-11-30.yaml',
  'scripts/lib/version-label.mjs', // documents the historical branch range
]);

// Per-file line exceptions for mixed current/historical documents.
const ALLOWED_LINES = [
  { file: 'scripts/check-versions.mjs', pattern: /Audit Remediation 0\.0\.7/ },
  { file: 'docs-site/guide/quarkus-reactive.md', pattern: /stable since 0\.0\.7/ },
  { file: 'docs-site/reference/not-supported.md', pattern: /for `0\.0\.7`/ },
  // API compatibility baseline: the last published release, intentionally 0.0.7.
  { file: 'pom.xml', pattern: /<version>0\.0\.7<\/version>/ },
];

const GENERATED = new Set([
  'docs/protocol-compatibility.md',
  'docs-site/public/llms-full.txt',
]);

function toPosix(p) {
  return p.split(path.sep).join('/');
}

function walk(dir, out) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === 'node_modules' || entry.name === '.git') continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (SKIP_DIRS.has(entry.name)) continue;
      if (toPosix(full).includes('.vitepress/cache')) continue;
      if (toPosix(full).includes('.vitepress/dist')) continue;
      walk(full, out);
    } else {
      out.push(full);
    }
  }
}

const files = [];
walk(root, files);

const failures = [];
let allowedHits = 0;

for (const file of files) {
  const rel = toPosix(path.relative(root, file));
  if (GENERATED.has(rel)) continue;
  if (!SCAN_EXTENSIONS.has(path.extname(file).toLowerCase())) continue;

  const text = fs.readFileSync(file, 'utf8');
  if (!text.includes(previous)) continue;

  const lines = text.split(/\r?\n/);
  let roadmapPreviousStart = -1;
  if (rel === 'ROADMAP.md') {
    roadmapPreviousStart = lines.findIndex((l) => l.includes(`## Previous (${previous}`));
  }

  for (let i = 0; i < lines.length; i += 1) {
    const line = lines[i];
    if (!line.includes(previous)) continue;

    // Frozen audit reports are evidence of the audited release, never current content.
    if (rel.startsWith('docs/audits/')) {
      allowedHits += 1;
      continue;
    }

    if (ALLOWED_FILES.has(rel)) {
      if (rel === 'ROADMAP.md') {
        // Only the Previous sections may mention 0.0.7; the Now section must not.
        if (roadmapPreviousStart !== -1 && i >= roadmapPreviousStart) {
          allowedHits += 1;
          continue;
        }
      } else {
        allowedHits += 1;
        continue;
      }
    }

    if (ALLOWED_LINES.some((entry) => entry.file === rel && entry.pattern.test(line))) {
      allowedHits += 1;
      continue;
    }

    failures.push(`${rel}:${i + 1}: ${line.trim()}`);
  }
}

if (failures.length > 0) {
  console.error(`Found ${failures.length} stale "${previous}" reference(s) in current content:`);
  for (const failure of failures) console.error(` - ${failure}`);
  console.error('');
  console.error('Update them to the current version or add a narrow, justified allowlist entry.');
  process.exit(1);
}

console.log(
  `Current-version guard OK: no stray "${previous}" references (${allowedHits} justified historical reference(s), current ${expected}).`,
);
