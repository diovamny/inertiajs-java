// Builds target/conformance-evidence.json from real CI report artifacts.
//
// This script never invents evidence: it consumes downloaded Surefire/Failsafe
// XML and Playwright JSON reports, matches them against the versioned specs,
// and records PASS/FAILED/SKIPPED/NOT_RUN per requirement and per E2E cell.
//
// Usage:
//   node scripts/generate-conformance-evidence.mjs \
//     --junit-dir artifacts/java --e2e-dir artifacts/e2e \
//     --output target/conformance-evidence.json
//
// SHA/run metadata is mandatory: it comes from CLI flags in local runs and
// from GITHUB_* in CI. A missing SHA, run id or attempt fails closed.
//
// See docs/npm-audit-remediation-2026-12-10.md for the unrelated npm audit
// gate; this evidence pipeline is independent.

import fs from 'node:fs';
import path from 'node:path';

import {
  normalizeCell,
  parseNaTests,
  readE2eSpecs,
  readProtocolSpecs,
  reportIsNotApplicable,
  splitTestRefs,
  splitTransportList,
} from './lib/compliance.mjs';
import { readJUnitReports, readPlaywrightReports } from './lib/reports.mjs';

function parseArgs(argv) {
  const args = {};
  for (let i = 0; i < argv.length; i += 1) {
    const item = argv[i];
    if (!item.startsWith('--')) continue;
    const key = item.slice(2);
    const value = argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[++i] : 'true';
    args[key] = value;
  }
  return args;
}

const args = parseArgs(process.argv.slice(2));
const root = process.cwd();
const junitDir = args['junit-dir'] ?? process.env.CONFORMANCE_JUNIT_DIR ?? 'target/conformance-reports/java';
const e2eDir = args['e2e-dir'] ?? process.env.CONFORMANCE_PLAYWRIGHT_DIR ?? 'target/conformance-reports/e2e';
const cellsFile = args['cells'] ?? process.env.CONFORMANCE_CELLS_JSON ?? 'specs/e2e-cells.json';
const scopesFile = args['test-scopes'] ?? process.env.CONFORMANCE_TEST_SCOPES ?? 'specs/java-test-transports.json';
const outputFile = args.output ?? process.env.CONFORMANCE_EVIDENCE_PATH ?? 'target/conformance-evidence.json';
const cellMapping = JSON.parse(fs.readFileSync(path.resolve(root, cellsFile), 'utf8'));

const sourceSha = args.sha ?? process.env.GITHUB_SHA ?? '';
const runId = args['run-id'] ?? process.env.GITHUB_RUN_ID ?? '';
const runAttempt = args['run-attempt'] ?? process.env.GITHUB_RUN_ATTEMPT ?? '';
const workflowName = args.workflow ?? process.env.GITHUB_WORKFLOW ?? '';
const jobName = args.job ?? process.env.GITHUB_JOB ?? '';

if (!sourceSha || !runId || !runAttempt) {
  console.error('Conformance evidence FAILED: --sha, --run-id and --run-attempt are required (fails closed).');
  process.exit(2);
}

const javaReports = readJUnitReports(path.resolve(root, junitDir));
const e2eReports = readPlaywrightReports(path.resolve(root, e2eDir));

