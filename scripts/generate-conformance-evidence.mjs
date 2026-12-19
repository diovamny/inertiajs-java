// Builds target/conformance-evidence.json from real CI report artifacts.
//
// This script never invents evidence: it consumes downloaded Surefire/Failsafe
// XML and Playwright JSON reports, matches them against the versioned specs,
// and records PASS/FAILED/SKIPPED/NOT_RUN/NOT_APPLICABLE per Java obligation
// and per E2E cell.
//
// E02: a simple Java class name is a lookup hint, never a sufficient criterion.
// Every obligation is keyed by module + fully-qualified class + method +
// parametrized variant + transport. Core (inertia-core) tests are recorded
// separately and do not, by themselves, credit an HTTP visit. Browser credit
// requires an explicit assertion link carrying scenario/case/client/transport/
// route/version; a shared spec filename only locates the test. Every report
// carries SHA, run, attempt, environment and artifact provenance, and reports
// from a different commit are rejected.
//
// Usage:
//   node scripts/generate-conformance-evidence.mjs \
//     --junit-dir artifacts/java --e2e-dir artifacts/e2e \
//     --output target/conformance-evidence.json \
//     --contract specs/conformance-evidence-contract.json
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

const STATUSES = ['passed', 'failed', 'skipped', 'not_run', 'not_applicable'];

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
const contractFile = args.contract ?? process.env.CONFORMANCE_EVIDENCE_CONTRACT ?? '';
const outputFile = args.output ?? process.env.CONFORMANCE_EVIDENCE_PATH ?? 'target/conformance-evidence.json';
const cellMapping = JSON.parse(fs.readFileSync(path.resolve(root, cellsFile), 'utf8'));

const sourceSha = args.sha ?? process.env.GITHUB_SHA ?? '';
const runId = args['run-id'] ?? process.env.GITHUB_RUN_ID ?? '';
const runAttempt = args['run-attempt'] ?? process.env.GITHUB_RUN_ATTEMPT ?? '';
const workflowName = args.workflow ?? process.env.GITHUB_WORKFLOW ?? '';
const jobName = args.job ?? process.env.GITHUB_JOB ?? '';
const environment = args.environment ?? process.env.CONFORMANCE_ENVIRONMENT
  ?? process.env.GITHUB_ENVIRONMENT ?? 'local';
const clientVersion = args['client-version'] ?? process.env.CONFORMANCE_CLIENT_VERSION ?? '';

if (!sourceSha || !runId || !runAttempt) {
  console.error('Conformance evidence FAILED: --sha, --run-id and --run-attempt are required (fails closed).');
  process.exit(2);
}

// The evidence contract is OPTIONAL for backwards compatibility, but every
// new mandatory field it provides is validated fail-closed by the checker.
// See docs/COMPATIBILITY_POLICY.md section 3.
function loadContract(file) {
  const empty = {
    environment, client_version: clientVersion, provenance: {}, browser: {},
    obligations: {}, exemptions: {}, transport_overrides: {},
  };
  if (!file) return empty;
  const resolved = path.resolve(root, file);
  if (!fs.existsSync(resolved)) {
    console.error(`Conformance evidence FAILED: contract file ${path.relative(root, resolved)} not found.`);
    process.exit(2);
  }
  let document;
  try {
    document = JSON.parse(fs.readFileSync(resolved, 'utf8'));
  } catch (error) {
    console.error(`Conformance evidence FAILED: contract file is not valid JSON (${error.message}).`);
    process.exit(2);
  }
  if (document.schema_version && document.schema_version !== 1) {
    console.error('Conformance evidence FAILED: unsupported evidence contract schema_version.');
    process.exit(2);
  }
  return {
    environment: document.environment ?? environment,
    client_version: document.client_version ?? clientVersion,
    provenance: document.provenance ?? {},
    browser: document.browser ?? {},
    obligations: document.obligations ?? {},
    exemptions: document.exemptions ?? {},
    transport_overrides: document.transport_overrides ?? {},
  };
}

