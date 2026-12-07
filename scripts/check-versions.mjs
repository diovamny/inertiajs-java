import fs from 'node:fs';
import path from 'node:path';
import { execSync } from 'node:child_process';

import { parseReleaseBranch } from './lib/version-label.mjs';
import { parseReleaseGates, validateReleaseGates } from './lib/release-gates.mjs';

// Single-source version check (PLAN v4 §3.1 / H4 / Audit Remediation 0.0.7).
// Fails when version.properties, root pom, module parents, archetypes,
// workflows, examples, specs, policies, README, CHANGELOG or ROADMAP disagree.
const root = process.cwd();
const failures = [];
const ok = (msg) => console.log(`  ok: ${msg}`);
const fail = (msg) => failures.push(msg);

const versionProps = fs.readFileSync(path.join(root, 'version.properties'), 'utf8');
const expected = (versionProps.match(/^project\.version\s*=\s*(.+?)\s*$/m) || [])[1];
if (!expected) {
  console.error('version.properties: missing project.version');
  process.exit(1);
}
console.log(`Expected version: ${expected}`);

const read = (rel) => fs.readFileSync(path.join(root, rel), 'utf8');

// 0. Git branch consistency (if on a release branch, must match expected version).
try {
  let branch = '';
  if (process.env.GITHUB_REF_NAME) {
    branch = process.env.GITHUB_REF_NAME;
  } else {
    branch = execSync('git rev-parse --abbrev-ref HEAD', { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
  }
  if (branch.startsWith('release-')) {
    // Canonical grammar: release-<major>.<minor>.<patch>. Variants such as
    // release-v.0.0.8 or release-.0.0.8 are rejected, never normalized.
    const branchVersion = parseReleaseBranch(branch);
    if (branchVersion === null) {
      fail(`Git branch "${branch}" is not a canonical release branch (expected release-<major>.<minor>.<patch>)`);
    } else if (branchVersion !== expected) {
      fail(`Git branch "${branch}" disagrees with expected version "${expected}"`);
    } else {
      ok(`Git branch "${branch}" matches release version`);
    }
  }
} catch {
  // Ignored in non-git or shallow contexts
}

// 1. Root pom <version>.
const rootPom = read('pom.xml');
const rootVersion = (rootPom.match(/<artifactId>inertia-parent<\/artifactId>\s*<version>([^<]+)<\/version>/) || [])[1];
if (rootVersion !== expected) fail(`pom.xml root version is ${rootVersion}, expected ${expected}`);
else ok('pom.xml root version');

// 2. Module parent versions + direct versions across core, adapters, security, archetypes, benchmarks, examples.
const allPoms = [
  'inertia-core/pom.xml',
  'inertia-tck/pom.xml',
  'spring-inertia/pom.xml',
  'quarkus-inertia/pom.xml',
  'spring-inertia-security/pom.xml',
  'quarkus-inertia-security/pom.xml',
  'archetypes/pom.xml',
  'archetypes/inertia-spring-vue-archetype/pom.xml',
  'archetypes/inertia-spring-react-archetype/pom.xml',
  'archetypes/inertia-spring-svelte-archetype/pom.xml',
  'archetypes/inertia-quarkus-vue-archetype/pom.xml',
  'archetypes/inertia-quarkus-react-archetype/pom.xml',
  'archetypes/inertia-quarkus-svelte-archetype/pom.xml',
  'benchmarks/pom.xml',
  'examples/pom.xml',
  'examples/spring/pom.xml',
  'examples/quarkus/pom.xml',
  'examples/spring/spring-pingcrm/pom.xml',
  'examples/spring/spring-pingcrm-react/pom.xml',
  'examples/spring/spring-pingcrm-svelte/pom.xml',
  'examples/spring/spring-kitchen-sink/pom.xml',
  'examples/quarkus/demo-app/pom.xml',
  'examples/quarkus/kitchen-sink/pom.xml',
  'examples/quarkus/pingcrm/pom.xml',
  'examples/quarkus/pingcrm-react/pom.xml',
  'examples/quarkus/quarkus-pingcrm-svelte/pom.xml',
];

for (const rel of allPoms) {
  const text = read(rel);
  // Check parent version if parent tag belongs to inertia-parent or inertia-archetypes
  const parents = [...text.matchAll(/<parent>[\s\S]*?<artifactId>(?:inertia-parent|inertia-archetypes)<\/artifactId>[\s\S]*?<version>([^<]+)<\/version>/g)].map((m) => m[1]);
  for (const v of parents) {
    if (v !== expected) fail(`${rel}: parent version ${v}, expected ${expected}`);
  }
  if (parents.length > 0) ok(`${rel}: parent version`);
}

// 3. Archetype template defaults.
const archetypeMeta = [
  'archetypes/inertia-spring-vue-archetype/src/main/resources/META-INF/maven/archetype-metadata.xml',
  'archetypes/inertia-spring-react-archetype/src/main/resources/META-INF/maven/archetype-metadata.xml',
  'archetypes/inertia-spring-svelte-archetype/src/main/resources/META-INF/maven/archetype-metadata.xml',
  'archetypes/inertia-quarkus-vue-archetype/src/main/resources/META-INF/maven/archetype-metadata.xml',
  'archetypes/inertia-quarkus-react-archetype/src/main/resources/META-INF/maven/archetype-metadata.xml',
  'archetypes/inertia-quarkus-svelte-archetype/src/main/resources/META-INF/maven/archetype-metadata.xml',
];
for (const rel of archetypeMeta) {
  const text = read(rel);
  if (!text.includes(`<defaultValue>${expected}</defaultValue>`)) {
    fail(`${rel}: missing <defaultValue>${expected}</defaultValue>`);
  } else ok(`${rel}: defaultValue`);
}

// 3b. Archetype templates must declare explicit inertia-core pinned to the
// adapter version: same core everywhere, no transitive drift.
const archetypeTemplatePoms = [
  'archetypes/inertia-spring-vue-archetype/src/main/resources/archetype-resources/pom.xml',
  'archetypes/inertia-spring-react-archetype/src/main/resources/archetype-resources/pom.xml',
  'archetypes/inertia-spring-svelte-archetype/src/main/resources/archetype-resources/pom.xml',
  'archetypes/inertia-quarkus-vue-archetype/src/main/resources/archetype-resources/pom.xml',
  'archetypes/inertia-quarkus-react-archetype/src/main/resources/archetype-resources/pom.xml',
  'archetypes/inertia-quarkus-svelte-archetype/src/main/resources/archetype-resources/pom.xml',
];
for (const rel of archetypeTemplatePoms) {
  const text = read(rel);
  if (!text.includes('<artifactId>inertia-core</artifactId>')) {
    fail(`${rel}: missing explicit inertia-core dependency`);
  } else if (!text.includes('<inertia-core.version>${inertiaAdapterVersion}</inertia-core.version>')) {
    fail(`${rel}: inertia-core.version must derive from \${inertiaAdapterVersion}`);
  } else ok(`${rel}: inertia-core pinned`);
}

// 4. Examples inertia.version pins.
const examplePoms = [
  'examples/spring/spring-pingcrm/pom.xml',
  'examples/spring/spring-pingcrm-react/pom.xml',
  'examples/spring/spring-pingcrm-svelte/pom.xml',
  'examples/spring/spring-kitchen-sink/pom.xml',
  'examples/quarkus/pingcrm/pom.xml',
  'examples/quarkus/pingcrm-react/pom.xml',
  'examples/quarkus/demo-app/pom.xml',
  'examples/quarkus/kitchen-sink/pom.xml',
  'examples/quarkus/quarkus-pingcrm-svelte/pom.xml',
];
for (const rel of examplePoms) {
  const text = read(rel);
  const pins = [...text.matchAll(/<inertia\.version>([^<]+)<\/inertia\.version>/g)].map((m) => m[1]);
  for (const v of pins) {
    if (v !== expected) fail(`${rel}: inertia.version ${v}, expected ${expected}`);
  }
  if (pins.length > 0) ok(`${rel}: inertia.version pin`);
}

// 5. Workflows (CI and Native Tests).
const workflows = [
  '.github/workflows/ci.yml',
  '.github/workflows/native-tests.yml',
];
for (const rel of workflows) {
  const text = read(rel);
  const archMatch = [...text.matchAll(/-DarchetypeVersion=([^\s\\]+)/g)].map((m) => m[1]);
  for (const v of archMatch) {
    if (v !== expected) fail(`${rel}: -DarchetypeVersion is ${v}, expected ${expected}`);
  }
  const adaptMatch = [...text.matchAll(/-DinertiaAdapterVersion=([^\s\\]+)/g)].map((m) => m[1]);
  for (const v of adaptMatch) {
    if (v !== expected) fail(`${rel}: -DinertiaAdapterVersion is ${v}, expected ${expected}`);
  }
  if (archMatch.length > 0 && adaptMatch.length > 0) ok(`${rel}: workflow archetype versions`);
}

// 6. README dependency + archetype versions + version table.
const readme = read('README.md');
if (!readme.includes(`<version>${expected}</version>`)) fail(`README.md: missing <version>${expected}</version>`);
else ok('README.md dependency version');
if (!readme.includes(`-DarchetypeVersion=${expected}`)) fail(`README.md: missing -DarchetypeVersion=${expected}`);
else ok('README.md archetype version');
if (!readme.includes(`| ${expected} | 3.11.0 (pinned) |`)) fail(`README.md: version table missing "| ${expected} | 3.11.0 (pinned) |"`);
else ok('README.md version table');

// 7. CHANGELOG top entry (Crítica 2: must verify the very first entry, not just any entry).
const changelog = read('CHANGELOG.md');
const firstHeaderMatch = changelog.match(/^##\s+([0-9]+\.[0-9]+\.[0-9]+.*?)$/m);
const topChangelogVersion = firstHeaderMatch ? firstHeaderMatch[1].trim() : null;
if (!topChangelogVersion || !topChangelogVersion.startsWith(expected)) {
  fail(`CHANGELOG.md: top entry is "${topChangelogVersion}", expected first entry to start with "${expected}"`);
} else ok(`CHANGELOG.md top entry matches ${expected}`);

// 8. ROADMAP must target current release in Now section.
const roadmap = read('ROADMAP.md');
if (!roadmap.includes(`## Now (${expected}`)) {
  fail(`ROADMAP.md: "Now" section missing "## Now (${expected}"`);
} else ok('ROADMAP.md current release target');

// 9. Compliance specifications and policies.
const complianceSpec = read('specs/inertia-v3-compliance.yaml');
if (!complianceSpec.includes(`(release-${expected},`)) {
  fail(`specs/inertia-v3-compliance.yaml: header missing (release-${expected},`);
} else ok('specs/inertia-v3-compliance.yaml header');

const e2eSpec = read('specs/e2e-compliance.yaml');
if (!e2eSpec.includes(`(release-${expected},`)) {
  fail(`specs/e2e-compliance.yaml: header missing (release-${expected},`);
} else ok('specs/e2e-compliance.yaml header');

const compatPolicy = read('docs/COMPATIBILITY_POLICY.md');
if (!compatPolicy.includes(`release-${expected}`)) {
  fail(`docs/COMPATIBILITY_POLICY.md: missing release-${expected}`);
} else ok('docs/COMPATIBILITY_POLICY.md release header');

const notSupported = read('docs/NOT_SUPPORTED.md');
if (!notSupported.includes(`Honest scope for \`${expected}\``)) {
  fail(`docs/NOT_SUPPORTED.md: missing "Honest scope for \`${expected}\`"`);
} else ok('docs/NOT_SUPPORTED.md honest scope');

// 10. Root package.json is a private tooling workspace, not a Maven artifact.
// It deliberately stays at 1.0.0 and must never be bumped as the adapter version.
const pkg = JSON.parse(read('package.json'));
if (pkg.private !== true) {
  fail('package.json: root workspace must be "private": true');
} else if (pkg.version !== '1.0.0') {
  fail(`package.json: root workspace version must stay "1.0.0" (got "${pkg.version}")`);
} else ok('package.json private tooling workspace (1.0.0)');

// 11. Current-version surfaces that are easy to forget.
const docsIndex = read('docs-site/index.md');
if (!docsIndex.includes(`tagline: v${expected} `)) {
  fail(`docs-site/index.md: hero tagline must reference v${expected}`);
} else ok('docs-site/index.md hero tagline');

const llms = read('docs-site/public/llms.txt');
if (!llms.includes(`Current version: ${expected}`)) {
  fail(`docs-site/public/llms.txt: missing "Current version: ${expected}"`);
} else ok('docs-site/public/llms.txt current version');

// 12. Release-gate policy parsed structurally (fail-closed on typos/contradictions).
let gates;
try {
  gates = parseReleaseGates(read('docs/release-gates.yml'));
} catch (error) {
  fail(`docs/release-gates.yml: could not be parsed (${error.message})`);
}
if (gates !== undefined) {
  const workflowFiles = fs
    .readdirSync(path.join(root, '.github', 'workflows'))
    .filter((name) => /\.ya?ml$/.test(name));
  const gateProblems = validateReleaseGates(gates, {
    expectedVersion: expected,
    requiredWorkflowFiles: workflowFiles,
  });
  if (gateProblems.length > 0) gateProblems.forEach(fail);
  else ok('docs/release-gates.yml policy');
}

if (failures.length > 0) {
  console.error('Version check FAILED:');
  for (const f of failures) console.error(` - ${f}`);
  process.exit(1);
}
console.log(`Version check OK: all sources agree on ${expected}.`);
