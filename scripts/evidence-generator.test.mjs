// E02 self-test for the conformance-evidence pipeline.
//
// Builds a self-contained synthetic CI bundle (specs + JUnit XML + Playwright
// JSON + evidence contract) in a temp directory, then verifies that:
//   1. the unmodified bundle passes both the generator and the checker;
//   2. each of the five E02 negative cases prevents an overall green result:
//      - a mandatory Java method is removed
//      - REST and Reactive transports are swapped
//      - a class name is duplicated across two fully-qualified classes
//      - a browser assertion link is omitted
//      - an artifact's provenance SHA is changed to another commit
//
// Run with: node --test scripts/evidence-generator.test.mjs

import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';

const scriptDir = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.dirname(scriptDir);
const sha = '1111111111111111111111111111111111111111';
const otherSha = '2222222222222222222222222222222222222222';

function write(file, content) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, content, 'utf8');
}

function readJson(file) {
  return JSON.parse(fs.readFileSync(file, 'utf8'));
}

function setup(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'inertia-e02-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));

  for (const name of ['generate-conformance-evidence.mjs', 'check-conformance-evidence.mjs']) {
    write(path.join(dir, 'scripts', name), fs.readFileSync(path.join(scriptDir, name), 'utf8'));
  }
  for (const name of ['compliance.mjs', 'reports.mjs']) {
    write(path.join(dir, 'scripts', 'lib', name), fs.readFileSync(path.join(scriptDir, 'lib', name), 'utf8'));
  }

  write(path.join(dir, 'specs', 'inertia-v3-compliance.yaml'), `
version: 1
entries:
  - id: PROTO-001
    section: "Detection"
    description: "E2E self-test obligation"
    transports: [spring-mvc, quarkus-rest, quarkus-reactive]
    status: TESTED
    test_ref: "CorePolicyTest, HeaderTest, RestTest, ReactiveTest"
    notes: "synthetic"
`);

  write(path.join(dir, 'specs', 'e2e-compliance.yaml'), `
version: 1
clients: [vue]
transports: [spring-mvc, quarkus-rest, quarkus-reactive]
scenarios:
  - id: E2E-01-bootstrap
    description: "synthetic browser scenario"
    spec: "e2e/bootstrap.spec.ts"
    cells: [vue/spring-mvc, vue/quarkus-rest, vue/quarkus-reactive]
    status: E2E_VERIFICADO
`);

  write(path.join(dir, 'specs', 'e2e-cells.json'), `${JSON.stringify({
    version: 1,
    cells: {
      spring: ['vue/spring-mvc'],
      quarkus: ['vue/quarkus-rest'],
      'quarkus-reactive': ['vue/quarkus-reactive'],
    },
  }, null, 2)}\n`);

  write(path.join(dir, 'specs', 'java-test-transports.json'), `${JSON.stringify({
    schema_version: 1,
    groups: [],
  }, null, 2)}\n`);

  const junit = (dirName, file, cases) => write(
    path.join(dir, 'target', 'conformance-reports', 'java', dirName, 'target', 'surefire-reports', file),
    `<?xml version="1.0" encoding="UTF-8"?>\n<testsuite name="${dirName}">\n${cases.join('\n')}\n</testsuite>\n`,
  );
  const tc = (className, name) => `  <testcase classname="${className}" name="${name}" />`;
  const springXml = path.join(dir, 'target', 'conformance-reports', 'java', 'spring-inertia', 'target', 'surefire-reports', 'TEST-HeaderTest.xml');
  junit('spring-inertia', 'TEST-HeaderTest.xml', [
    tc('io.github.diovamny.spring.inertia.protocol.HeaderTest', 'readsHeader[case-a]'),
    tc('io.github.diovamny.spring.inertia.protocol.HeaderTest', 'secondMethod'),
  ]);
  junit('quarkus-inertia', 'TEST-RestTest.xml', [
    tc('io.github.diovamny.quarkus.inertia.protocol.RestTest', 'resolvesRest'),
  ]);
  junit('quarkus-inertia', 'TEST-ReactiveTest.xml', [
    tc('io.github.diovamny.quarkus.inertia.reactive.ReactiveTest', 'resolvesReactive'),
  ]);
  junit('inertia-core', 'TEST-CorePolicyTest.xml', [
    tc('io.github.diovamny.inertia.core.protocol.CorePolicyTest', 'decidesCore'),
  ]);

  const playwright = (name, caseId, title) => write(
    path.join(dir, 'target', 'conformance-reports', 'e2e', name, 'e2e-test-results.json'),
    `${JSON.stringify({
      suites: [{
        file: 'e2e/bootstrap.spec.ts',
        specs: [{ id: caseId, title, tests: [{ status: 'passed', results: [{ status: 'passed' }] }] }],
      }],
    }, null, 2)}\n`,
  );
  playwright('spring', 'boot-vue-spring', 'mounts spring app');
  playwright('quarkus', 'boot-vue-rest', 'mounts rest app');
  playwright('quarkus-reactive', 'boot-vue-reactive', 'mounts reactive app');

  const contractPath = path.join(dir, 'specs', 'evidence-contract.json');
  const contract = {
    schema_version: 1,
    environment: 'unit-test',
    client_version: '3.11.0',
    provenance: {},
    browser: {
      'boot-vue-spring': {
        scenario: 'E2E-01-bootstrap', case: 'boot-vue-spring', client: 'vue',
        transport: 'spring-mvc', route: '/spring', version: '3.11.0', assertion: 'mounts spring app',
      },
      'boot-vue-rest': {
        scenario: 'E2E-01-bootstrap', case: 'boot-vue-rest', client: 'vue',
        transport: 'quarkus-rest', route: '/rest', version: '3.11.0', assertion: 'mounts rest app',
      },
      'boot-vue-reactive': {
        scenario: 'E2E-01-bootstrap', case: 'boot-vue-reactive', client: 'vue',
        transport: 'quarkus-reactive', route: '/reactive', version: '3.11.0', assertion: 'mounts reactive app',
      },
    },
    obligations: {
      'PROTO-001': {
        ref_transports: {
          CorePolicyTest: 'core', HeaderTest: 'spring-mvc',
          RestTest: 'quarkus-rest', ReactiveTest: 'quarkus-reactive',
        },
        required_methods: {
          CorePolicyTest: ['decidesCore'], HeaderTest: ['readsHeader'],
          RestTest: ['resolvesRest'], ReactiveTest: ['resolvesReactive'],
        },
      },
    },
    exemptions: {},
    transport_overrides: {},
  };
  write(contractPath, `${JSON.stringify(contract, null, 2)}\n`);

  const output = path.join(dir, 'target', 'conformance-evidence.json');
  const run = (script, extra = []) => spawnSync(
    process.execPath,
    [path.join(dir, 'scripts', script), ...extra],
    {
      cwd: dir,
      env: { ...process.env, CONFORMANCE_EXPECTED_SHA: sha },
      encoding: 'utf8',
    },
  );
  const generate = () => run('generate-conformance-evidence.mjs', [
    '--sha', sha, '--run-id', '100', '--run-attempt', '1',
    '--contract', 'specs/evidence-contract.json',
    '--output', 'target/conformance-evidence.json',
  ]);
  const check = () => run('check-conformance-evidence.mjs', ['target/conformance-evidence.json']);

  return {
    dir, output, contractPath, contract, springXml, generate, check,
    writeContract: (value) => write(contractPath, `${JSON.stringify(value, null, 2)}\n`),
  };
}

