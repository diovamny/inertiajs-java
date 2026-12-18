// Fails closed unless every Java obligation and every E2E cell is represented
// in the generated evidence manifest with a traceable, PASS verdict.
//
// Usage:
//   node scripts/check-conformance-evidence.mjs target/conformance-evidence.json
//   npm run verify:conformance-evidence
//
// CI additionally sets CONFORMANCE_EXPECTED_SHA to prevent reusing a manifest
// built for another commit.
//
// E02 gate (all fail-closed):
//   * obligations are keyed by module + FQCN + method + variant + transport;
//   * core tests are identified and cannot stand in for an HTTP visit;
//   * every mandatory test_ref/alternative and every browser assertion field
//     (scenario, case, client, transport, route, version) must be present;
//   * passed / failed / skipped / not_run / not_applicable are distinct, and a
//     not_applicable verdict needs a justification naming scenario+transport;
//   * every report carries SHA, run, attempt, environment and artifact; an
//     artifact from another commit is rejected, and cross-attempt reuse needs
//     provenance plus an explicit acceptance rule.

import fs from 'node:fs';
import path from 'node:path';

import {
  normalizeCell,
  readE2eSpecs,
  readProtocolSpecs,
  splitTestRefs,
  splitTransportList,
} from './lib/compliance.mjs';

const STATUSES = new Set(['passed', 'failed', 'skipped', 'not_run', 'not_applicable']);

const file = process.argv[2] ?? process.env.CONFORMANCE_EVIDENCE_PATH ?? 'target/conformance-evidence.json';
const manifestPath = path.resolve(process.cwd(), file);

if (!fs.existsSync(manifestPath)) {
  console.error(`Conformance evidence FAILED: ${file} not found. Run scripts/generate-conformance-evidence.mjs first.`);
  process.exit(2);
}

let manifest;
try {
  manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
} catch (error) {
  console.error(`Conformance evidence FAILED: ${file} is not valid JSON (${error.message}).`);
  process.exit(2);
}

const problems = [];
const problem = (where, message) => problems.push(`${where}: ${message}`);

if (manifest.schema_version !== 1) {
  problem('manifest', `unsupported schema_version: ${manifest.schema_version}`);
}
if (!manifest.source_sha || !manifest.workflow?.run_id || !manifest.workflow?.run_attempt) {
  problem('manifest', 'missing source SHA, workflow run id or run attempt');
}

const expectedSha = process.env.CONFORMANCE_EXPECTED_SHA;
if (expectedSha && manifest.source_sha !== expectedSha) {
  problem('manifest', `SHA ${manifest.source_sha} does not match expected ${expectedSha}`);
}

// Generator-level structural errors are reproduced here so a tampered manifest
// that drops `validation` cannot pass the gate.
const validation = manifest.validation;
if (!Array.isArray(validation)) {
  problem('manifest', 'missing validation array (generator validation is mandatory)');
} else {
  for (const error of validation) {
    problem('validation', `${error.code ?? 'ERROR'} ${error.message ?? ''}`.trim());
  }
}

// Provenance: every report is tied to the manifest's commit, run, attempt,
// environment and artifact. Cross-attempt reuse needs an acceptance rule.
const provenance = manifest.provenance;
if (!provenance || typeof provenance !== 'object') {
  problem('manifest', 'missing provenance section');
} else {
  if (provenance.source_sha !== manifest.source_sha) {
    problem('provenance', `source_sha ${provenance.source_sha} differs from manifest SHA ${manifest.source_sha}`);
  }
  if (!provenance.environment) problem('provenance', 'missing environment');
  if (!Array.isArray(provenance.reports) || provenance.reports.length === 0) {
    problem('provenance', 'missing report provenance records');
  } else {
    for (const record of provenance.reports) {
      const where = `provenance/${record?.artifact ?? '<unknown>'}`;
      for (const field of ['artifact', 'sha', 'run_id', 'run_attempt', 'environment']) {
        if (!record[field] || typeof record[field] !== 'string') problem(where, `missing ${field}`);
      }
      if (record.sha && record.sha !== manifest.source_sha) {
        problem(where, `artifact belongs to commit ${record.sha}, manifest is ${manifest.source_sha}`);
      }
      if (record.reuse) {
        if (!record.reuse.from_run_id || !record.reuse.from_run_attempt) {
          problem(where, 'reuse record is missing source run/attempt');
        }
        if (!record.reuse.accepted_by || !record.reuse.rule) {
          problem(where, 'reuse from another attempt has no acceptance rule');
        }
      }
    }
  }
}

function checkProvenanceRef(where, record) {
  if (!record || typeof record !== 'object') {
    problem(where, 'missing obligation provenance');
    return;
  }
  for (const field of ['artifact', 'sha', 'run_id', 'run_attempt', 'environment']) {
    if (!record[field] || typeof record[field] !== 'string') problem(where, `provenance missing ${field}`);
  }
  if (record.sha && record.sha !== manifest.source_sha) {
    problem(where, `provenance SHA ${record.sha} differs from manifest SHA ${manifest.source_sha}`);
  }
}

