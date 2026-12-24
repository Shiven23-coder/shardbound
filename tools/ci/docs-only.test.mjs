import assert from 'node:assert/strict';
import { test } from 'node:test';
import { docsOnly } from './docs-only.mjs';

test('docs/ and Markdown outside content/ are documentation', () => {
  assert.equal(docsOnly(['docs/V2_SPEC.md', 'docs/media/herald.png', 'README.md', 'frontend/NOTES.md']), true);
});

test('one other file makes the pull request run the full suite', () => {
  assert.equal(docsOnly(['docs/V2_SPEC.md', 'frontend/src/App.tsx']), false);
  assert.equal(docsOnly(['README.md', '.github/workflows/ci.yml']), false);
});

test('content/ always runs the full suite, its Markdown too', () => {
  assert.equal(docsOnly(['content/balance.json']), false);
  assert.equal(docsOnly(['content/README.md']), false);
});

test('a folder that only starts like docs is not documentation', () => {
  assert.equal(docsOnly(['docs-tools/build.mjs']), false);
});

test('code moved into docs/ still counts as code (its old path is listed)', () => {
  assert.equal(docsOnly(['tools/ci/old.mjs', 'docs/old.mjs']), false);
});

test('no changed files is not a reason to skip', () => {
  assert.equal(docsOnly([]), false);
});