const contract = loadContract(contractFile);
const validationErrors = [];
function fail(code, message, extra = {}) {
  validationErrors.push({ code, message, ...extra });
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
      .reduce((cellTotal, cell) => cellTotal + cell.exemptions.length, 0),
    0,
  );
  if (naApplied > 0) {
    console.log(`  na_tests exemptions applied: ${naApplied} skipped report(s), `
      + 'recorded per cell as exemptions with scenario/transport justification');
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

// E02: transport may be overridden only by an explicit evidence contract.
// This is how a REST/Reactive swap is made observable (and rejected).
function transportsForReport(report) {
  const override = contract.transport_overrides[String(report.className)];
  if (override) return splitTransportList(override);
  return transportsForJavaClass(String(report.className));
}

function simpleName(className) {
  return String(className ?? '').split('.').pop() ?? '';
}

function moduleFor(className, report) {
  const name = String(className ?? '');
  if (name.includes('.inertia.core.')) return 'inertia-core';
  if (name.includes('.inertia.tck.')) return 'inertia-tck';
  if (name.includes('.spring.')) return 'spring-inertia';
  if (name.includes('.quarkus.')) return 'quarkus-inertia';
  const source = String(report?.sourcePath ?? '').replace(/\\/g, '/');
  for (const module of ['inertia-core', 'inertia-tck', 'spring-inertia', 'quarkus-inertia']) {
    if (source.includes(`/${module}/`)) return module;
  }
  return 'unknown';
}

function isCoreReport(report) {
  return moduleFor(report.className, report) === 'inertia-core';
}

// JUnit writes the parametrized variant into the testcase name, e.g.
// `resolves[case-2]` -> method `resolves`, variant `case-2`.
function splitMethodVariant(name) {
  const text = String(name ?? '');
  const match = text.match(/^(.*)\[([^\]]+)\]$/);
  if (!match) return { method: text, variant: null };
  return { method: match[1], variant: match[2] };
}

function aggregate(items) {
  if (items.length === 0) return 'not_run';
  if (!items.every((item) => STATUSES.includes(item.status))) return 'not_run';
  if (items.some((item) => item.status === 'failed')) return 'failed';
  if (items.some((item) => item.status === 'skipped')) return 'skipped';
  if (items.every((item) => item.status === 'not_applicable')) return 'not_applicable';
  if (items.some((item) => item.status === 'not_run')) return 'not_run';
  return 'passed';
}

function provenanceFor(report) {
  const artifact = path.relative(root, report.sourcePath ?? report.source).replace(/\\/g, '/');
  const override = contract.provenance[artifact] ?? contract.provenance[String(report.source)] ?? {};
  const sha = String(override.sha ?? sourceSha);
  const run = String(override.run_id ?? runId);
  const attempt = String(override.run_attempt ?? runAttempt);
  const env = String(override.environment ?? contract.environment);
  const record = {
    artifact,
    sha,
    run_id: run,
    run_attempt: attempt,
    environment: env,
    reuse: null,
  };
  if (run !== runId || attempt !== runAttempt) {
    record.reuse = {
      from_run_id: run,
      from_run_attempt: attempt,
      accepted_by: override.reuse?.accepted_by ?? null,
      rule: override.reuse?.rule ?? null,
    };
    if (!record.reuse.accepted_by || !record.reuse.rule) {
      fail('REUSE_WITHOUT_ACCEPTANCE_RULE',
        `artifact ${artifact} reuses another attempt of the same SHA without an acceptance rule`,
        { artifact });
    }
  }
  if (sha !== sourceSha) {
    fail('MIXED_COMMIT_ARTIFACT',
      `artifact ${artifact} belongs to SHA ${sha}, not manifest SHA ${sourceSha}`,
      { artifact, sha });
  }
  return record;
}

const provenanceByReport = new Map();
for (const report of javaReports) provenanceByReport.set(report, provenanceFor(report));
for (const report of e2eReports) provenanceByReport.set(report, provenanceFor(report));

// E02: key by fully-qualified class, not by simple name. The simple name is
// only used to resolve a spec `test_ref` to candidate FQCNs.
const javaBySimple = new Map();
for (const report of javaReports) {
  const key = simpleName(report.className);
  if (!key) continue;
  if (!javaBySimple.has(key)) javaBySimple.set(key, []);
  javaBySimple.get(key).push(report);
}

function requiredMethodsFor(requirementId, ref) {
  const entry = contract.obligations?.[requirementId]?.required_methods?.[ref];
  if (!entry) return [];
  return Array.isArray(entry) ? entry.map(String) : [String(entry)];
}

function alternativesFor(requirementId) {
  const groups = contract.obligations?.[requirementId]?.alternatives ?? [];
  return groups.map((group) => (Array.isArray(group) ? group.map(String) : [String(group)]));
}

function exemptionsFor(requirementId) {
  return contract.obligations?.[requirementId]?.exemptions ?? [];
}

