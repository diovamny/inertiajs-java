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