function green(ctx) {
  const gen = ctx.generate();
  const check = ctx.check();
  return { gen, check, manifest: readJson(ctx.output) };
}

function assertBlocked(ctx, expectedCode) {
  const gen = ctx.generate();
  const check = ctx.check();
  const manifest = readJson(ctx.output);
  const codes = manifest.validation.map((item) => item.code);
  assert.ok(gen.status !== 0 || check.status !== 0,
    `expected pipeline to fail but both stages were green (validation: ${codes.join(', ')})`);
  assert.notEqual(check.status, 0, 'checker must reject the mutated evidence');
  assert.ok(codes.includes(expectedCode) || gen.status !== 0,
    `expected ${expectedCode}, got ${codes.join(', ') || '(none)'}`);
  return { gen, check, codes };
}

test('baseline synthetic bundle passes generator and checker', (t) => {
  const ctx = setup(t);
  const { gen, check, manifest } = green(ctx);
  assert.equal(gen.status, 0, gen.stderr || gen.stdout);
  assert.equal(check.status, 0, check.stderr || check.stdout);
  assert.deepEqual(manifest.validation, []);
  assert.equal(manifest.protocol[0].status, 'passed');

  const obligations = manifest.protocol[0].obligations;
  assert.ok(obligations.length > 0);
  for (const obligation of obligations) {
    assert.ok(obligation.module, 'module present');
    assert.ok(obligation.className.includes('.'), 'fully-qualified class present');
    assert.ok(obligation.method, 'method present');
    assert.ok('variant' in obligation, 'parametrized variant field present');
    assert.ok(['spring-mvc', 'quarkus-rest', 'quarkus-reactive'].includes(obligation.transport));
    assert.equal(obligation.httpVisit, true);
    assert.ok(obligation.provenance?.sha, 'report provenance present');
  }
  const core = manifest.protocol[0].core.obligations;
  assert.equal(core.length, 1);
  assert.equal(core[0].transport, 'core');
  assert.equal(core[0].httpVisit, false, 'core tests must not credit an HTTP visit');

  for (const cell of Object.values(manifest.e2e[0].cells)) {
    const linked = cell.assertions.find((item) => item.linked);
    assert.ok(linked, 'browser assertion linked');
    for (const field of ['scenario', 'case', 'client', 'transport', 'route', 'version']) {
      assert.ok(linked[field], `${field} present`);
    }
  }
  console.log('baseline check:', check.stdout.trim());
});