function makeObligation(report, requirementId, ref, transport, isCore) {
  const { method, variant } = splitMethodVariant(report.name);
  const record = {
    id: requirementId,
    ref,
    module: moduleFor(report.className, report),
    className: String(report.className),
    method,
    variant,
    transport,
    isCore,
    httpVisit: !isCore,
    status: STATUSES.includes(report.status) ? report.status : 'not_run',
    source: String(report.source),
    provenance: provenanceByReport.get(report) ?? provenanceFor(report),
  };
  if (!record.method) {
    fail('MISSING_METHOD', `${requirementId}/${ref}: report has no test method`, { id: requirementId, ref });
    record.status = 'not_run';
  }
  return record;
}

function obligationsForRef(requirementId, ref, transport, isCore, enforceMethods = true) {
  const reports = (javaBySimple.get(ref) ?? []).filter((report) => isCoreReport(report) === isCore);
  const eligible = reports.filter((report) => (
    isCore || transportsForReport(report).includes(transport)
  ));

  // Two different FQCNs with the same simple name serving the SAME transport
  // cannot be disambiguated by the spec's test_ref. Fail closed instead of
  // silently merging them (the old simple-name grouping conflated them).
  const byFqcn = new Map();
  for (const report of eligible) {
    const key = String(report.className);
    if (!byFqcn.has(key)) byFqcn.set(key, []);
    byFqcn.get(key).push(report);
  }
  if (byFqcn.size > 1) {
    fail('DUPLICATE_CLASS_NAME',
      `${requirementId}/${ref}/${transport}: ambiguous simple class name across ${[...byFqcn.keys()].join(', ')}`,
      { id: requirementId, ref, transport, fqcn: [...byFqcn.keys()] });
    return [{ id: requirementId, ref, transport, isCore, status: 'not_run',
      module: 'unknown', className: '', method: '', variant: null, httpVisit: !isCore,
      source: '', provenance: null, ambiguous: [...byFqcn.keys()] }];
  }

  const required = requiredMethodsFor(requirementId, ref);
  // The same Surefire report is uploaded by several CI jobs (unit+quality,
  // clean-checkout, demo builds). A method tested once must be recorded once;
  // keep every origin in `artifacts` and prefer a non-passing verdict so a
  // conflicting artifact can never be hidden by a passing copy.
  const obligations = [];
  const byKey = new Map();
  for (const report of eligible) {
    const item = makeObligation(report, requirementId, ref, transport, isCore);
    const key = `${item.className}/${item.transport}/${item.method}/${item.variant}`;
    const previous = byKey.get(key);
    if (!previous) {
      byKey.set(key, item);
      obligations.push(item);
      continue;
    }
    const sources = [...(previous.artifacts ?? [previous.source]), ...(item.artifacts ?? [item.source])];
    if (previous.status === 'passed' && item.status !== 'passed') {
      Object.assign(previous, item, { artifacts: [...new Set(sources)] });
    } else {
      previous.artifacts = [...new Set(sources)];
    }
  }
  if (enforceMethods && required.length > 0) {
    const present = new Set(obligations.map((item) => item.method));
    const missing = required.filter((method) => !present.has(method));
    if (missing.length > 0) {
      fail('MISSING_REQUIRED_METHOD',
        `${requirementId}/${ref}/${transport}: mandatory method(s) absent: ${missing.join(', ')}`,
        { id: requirementId, ref, transport, missing });
      return obligations.map((item) => ({ ...item, status: 'not_run', missingMethods: missing }));
    }
  }
  return obligations;
}

function requiredProtocolRoots() {
  return readProtocolSpecs(root).filter((entry) =>
    entry.status !== 'NOT_APPLICABLE' && entry.status !== 'NO_APLICA');
}