// Diagnostics: when a cell comes back not_run the manifest must say WHY. A
// missing artifact, an unmapped artifact name and an unmatched spec file are
// three different failures and need three different fixes, so the generator
// prints what it actually saw instead of leaving the reader to guess.
function reportDiagnostics() {
  const allFiles = [];
  const walkDir = (dir, depth) => {
    if (depth > 4) return;
    let entries;
    try {
      entries = fs.readdirSync(dir, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) {
        allFiles.push(`${path.relative(root, full)}/`);
        walkDir(full, depth + 1);
      } else if (entry.name.endsWith('.json')) {
        allFiles.push(path.relative(root, full));
      }
    }
  };
  walkDir(path.resolve(root, e2eDir), 0);
  console.log(`  files under ${e2eDir}: ${allFiles.length}`);
  for (const file of allFiles.slice(0, 40)) console.log(`    ${file}`);

  const keys = new Map();
  for (const report of e2eReports) {
    const key = artifactKey(report) ?? '<unmapped>';
    keys.set(key, (keys.get(key) ?? 0) + 1);
  }
  const files = new Map();
  for (const report of e2eReports) {
    const file = report.file || '<none>';
    files.set(file, (files.get(file) ?? 0) + 1);
  }
  const unmapped = [...keys.entries()].filter(([key]) => key === '<unmapped>');
  const sortedKeys = [...keys.entries()].sort((a, b) => a[0].localeCompare(b[0]));
  console.log(`Conformance evidence diagnostics: ${e2eReports.length} playwright tests, `
    + `${sortedKeys.length} artifact key(s)`);
  console.log(`  artifact keys: ${sortedKeys.map(([k, n]) => `${k}(${n})`).join(', ')}`);
  console.log(`  spec files:   ${[...files.entries()].sort((a, b) => a[0].localeCompare(b[0]))
    .map(([f, n]) => `${f}(${n})`).join(', ')}`);
  if (unmapped.length > 0) {
    console.log(`  WARNING: ${unmapped[0][1]} report(s) have no artifact key (not counted for any cell)`);
  }

  const naApplied = e2eScenarios.reduce(
    (total, scenario) => total + Object.values(scenario.cells)
      .reduce((cellTotal, cell) => cellTotal + cell.excludedNa.length, 0),
    0,
  );
  if (naApplied > 0) {
    console.log(`  na_tests exemptions applied: ${naApplied} skipped report(s), `
      + 'recorded per cell as excludedNa');
  }
}

if (javaReports.length === 0) {
  console.error(`Conformance evidence FAILED: no JUnit Surefire/Failsafe reports found in ${junitDir}.`);
  process.exit(2);
}
if (e2eReports.length === 0) {
  console.error(`Conformance evidence FAILED: no Playwright e2e-test-results.json reports found in ${e2eDir}.`);
  process.exit(2);
}

function loadTransportScopes(file) {
  if (!fs.existsSync(file)) {
    console.error(`Conformance evidence FAILED: transport scope file ${path.relative(root, file)} not found.`);
    process.exit(2);
  }

  let document;
  try {
    document = JSON.parse(fs.readFileSync(file, 'utf8'));
  } catch (error) {
    console.error(`Conformance evidence FAILED: transport scope file is not valid JSON (${error.message}).`);
    process.exit(2);
  }

  const knownTransports = new Set(['spring-mvc', 'quarkus-rest', 'quarkus-reactive']);
  if (document.schema_version !== 1 || !Array.isArray(document.groups)) {
    console.error('Conformance evidence FAILED: transport scope file must declare schema_version 1 and a groups array.');
    process.exit(2);
  }

  const scopes = new Map();
  for (const group of document.groups) {
    const transports = group.transports ?? ['quarkus-rest', 'quarkus-reactive'];
    if (!Array.isArray(transports) || transports.length === 0
        || transports.some((transport) => !knownTransports.has(transport))) {
      console.error(`Conformance evidence FAILED: invalid transports in scope group "${group.reason ?? 'unknown'}".`);
      process.exit(2);
    }
    if (!Array.isArray(group.classes)) {
      console.error(`Conformance evidence FAILED: scope group "${group.reason ?? 'unknown'}" has no classes array.`);
      process.exit(2);
    }
    for (const className of group.classes) {
      if (typeof className !== 'string' || !className.includes('.')) {
        console.error(`Conformance evidence FAILED: invalid scoped test class "${className}".`);
        process.exit(2);
      }
      if (scopes.has(className)) {
        console.error(`Conformance evidence FAILED: duplicate scoped test class "${className}".`);
        process.exit(2);
      }
      scopes.set(className, transports);
    }
  }
  return scopes;
}

const transportScopes = loadTransportScopes(path.resolve(root, scopesFile));

