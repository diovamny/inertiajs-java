// Minimal, dependency-free YAML reader for `docs/release-gates.yml`.
//
// This intentionally supports only the subset used by the release-gate policy
// (nested mappings, sequences of mappings and scalar values). It is a real
// structural parser, not a text search, so typo'd or contradictory policy files
// fail closed instead of silently passing.

function leadingSpaces(line) {
  const match = /^(\s*)/.exec(line);
  return match ? match[1].length : 0;
}

function scalar(raw) {
  const value = raw.trim();
  if (value === 'true') return true;
  if (value === 'false') return false;
  if (value === 'null' || value === '~') return null;
  if (/^-?\d+$/.test(value)) return Number(value);
  if (value.startsWith('"') && value.endsWith('"')) {
    try {
      return JSON.parse(value);
    } catch {
      return value.slice(1, -1);
    }
  }
  if (value.startsWith("'") && value.endsWith("'")) {
    return value.slice(1, -1).replace(/''/g, "'");
  }
  return value;
}

/**
 * Parse the supported YAML subset into plain JavaScript values.
 *
 * @param {string} text
 * @returns {unknown}
 */
export function parseReleaseGates(text) {
  const lines = text
    .split(/\r?\n/)
    .filter((line) => line.trim() !== '' && !line.trim().startsWith('#'));

  if (lines.length === 0) return null;

  let index = 0;

  function parseBlock(indent) {
    if (index >= lines.length) return null;
    const first = lines[index];
    const firstIndent = leadingSpaces(first);
    if (firstIndent < indent) return null;

    const isSequence = /^\s*-\s/.test(first) || /^\s*-$/.test(first);

    if (isSequence) {
      const sequence = [];
      while (index < lines.length) {
        const line = lines[index];
        const lineIndent = leadingSpaces(line);
        if (lineIndent < indent) break;
        if (lineIndent !== indent || !/^\s*-\s/.test(line)) break;

        const rest = line.replace(/^\s*-\s?/, '');
        if (rest === '') {
          index += 1;
          if (index < lines.length && leadingSpaces(lines[index]) > indent) {
            sequence.push(parseBlock(leadingSpaces(lines[index])));
          } else {
            sequence.push(null);
          }
        } else if (/^[^:]+:\s*/.test(rest) || /^[^:]+:$/.test(rest)) {
          // Inline first mapping key of a list item. Re-anchor it two spaces in
          // and parse the mapping, then continue with the next list item.
          lines[index] = ' '.repeat(indent + 2) + rest;
          sequence.push(parseBlock(indent + 2));
        } else {
          sequence.push(scalar(rest));
          index += 1;
        }
      }
      return sequence;
    }

    const mapping = {};
    while (index < lines.length) {
      const line = lines[index];
      const lineIndent = leadingSpaces(line);
      if (lineIndent < indent) break;
      if (lineIndent !== indent) {
        index += 1;
        continue;
      }
      const match = /^([A-Za-z0-9_.-]+):\s*(.*)$/.exec(line.trim());
      if (!match) {
        index += 1;
        continue;
      }
      const [, key, rawValue] = match;
      if (rawValue === '') {
        index += 1;
        if (index < lines.length && leadingSpaces(lines[index]) > indent) {
          mapping[key] = parseBlock(leadingSpaces(lines[index]));
        } else if (index < lines.length && /^\s*-\s/.test(lines[index]) && leadingSpaces(lines[index]) > indent) {
          mapping[key] = parseBlock(leadingSpaces(lines[index]));
        } else {
          mapping[key] = null;
        }
      } else {
        mapping[key] = scalar(rawValue);
        index += 1;
      }
    }
    return mapping;
  }

  return parseBlock(leadingSpaces(lines[0]));
}

/**
 * Validate the parsed release-gate policy against the expected project version.
 *
 * @param {unknown} gates
 * @param {{ expectedVersion: string, requiredWorkflowFiles?: string[] }} options
 * @returns {string[]} human-readable problems (empty when valid)
 */
