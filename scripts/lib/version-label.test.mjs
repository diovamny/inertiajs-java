import assert from 'node:assert/strict';
import test from 'node:test';

import {
  normalizeReleaseLabel,
  parseReleaseBranch,
  releaseBranchName,
  RELEASE_BRANCH_PATTERN,
} from './version-label.mjs';

test('normalizeReleaseLabel accepts canonical and legacy release forms', () => {
  const cases = [
    ['release-0.0.8', '0.0.8'],
    ['release-v0.0.8', '0.0.8'],
    ['release-v.0.0.8', '0.0.8'],
    ['release-.0.0.8', '0.0.8'],
    ['v.1.2.3', '1.2.3'],
    ['v1.2.3', '1.2.3'],
    ['1.2.3', '1.2.3'],
    ['  release-2.3.4  ', '2.3.4'],
  ];
  for (const [input, expected] of cases) {
    assert.equal(normalizeReleaseLabel(input), expected, input);
  }
});

test('normalizeReleaseLabel returns null for non-strings', () => {
  assert.equal(normalizeReleaseLabel(undefined), null);
  assert.equal(normalizeReleaseLabel(null), null);
  assert.equal(normalizeReleaseLabel(123), null);
});

test('parseReleaseBranch only accepts the canonical grammar', () => {
  assert.equal(parseReleaseBranch('release-0.0.8'), '0.0.8');
  assert.equal(parseReleaseBranch('release-1.2.3'), '1.2.3');
  assert.equal(parseReleaseBranch('  release-0.0.8  '), '0.0.8');

  for (const rejected of [
    'release-v.0.0.8',
    'release-v0.0.8',
    'release-.0.0.8',
    'release-0.0',
    'release-0.0.8.1',
    'main',
    'v0.0.8',
    '',
  ]) {
    assert.equal(parseReleaseBranch(rejected), null, rejected);
  }
});

test('releaseBranchName and pattern stay in sync', () => {
  assert.equal(releaseBranchName('0.0.8'), 'release-0.0.8');
  assert.equal(RELEASE_BRANCH_PATTERN.test(releaseBranchName('0.0.8')), true);
  assert.equal(RELEASE_BRANCH_PATTERN.test('release-v.0.0.8'), false);
});