test('NEGATIVE 1: removing a mandatory method blocks success', (t) => {
  const ctx = setup(t);
  const xml = fs.readFileSync(ctx.springXml, 'utf8')
    .replace(/  <testcase classname="[^"]*HeaderTest" name="readsHeader\[case-a\]" \/>\n?/, '');
  fs.writeFileSync(ctx.springXml, xml, 'utf8');
  const { codes } = assertBlocked(ctx, 'MISSING_REQUIRED_METHOD');
  console.log('negative 1 codes:', codes.join(', '));
});

test('NEGATIVE 2: swapping REST and Reactive blocks success', (t) => {
  const ctx = setup(t);
  const mutated = structuredClone(ctx.contract);
  mutated.transport_overrides = {
    'io.github.diovamny.quarkus.inertia.protocol.RestTest': ['quarkus-reactive'],
    'io.github.diovamny.quarkus.inertia.reactive.ReactiveTest': ['quarkus-rest'],
  };
  ctx.writeContract(mutated);
  const { codes } = assertBlocked(ctx, 'REF_TRANSPORT_MISMATCH');
  console.log('negative 2 codes:', codes.join(', '));
});

test('NEGATIVE 3: duplicate class names block success', (t) => {
  const ctx = setup(t);
  write(
    path.join(ctx.dir, 'target', 'conformance-reports', 'java', 'quarkus-inertia', 'target',
      'surefire-reports', 'TEST-RestTestDuplicate.xml'),
    '<?xml version="1.0" encoding="UTF-8"?>\n<testsuite name="quarkus-duplicate">\n'
    + '  <testcase classname="io.github.diovamny.quarkus.inertia.protocol.dup.RestTest" name="resolvesRest" />\n'
    + '</testsuite>\n',
  );
  const { codes } = assertBlocked(ctx, 'DUPLICATE_CLASS_NAME');
  console.log('negative 3 codes:', codes.join(', '));
});

test('NEGATIVE 4: omitting a browser assertion blocks success', (t) => {
  const ctx = setup(t);
  const mutated = structuredClone(ctx.contract);
  delete mutated.browser['boot-vue-rest'];
  ctx.writeContract(mutated);
  const { codes } = assertBlocked(ctx, 'MISSING_BROWSER_LINK');
  console.log('negative 4 codes:', codes.join(', '));
});

test('NEGATIVE 5: changing an artifact SHA blocks success', (t) => {
  const ctx = setup(t);
  const mutated = structuredClone(ctx.contract);
  mutated.provenance['target/conformance-reports/e2e/spring/e2e-test-results.json'] = { sha: otherSha };
  ctx.writeContract(mutated);
  const { codes } = assertBlocked(ctx, 'MIXED_COMMIT_ARTIFACT');
  console.log('negative 5 codes:', codes.join(', '));
});