export function validateReleaseGates(gates, options) {
  const problems = [];
  const { expectedVersion } = options;

  if (!gates || typeof gates !== 'object' || Array.isArray(gates)) {
    return ['docs/release-gates.yml: root must be a mapping'];
  }

  if (gates.schema_version !== 1) {
    problems.push(`docs/release-gates.yml: schema_version must be 1 (got ${JSON.stringify(gates.schema_version)})`);
  }

  if (gates.project_version !== expectedVersion) {
    problems.push(
      `docs/release-gates.yml: project_version is ${JSON.stringify(gates.project_version)}, expected "${expectedVersion}"`,
    );
  }

  if (typeof gates.live_props_broker_e2e_claim !== 'boolean') {
    problems.push('docs/release-gates.yml: live_props_broker_e2e_claim must be an explicit boolean');
  }

  const required = gates.required_checks;
  if (!Array.isArray(required) || required.length === 0) {
    problems.push('docs/release-gates.yml: required_checks must be a non-empty sequence');
  } else {
    required.forEach((check, i) => {
      const where = `required_checks[${i}]`;
      if (!check || typeof check !== 'object' || Array.isArray(check)) {
        problems.push(`docs/release-gates.yml: ${where} must be a mapping`);
        return;
      }
      if (typeof check.name !== 'string' || check.name.trim() === '') {
        problems.push(`docs/release-gates.yml: ${where}.name must be a non-empty string`);
      }
      if (typeof check.workflow !== 'string' || check.workflow.trim() === '') {
        problems.push(`docs/release-gates.yml: ${where}.workflow must be a non-empty string`);
      }
      if (!['exact', 'prefix'].includes(check.match)) {
        problems.push(`docs/release-gates.yml: ${where}.match must be "exact" or "prefix"`);
      }
    });
  }

  const optional = gates.optional_checks ?? [];
  if (!Array.isArray(optional)) {
    problems.push('docs/release-gates.yml: optional_checks must be a sequence when present');
  } else {
    optional.forEach((check, i) => {
      const where = `optional_checks[${i}]`;
      if (!check || typeof check !== 'object' || Array.isArray(check)) {
        problems.push(`docs/release-gates.yml: ${where} must be a mapping`);
        return;
      }
      if (typeof check.name !== 'string' || check.name.trim() === '') {
        problems.push(`docs/release-gates.yml: ${where}.name must be a non-empty string`);
      }
      if (check.required_when_claim !== true) {
        problems.push(`docs/release-gates.yml: ${where}.required_when_claim must be true`);
      }
    });
  }

  const requiredNames = Array.isArray(required)
    ? required.filter((c) => c && typeof c.name === 'string').map((c) => c.name)
    : [];
  const broker = 'live-props-broker-real';
  const brokerRequired = requiredNames.includes(broker);

  if (gates.live_props_broker_e2e_claim === true) {
    if (!brokerRequired) {
      problems.push(
        `docs/release-gates.yml: live_props_broker_e2e_claim is true but "${broker}" is not in required_checks`,
      );
    }
  } else if (gates.live_props_broker_e2e_claim === false && brokerRequired) {
    problems.push(
      `docs/release-gates.yml: live_props_broker_e2e_claim is false but "${broker}" is listed in required_checks`,
    );
  }

  if (Array.isArray(options.requiredWorkflowFiles)) {
    const declared = [
      ...(Array.isArray(required) ? required : []),
      ...(Array.isArray(optional) ? optional : []),
    ]
      .filter((c) => c && typeof c.workflow === 'string')
      .map((c) => c.workflow);
    for (const workflow of new Set(declared)) {
      if (!options.requiredWorkflowFiles.includes(workflow)) {
        problems.push(`docs/release-gates.yml: references unknown workflow "${workflow}"`);
      }
    }
  }

  return problems;
}
