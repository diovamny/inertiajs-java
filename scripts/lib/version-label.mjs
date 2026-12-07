// Shared release-label normalization for version/metadata scripts.
//
// The canonical branch grammar is `release-<major>.<minor>.<patch>` (for
// example `release-0.0.8`), matching the historical `release-0.0.5..0.0.7`
// branches. `parseReleaseBranch` is intentionally strict: variants such as
// `release-v.0.0.8` or `release-.0.0.8` are rejected so a release is never
// created under an ambiguous name.
//
// `normalizeReleaseLabel` is the lenient counterpart used for tags and free
// text such as `v0.0.8`, `release-v0.0.8` or `release-.0.0.8`.

export const RELEASE_BRANCH_PATTERN = /^release-(\d+\.\d+\.\d+)$/;

/**
 * Normalize an arbitrary release label to a bare `major.minor.patch` value.
 * Returns `null` when the input is not a string.
 *
 * @param {string} label
 * @returns {string|null}
 */
export function normalizeReleaseLabel(label) {
  if (typeof label !== 'string') return null;
  return label
    .trim()
    .replace(/^release-/, '')
    .replace(/^v\.?/, '')
    .replace(/^\./, '');
}

/**
 * Return the version encoded in a canonical release branch, or `null` when the
 * branch does not exactly match `release-<major>.<minor>.<patch>`.
 *
 * @param {string} branch
 * @returns {string|null}
 */
export function parseReleaseBranch(branch) {
  if (typeof branch !== 'string') return null;
  const match = RELEASE_BRANCH_PATTERN.exec(branch.trim());
  return match ? match[1] : null;
}

/**
 * Canonical release branch name for a version.
 *
 * @param {string} version
 * @returns {string}
 */
export function releaseBranchName(version) {
  return `release-${version}`;
}