function transportsForJavaClass(className) {
  const scoped = transportScopes.get(className);
  if (scoped) return scoped;
  const value = className.toLowerCase();
  if (value.includes('.spring.')) return ['spring-mvc'];
  if (value.includes('.quarkus.')) {
    if (value.includes('.reactive.') || /(reactive|vertx|route)/.test(value)) {
      return ['quarkus-reactive'];
    }
    return ['quarkus-rest'];
  }
  if (value.includes('.inertia.core.') || value.includes('.inertia.tck.')) {
    const tail = className.split('.').pop()?.toLowerCase() ?? '';
    if (tail.startsWith('tckspring')) return ['spring-mvc'];
    if (tail.startsWith('tckquarkus')) return ['quarkus-rest'];
    if (tail.startsWith('tckreactive')) return ['quarkus-reactive'];
    return ['spring-mvc', 'quarkus-rest', 'quarkus-reactive'];
  }
  return [];
}

function aggregate(items) {
  if (items.length === 0) return 'not_run';
  if (items.some((item) => item.status === 'failed')) return 'failed';
  if (items.some((item) => item.status === 'skipped')) return 'skipped';
  return 'passed';
}

const javaByClass = new Map();
for (const report of javaReports) {
  const simple = report.className.split('.').pop();
  if (!simple) continue;
  if (!javaByClass.has(simple)) javaByClass.set(simple, []);
  javaByClass.get(simple).push(report);
}

function requiredProtocolRoots() {
  return readProtocolSpecs(root).filter((entry) =>
    entry.status !== 'NOT_APPLICABLE' && entry.status !== 'NO_APLICA');
}

function buildProtocol() {
  const requirements = requiredProtocolRoots().map((entry) => {
    const refs = splitTestRefs(entry.test_ref);
    const transports = splitTransportList(entry.transports);
    const transportStatus = {};

    for (const transport of transports) {
      const evidence = [];
      for (const ref of refs) {
        for (const report of javaByClass.get(ref) ?? []) {
          if (transportsForJavaClass(report.className).includes(transport)) {
            evidence.push({
              ref,
              test: report.name,
              className: report.className,
              status: report.status,
              source: report.source,
            });
          }
        }
      }
      transportStatus[transport] = aggregate(evidence);
    }

    return {
      kind: 'protocol',
      id: entry.id,
      section: entry.section,
      description: entry.description,
      status: Object.values(transportStatus).includes('failed') ? 'failed'
        : Object.values(transportStatus).includes('skipped') ? 'skipped'
          : Object.values(transportStatus).includes('not_run') ? 'not_run'
            : 'passed',
      transports: transportStatus,
      testRefs: refs,
    };
  });

  return requirements;
}

function artifactKey(report) {
  const relative = path.relative(process.cwd(), report.sourcePath ?? report.source).replace(/\\/g, '/');
  const segments = relative.split('/').filter(Boolean);
  for (let i = segments.length - 1; i >= 0; i -= 1) {
    let candidate = segments[i].replace(/-evidence\/$/, '').replace(/\/$/, '');
    if (candidate.endsWith('-evidence')) candidate = candidate.slice(0, -'-evidence'.length);
    if (cellMapping.cells?.[candidate]) return candidate;
    if (candidate.startsWith('ssr-e2e-') && cellMapping.cells?.[candidate]) return candidate;
    if (candidate.startsWith('e2e-')) {
      const stripped = candidate.slice('e2e-'.length);
      if (cellMapping.cells?.[stripped]) return stripped;
    }
  }
  return null;
}

// Which cells a single report is evidence for.
//
// A producer entry is either a cell list (one run, credited to all of them) or
// a per-report-file map. The map form exists because several legs run the same
// spec twice and upload both reports into ONE artifact:
//
//   matrix-quarkus-pingcrm-react : /e2e-probe (JAX-RS) + /e2e-probe-rx (Reactive)
//   ssr-e2e-*-quarkus            : default path + the /ssr-rx Reactive twin
//
// Crediting both files to both cells conflated the two transports and let a
// documented "not applicable on this base" skip in the REST run poison the
// reactive cell too (run 126: react/quarkus-reactive came out `skipped` while
// its own reactive run was 16/16 green). A report only ever stands for the
// transport whose route it actually drove.
function cellsForReport(report) {
  const key = artifactKey(report);
  if (!key) return [];
  const entry = cellMapping.cells?.[key];
  if (!entry) return [];
  if (Array.isArray(entry)) return entry;

  const file = path.basename(String(report.sourcePath ?? report.source ?? '')).toLowerCase();
  return entry[file] ?? [];
}

