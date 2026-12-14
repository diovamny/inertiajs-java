// Minimal, dependency-free parsers for the versioned compliance specs.
//
// The repository intentionally avoids adding a YAML dependency to the docs
// gates. These parsers only support the subset used by
// specs/inertia-v3-compliance.yaml and specs/e2e-compliance.yaml, and fail
// closed on unknown shapes instead of silently accepting them.

import fs from 'node:fs';
import path from 'node:path';

function parseFlowList(value) {
  const inner = value.trim().replace(/^\[/, '').replace(/\]$/, '');
  if (!inner.trim()) return [];
  return inner.split(',').map((part) => part.trim()).filter(Boolean);
}

function parseScalar(value) {
  const text = (value ?? '').trim();
  if (text.startsWith('[') && text.endsWith(']')) return parseFlowList(text);
  if ((text.startsWith('"') && text.endsWith('"')) || (text.startsWith("'") && text.endsWith("'"))) {
    return text.slice(1, -1);
  }
  return text;
}

// Entries are two-space list items; fields are four-space keys. This matches
// both current compliance specs and keeps the existing generator syntax.
export function parseComplianceEntries(text) {
  const entries = [];
  let current = null;

  for (const line of text.split(/\r?\n/)) {
    const item = line.match(/^ {2}- id:\s*(.+?)\s*$/);
    if (item) {
      current = { id: item[1] };
      entries.push(current);
      continue;
    }
    const field = line.match(/^ {4}([A-Za-z0-9_-]+):\s?(.*)$/);
    if (field && current) {
      current[field[1]] = parseScalar(field[2] ?? '');
    }
  }

  return entries;
}

export function readProtocolSpecs(root = process.cwd()) {
  const text = fs.readFileSync(path.join(root, 'specs', 'inertia-v3-compliance.yaml'), 'utf8');
  return parseComplianceEntries(text);
}

export function readE2eSpecs(root = process.cwd()) {
  const text = fs.readFileSync(path.join(root, 'specs', 'e2e-compliance.yaml'), 'utf8');
  return parseComplianceEntries(text);
}

export function splitTestRefs(value) {
  if (!value) return [];
  return String(value)
    .split(',')
    .map((part) => part.trim())
    .filter(Boolean)
    .map((part) => part.replace(/\s*\(.*?\)\s*$/, '').trim())
    .filter((name) => /^[A-Za-z0-9_]+$/.test(name));
}

export function splitTransportList(value) {
  if (Array.isArray(value)) return value.filter(Boolean);
  return parseFlowList(String(value ?? ''));
}

export function normalizeCell(value) {
  const cell = String(value ?? '').trim();
  if (!/^[a-z0-9-]+\/[a-z0-9-]+$/.test(cell)) {
    throw new Error(`invalid client/transport cell: ${cell}`);
  }
  const [client, transport] = cell.split('/');
  return `${client}/${transport}`;
}

// Tests a shared spec declares NOT APPLICABLE on a transport, parsed from the
// scenario's `na_tests` field:
//
//   "feature-matrix.spec.ts::reactive CSRF failure is denied with recovery
//    flash=>spring-mvc,quarkus-rest"
//
// Why this exists and why it is not a way to lower the gate:
//
// feature-matrix.spec.ts runs unmodified on every REST and Reactive base and
// contains one transport-specific assertion -- the CSRF denial that the
// Reactive Routes adapter filter owns (declared reactive-csrf-paths). On a
// REST base that assertion cannot hold: the Spring demos run
// InertiaCsrfConfigurer, so a token-less write is answered 403 by Spring
// Security, never the 303 + recovery flash the test asserts, and the JAX-RS
// path is owned by quarkus-rest-csrf (unit-covered in CsrfQuarkusTest). The
// spec therefore calls test.skip() on those bases, which Playwright reports as
// `skipped` -- and the reader counted that one documented skip as "this cell
// has no proof", blocking 4 REST cells in 9 scenarios.
//
// The exemption is deliberately narrow and fail-closed: it names one exact
// spec file + one exact test title + the transports, and it only ever removes
// a report whose status is `skipped`. A `failed` or `passed` report is never
// filtered, so the worst case is that an exemption is written for a test that
// actually passes somewhere: the cell still counts it.
export function parseNaTests(value) {
  if (!value) return [];
  return String(value)
    .split(';')
    .map((entry) => entry.trim())
    .filter(Boolean)
    .map((entry) => {
      const match = entry.match(/^(.+?)::(.+?)=>\s*(.+)$/);
      if (!match) {
        throw new Error(`invalid na_tests entry: ${entry}`);
      }
      return {
        spec: path.basename(match[1].trim()).toLowerCase(),
        title: match[2].trim().toLowerCase(),
        transports: match[3].split(',').map((part) => part.trim()).filter(Boolean),
      };
    });
}

// Only a SKIPPED report can be excused; see the contract in parseNaTests.
export function reportIsNotApplicable(report, transport, entries) {
  if (report.status !== 'skipped') return false;
  const file = path.basename(String(report.file ?? '')).toLowerCase();
  const title = String(report.title ?? '').toLowerCase();
  return entries.some((entry) => (
    entry.transports.includes(transport)
    && entry.spec === file
    && entry.title === title
  ));
}