const expectedProtocol = new Map(
  readProtocolSpecs(process.cwd())
    .filter((entry) => entry.status !== 'NOT_APPLICABLE' && entry.status !== 'NO_APLICA')
    .map((entry) => [entry.id, entry]),
);

const protocol = Array.isArray(manifest.protocol) ? manifest.protocol : [];
const seenProtocol = new Set();

for (const requirement of protocol) {
  const id = requirement.id ?? '<unknown>';
  seenProtocol.add(id);
  if (!expectedProtocol.has(id)) {
    problem(`protocol/${id}`, 'requirement is not in specs/inertia-v3-compliance.yaml');
    continue;
  }
  const expected = expectedProtocol.get(id);
  if (requirement.status !== 'passed') problem(`protocol/${id}`, `status ${requirement.status}`);

  const expectedRefs = splitTestRefs(expected.test_ref);
  const expectedTransports = splitTransportList(expected.transports);
  const actualRefs = Array.isArray(requirement.testRefs) ? requirement.testRefs : [];
  for (const ref of expectedRefs) {
    if (!actualRefs.includes(ref)) problem(`protocol/${id}`, `test_ref ${ref} missing from evidence`);
  }

  const alternatives = Array.isArray(requirement.alternatives) ? requirement.alternatives : [];
  const alternativeRefs = new Set(alternatives.flat());
  const mandatoryRefs = Array.isArray(requirement.mandatoryRefs)
    ? requirement.mandatoryRefs
    : expectedRefs.filter((ref) => !alternativeRefs.has(ref));
  for (const ref of expectedRefs.filter((item) => !alternativeRefs.has(item))) {
    if (!mandatoryRefs.includes(ref)) problem(`protocol/${id}`, `mandatory reference ${ref} not declared`);
  }

  const obligations = Array.isArray(requirement.obligations) ? requirement.obligations : [];
  const coreObligations = Array.isArray(requirement.core?.obligations)
    ? requirement.core.obligations : [];
  const allObligations = [...obligations, ...coreObligations];
  if (allObligations.length === 0) problem(`protocol/${id}`, 'no Java obligations recorded');

  for (const [index, obligation] of allObligations.entries()) {
    const where = `protocol/${id}/obligation[${index}]`;
    for (const field of ['module', 'className', 'method', 'transport']) {
      if (!obligation[field] || typeof obligation[field] !== 'string') problem(where, `missing ${field}`);
    }
    if (!('variant' in obligation)) problem(where, 'variant field not present (parametrized variant must be explicit)');
    if (!STATUSES.has(obligation.status)) problem(where, `invalid status ${obligation.status}`);
    if (obligation.ambiguous) problem(where, `duplicate class name is ambiguous: ${obligation.ambiguous.join(', ')}`);
    if (typeof obligation.httpVisit !== 'boolean') problem(where, 'httpVisit flag missing');
    if (obligation.isCore === true) {
      if (obligation.transport !== 'core') problem(where, 'core test recorded as an HTTP transport visit');
      if (obligation.httpVisit !== false) problem(where, 'core test must not credit an HTTP visit');
    } else {
      if (obligation.transport === 'core') problem(where, 'non-core test recorded with core transport');
      if (obligation.httpVisit !== false && obligation.status === 'not_applicable') {
        problem(where, 'not_applicable obligation must not credit an HTTP visit');
      }
    }
    if (obligation.status === 'not_applicable' && !obligation.justification) {
      problem(where, 'not_applicable has no justification naming scenario and transport');
    }
    checkProvenanceRef(where, obligation.provenance);
  }

  // Several methods of one FQCN on one transport are normal. What cannot be
  // resolved from a spec test_ref is two distinct FQCNs with the same simple
  // name serving the same transport.
  const seenObligation = new Set();
  const seenSimpleTransport = new Map();
  for (const obligation of obligations) {
    const key = `${obligation.className}/${obligation.transport}/${obligation.method}/${obligation.variant}`;
    if (seenObligation.has(key)) problem(`protocol/${id}`, `duplicate obligation ${key}`);
    seenObligation.add(key);
    if (obligation.status === 'not_applicable') continue;
    const simple = String(obligation.className ?? '').split('.').pop();
    const mapKey = `${simple}/${obligation.transport}`;
    const previous = seenSimpleTransport.get(mapKey);
    if (previous && previous !== obligation.className) {
      problem(`protocol/${id}`,
        `duplicate class name ${simple} on ${obligation.transport}: ${previous} and ${obligation.className}`);
    }
    seenSimpleTransport.set(mapKey, obligation.className);
  }

  for (const ref of mandatoryRefs) {
    if (!allObligations.some((item) => item.ref === ref)) {
      problem(`protocol/${id}`, `mandatory reference ${ref} has no obligation`);
    }
  }
  for (const group of alternatives) {
    if (!group.some((ref) => allObligations.some((item) => item.ref === ref && item.status === 'passed'))) {
      problem(`protocol/${id}`, `equivalent alternatives [${group.join(', ')}] have no passing member`);
    }
  }

  for (const transport of expectedTransports) {
    const status = requirement.transports?.[transport];
    if (status !== 'passed') problem(`protocol/${id}/${transport}`, `transport status ${status ?? 'missing'}`);
    const serving = obligations.filter((item) => item.transport === transport);
    const credited = serving.filter((item) => item.status === 'passed'
      && item.isCore !== true && item.httpVisit !== false);
    if (credited.length === 0) {
      problem(`protocol/${id}/${transport}`, 'no non-core passing obligation credits this HTTP transport');
    }
  }
  for (const obligation of coreObligations) {
    if (obligation.status !== 'passed' && obligation.status !== 'not_applicable') {
      problem(`protocol/${id}/core`, `core obligation ${obligation.ref} status ${obligation.status}`);
    }
  }
}