function reportMatchesScenario(report, scenario) {
  const title = `${report.title ?? ''} ${report.id ?? ''} ${report.file ?? ''}`.toLowerCase();
  if (title.includes(String(scenario.id).toLowerCase())) return true;

  const declaredSpecs = String(scenario.spec ?? '')
    .toLowerCase()
    .split(/\s+/)
    .map((token) => token.replace(/[+()[\],]/g, ''))
    .filter((token) => token.endsWith('.ts'))
    .map((token) => path.basename(token));

  if (declaredSpecs.length === 0) return false;

  const reportFile = path.basename(String(report.file ?? '')).toLowerCase();
  return declaredSpecs.includes(reportFile);
}

// The `na_tests` declarations (tests a shared spec marks NOT APPLICABLE on a
// transport) are parsed and applied by scripts/lib/compliance.mjs. See that
// module for the contract and the fail-closed rule: only `skipped` is ever
// excused, and every removal is recorded in the manifest as `excludedNa`.

function reportCellStatus(reports) {
  if (reports.length === 0) return 'not_run';
  if (reports.some((report) => report.status === 'failed')) return 'failed';
  if (reports.some((report) => report.status === 'skipped')) return 'skipped';
  return 'passed';
}

function buildE2e() {
  const scenarios = readE2eSpecs(root).map((scenario) => {
    const cells = splitTransportList(scenario.cells).map(normalizeCell);
    const naTests = parseNaTests(scenario.na_tests);
    const cellStatus = {};

    for (const cell of cells) {
      const transport = cell.split('/')[1];
      const naForCell = naTests.filter((entry) => entry.transports.includes(transport));
      const excluded = [];

      const matches = e2eReports.filter((report) => {
        const key = artifactKey(report);
        if (!key) return false;
        const cellsForKey = cellsForReport(report);
        if (!cellsForKey.includes(cell)) return false;
        if (!reportMatchesScenario(report, scenario)) return false;
        if (reportIsNotApplicable(report, transport, naForCell)) {
          excluded.push(`${report.title ?? 'unknown'} [${path.basename(String(report.file ?? ''))}]`);
          return false;
        }
        return true;
      });

      cellStatus[cell] = {
        status: reportCellStatus(matches),
        reporters: [...new Set(matches.map((report) => report.source))].sort(),
        excludedNa: [...new Set(excluded)].sort(),
      };
    }

    return {
      kind: 'e2e',
      id: scenario.id,
      description: scenario.description,
      cells: cellStatus,
    };
  });

  return scenarios;
}

const protocolRequirements = buildProtocol();
const e2eScenarios = buildE2e();

const protocolPass = protocolRequirements.filter((item) => item.status === 'passed').length;
const e2ePass = e2eScenarios.filter((scenario) =>
  Object.values(scenario.cells).every((cell) => cell.status === 'passed')).length;

const manifest = {
  schema_version: 1,
  generated_at: new Date().toISOString(),
  source_sha: sourceSha,
  workflow: {
    name: workflowName || null,
    run_id: runId,
    run_attempt: runAttempt,
    job: jobName || null,
  },
  inputs: {
    java_reports: [...new Set(javaReports.map((report) => report.source))].sort(),
    e2e_reports: [...new Set(e2eReports.map((report) => report.source))].sort(),
  },
  counts: {
    protocol: {
      pass: protocolPass,
      total: protocolRequirements.length,
    },
    e2e: {
      pass: e2ePass,
      total: e2eScenarios.length,
    },
  },
  protocol: protocolRequirements,
  e2e: e2eScenarios,
};

const outPath = path.resolve(root, outputFile);
fs.mkdirSync(path.dirname(outPath), { recursive: true });
fs.writeFileSync(outPath, `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');

reportDiagnostics();

console.log(
  `Conformance evidence generated: ${path.relative(root, outPath)} `
  + `(C100 ${protocolPass}/${protocolRequirements.length}, `
  + `scenarios with all required E2E cells green ${e2ePass}/${e2eScenarios.length}).`,
);