function buildProtocol() {
  return requiredProtocolRoots().map((entry) => {
    const refs = splitTestRefs(entry.test_ref);
    const transports = splitTransportList(entry.transports);
    const alternatives = alternativesFor(entry.id);
    const alternativeRefs = new Set(alternatives.flat());
    const mandatoryRefs = refs.filter((ref) => !alternativeRefs.has(ref));
    const exemptionList = exemptionsFor(entry.id);
    const refTransports = contract.obligations?.[entry.id]?.ref_transports ?? {};
    const obligations = [];
    const coreObligations = [];
    const missingRefs = [];

    for (const ref of refs) {
      const pinned = refTransports[ref];
      if (pinned && pinned !== 'core' && !transports.includes(pinned)) {
        fail('INVALID_PINNED_TRANSPORT',
          `${entry.id}/${ref}: declared transport ${pinned} is not in the requirement transports`,
          { id: entry.id, ref, transport: pinned });
      }
      const coreItems = obligationsForRef(entry.id, ref, 'core', true, pinned === 'core');
      coreObligations.push(...coreItems);
      for (const transport of transports) {
        // An explicitly pinned reference only ever credits its own transport.
        // A REST/Reactive swap therefore leaves the pinned transport empty and
        // is rejected instead of being silently traded for another class.
        if (pinned === 'core' || (pinned && pinned !== transport)) continue;
        const exemption = exemptionList.find((item) => item.transport === transport);
        if (exemption) {
          obligations.push({
            id: entry.id, ref, transport, module: 'contract', className: '', method: '',
            variant: null, isCore: false, httpVisit: false, status: 'not_applicable',
            source: 'contract', provenance: null,
            justification: String(exemption.justification ?? ''),
          });
          if (!exemption.justification) {
            fail('UNJUSTIFIED_EXEMPTION',
              `${entry.id}/${transport}: exemption has no justification`, { id: entry.id, transport });
          }
          continue;
        }
        obligations.push(...obligationsForRef(entry.id, ref, transport, false));
      }
      if (pinned && pinned !== 'core'
          && !obligations.some((item) => item.ref === ref && item.status !== 'not_applicable')) {
        fail('REF_TRANSPORT_MISMATCH',
          `${entry.id}/${ref}: no ${pinned} obligation credits the pinned transport`,
          { id: entry.id, ref, transport: pinned });
      }
    }

    for (const ref of mandatoryRefs) {
      const served = [...obligations, ...coreObligations].some((item) => item.ref === ref);
      if (!served) {
        missingRefs.push(ref);
        fail('MISSING_REQUIRED_REF',
          `${entry.id}: mandatory reference ${ref} has no report`, { id: entry.id, ref });
      }
    }
    for (const group of alternatives) {
      const satisfied = group.some((ref) => [...obligations, ...coreObligations]
        .some((item) => item.ref === ref && item.status === 'passed'));
      if (!satisfied) {
        fail('UNSATISFIED_ALTERNATIVES',
          `${entry.id}: no equivalent alternative passed in [${group.join(', ')}]`,
          { id: entry.id, alternatives: group });
      }
    }

    const transportStatus = {};
    for (const transport of transports) {
      transportStatus[transport] = aggregate(obligations.filter((item) => item.transport === transport));
    }
    const coreStatus = aggregate(coreObligations);
    const overall = aggregate([
      ...Object.values(transportStatus).map((status) => ({ status })),
      ...(coreObligations.length > 0 ? [{ status: coreStatus }] : []),
    ]);

    return {
      kind: 'protocol',
      id: entry.id,
      section: entry.section,
      description: entry.description,
      status: overall,
      transports: transportStatus,
      core: { status: coreStatus, obligations: coreObligations },
      obligations,
      testRefs: refs,
      mandatoryRefs,
      alternatives,
      missingRefs,
    };
  });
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

// Which cells a single report is evidence for. See the artifact map in
// specs/e2e-cells.json: a report only ever stands for the transport whose
// route it actually drove.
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

function reportCellStatus(reports) {
  if (reports.length === 0) return 'not_run';
  if (reports.some((report) => report.status === 'failed')) return 'failed';
  if (reports.some((report) => report.status === 'skipped')) return 'skipped';
  return 'passed';
}

function browserAssertion(report, scenario, cell) {
  const caseId = String(report.id ?? '') || String(report.title ?? '');
  const linked = contract.browser[caseId] ?? contract.browser[String(report.title ?? '')] ?? {};
  const client = linked.client ?? cell.split('/')[0];
  const transport = linked.transport ?? cell.split('/')[1];
  const assertion = {
    scenario: String(linked.scenario ?? scenario.id),
    case: String(linked.case ?? caseId),
    client: String(client),
    transport: String(transport),
    route: linked.route ?? report.route ?? null,
    version: linked.version ?? report.version ?? (contract.client_version || null),
    assertion: String(linked.assertion ?? report.title ?? ''),
    // client/transport are derived from specs/e2e-cells.json (which CI job
    // produced the report) rather than restated per cell in the contract: the
    // same test title is emitted by several demos. They are still explicit,
    // versioned fields of the assertion below; the contract supplies the
    // scenario, case, route, version and assertion text that a filename alone
    // cannot prove.
    linked: Boolean(linked.scenario && linked.case && client && transport
      && linked.route && linked.version && linked.assertion),
    status: STATUSES.includes(report.status) ? report.status : 'not_run',
    file: String(report.file ?? ''),
    source: String(report.source),
    provenance: provenanceByReport.get(report) ?? provenanceFor(report),
  };
  return assertion;
}

function buildE2e() {
  return readE2eSpecs(root).map((scenario) => {
    const cells = splitTransportList(scenario.cells).map(normalizeCell);
    const naTests = parseNaTests(scenario.na_tests);
    const cellStatus = {};

    // A scenario explicitly marked as deferred is a planned row, not an
    // executed browser contract: it produces no report and must NOT credit a
    // cell. Record the documented justification once per transport so the
    // manifest distinguishes "deferred" from a missing/failed report.
    if (scenario.evidence_deferred) {
      for (const cell of cells) {
        const transport = cell.split('/')[1];
        cellStatus[cell] = {
          status: 'not_applicable',
          reporters: [],
          assertions: [],
          exemptions: [{
            scenario: scenario.id,
            transport,
            spec: String(scenario.spec ?? ''),
            title: scenario.id,
            justification: String(scenario.evidence_deferred),
          }],
        };
      }
      return { kind: 'e2e', id: scenario.id, description: scenario.description, cells: cellStatus };
    }

    for (const cell of cells) {
      const transport = cell.split('/')[1];
      const naForCell = naTests.filter((entry) => entry.transports.includes(transport));
      const exemptions = [];
      const reports = [];

      for (const report of e2eReports) {
        const key = artifactKey(report);
        if (!key) continue;
        if (!cellsForReport(report).includes(cell)) continue;
        if (!reportMatchesScenario(report, scenario)) continue;
        if (reportIsNotApplicable(report, transport, naForCell)) {
          const spec = path.basename(String(report.file ?? ''));
          const title = String(report.title ?? 'unknown');
          const keyForExemption = `${scenario.id}|${transport}|${spec}|${title}`;
          const justification = contract.exemptions[keyForExemption]
            ?? `${scenario.description ?? scenario.id} (${title}) on ${transport}`;
          exemptions.push({
            scenario: scenario.id,
            transport,
            spec,
            title,
            justification: String(justification),
          });
          continue;
        }
        reports.push(report);
      }

      // Only explicitly linked assertions credit a cell. The shared filename
      // only located the test (reportMatchesScenario above).
      const assertions = reports.map((report) => browserAssertion(report, scenario, cell));
      const credited = assertions.filter((assertion) => assertion.linked && assertion.status === 'passed');
      const raw = reportCellStatus(reports);
      const status = exemptions.length > 0 && assertions.length === 0 ? 'not_applicable' : raw;
      if (status === 'passed' && credited.length === 0) {
        fail('MISSING_BROWSER_LINK',
          `${scenario.id}/${cell}: passed report has no linked assertion with scenario/case/client/transport/route/version`,
          { id: scenario.id, cell });
      }
      if (status === 'not_run') {
        fail('BROWSER_NOT_RUN', `${scenario.id}/${cell}: no Playwright report credited this cell`,
          { id: scenario.id, cell });
      }

      cellStatus[cell] = {
        status,
        reporters: [...new Set(reports.map((report) => report.source))].sort(),
        assertions,
        exemptions,
      };
    }

    return {
      kind: 'e2e',
      id: scenario.id,
      description: scenario.description,
      cells: cellStatus,
    };
  });
}

const protocolRequirements = buildProtocol();
const e2eScenarios = buildE2e();

const protocolPass = protocolRequirements.filter((item) => item.status === 'passed').length;
const e2ePass = e2eScenarios.filter((scenario) =>
  Object.values(scenario.cells).every((cell) => cell.status === 'passed')).length;

const allReports = [...javaReports, ...e2eReports];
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
    contract: contractFile ? path.relative(root, path.resolve(root, contractFile)) : null,
  },
  provenance: {
    source_sha: sourceSha,
    run_id: runId,
    run_attempt: runAttempt,
    environment: contract.environment,
    client_version: contract.client_version || null,
    reports: allReports.map((report) => provenanceByReport.get(report) ?? provenanceFor(report)),
  },
  validation: validationErrors,
  counts: {
    protocol: { pass: protocolPass, total: protocolRequirements.length },
    e2e: { pass: e2ePass, total: e2eScenarios.length },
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
  + `scenarios with all required E2E cells green ${e2ePass}/${e2eScenarios.length}, `
  + `validation errors ${validationErrors.length}).`,
);

if (validationErrors.length > 0) {
  console.error(`Conformance evidence FAILED: ${validationErrors.length} validation error(s); see manifest.validation.`);
  for (const error of validationErrors.slice(0, 20)) console.error(` - ${error.code}: ${error.message}`);
  process.exit(1);
}