for (const expected of expectedProtocol.keys()) {
  if (!seenProtocol.has(expected)) problem(`protocol/${expected}`, 'missing from generated evidence');
}

// Browser evidence: required cells need explicit linked assertions carrying
// scenario + case id + client + transport + route + version. The report file
// only locates the test; it never credits the behavior by itself.
const e2e = Array.isArray(manifest.e2e) ? manifest.e2e : [];
const actualScenarios = new Map(e2e.map((scenario) => [scenario.id, scenario]));

for (const expected of readE2eSpecs(process.cwd())) {
  const actual = actualScenarios.get(expected.id);
  if (!actual) {
    problem(`e2e/${expected.id}`, 'missing from generated evidence');
    continue;
  }
  for (const cell of splitTransportList(expected.cells).map(normalizeCell)) {
    const where = `e2e/${expected.id}/${cell}`;
    const recorded = actual.cells?.[cell];
    if (!recorded) {
      problem(where, 'cell missing from evidence');
      continue;
    }
    // Only an explicitly deferred row may be not_applicable, and it must carry
    // a per-transport justification. Every real E2E cell still requires PASS.
    if (expected.evidence_deferred && recorded.status === 'not_applicable') {
      const [client, transport] = cell.split('/');
      const justification = (recorded.exemptions ?? []).some((item) =>
        item.scenario === expected.id
        && item.transport === transport
        && typeof item.justification === 'string'
        && item.justification.length > 0
        && item.justification === String(expected.evidence_deferred));
      if (!justification) {
        problem(where, 'deferred cell has no matching scenario/transport justification');
      }
      const credited = (recorded.assertions ?? []).filter((a) => a.linked && a.status === 'passed');
      if (credited.length > 0) {
        problem(where, 'deferred row must not credit a browser assertion');
      }
      continue;
    }
    if (recorded.status !== 'passed') {
      problem(where, `status ${recorded.status}`);
      continue;
    }
    const assertions = Array.isArray(recorded.assertions) ? recorded.assertions : [];
    const credited = assertions.filter((assertion) => assertion.linked === true
      && assertion.status === 'passed');
    if (credited.length === 0) {
      problem(where, 'no linked browser assertion (shared filename alone cannot credit a cell)');
      continue;
    }
    const [client, transport] = cell.split('/');
    for (const assertion of credited) {
      if (assertion.scenario !== expected.id) problem(where, `assertion scenario ${assertion.scenario}`);
      if (assertion.client !== client) problem(where, `assertion client ${assertion.client}`);
      if (assertion.transport !== transport) problem(where, `assertion transport ${assertion.transport}`);
      if (!assertion.case || typeof assertion.case !== 'string') problem(where, 'assertion case id missing');
      if (!assertion.route || typeof assertion.route !== 'string') problem(where, 'assertion route missing');
      if (!assertion.version || typeof assertion.version !== 'string') problem(where, 'assertion version missing');
      if (!assertion.assertion || typeof assertion.assertion !== 'string') {
        problem(where, 'assertion description missing');
      }
      checkProvenanceRef(where, assertion.provenance);
    }
    const exemptions = Array.isArray(recorded.exemptions) ? recorded.exemptions : [];
    for (const exemption of exemptions) {
      if (exemption.scenario !== expected.id) problem(where, `exemption scenario ${exemption.scenario}`);
      if (exemption.transport !== transport) problem(where, `exemption transport ${exemption.transport}`);
      if (!exemption.justification) problem(where, 'exemption has no justification');
    }
  }
}

if (problems.length > 0) {
  console.error(`Conformance evidence FAILED for ${manifest.source_sha ?? 'unknown SHA'}:`);
  for (const item of problems) console.error(` - ${item}`);
  process.exit(1);
}

const protocolPass = protocol.filter((item) => item.status === 'passed').length;
const e2ePass = e2e.filter((scenario) =>
  Object.values(scenario.cells).every((cell) => cell.status === 'passed')).length;

console.log(
  `Conformance evidence OK for ${manifest.source_sha}: `
  + `C100 ${protocolPass}/${protocol.length}, `
  + `E2E scenarios fully green ${e2ePass}/${e2e.length}, `
  + `obligations ${protocol.reduce((n, item) => n + (item.obligations?.length ?? 0), 0)}.`,
);
