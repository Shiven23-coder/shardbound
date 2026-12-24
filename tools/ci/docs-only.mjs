// Tells the E2E job whether a pull request changes documentation only, so its
// heavy steps can be skipped (P-36). Documentation is docs/** and any *.md
// outside content/: everything under content/ is game data and always runs.
//
//   node tools/ci/docs-only.mjs    compares the PR's merge commit with its base
//                                  and writes docs-only=true|false to GITHUB_OUTPUT
import { execFileSync } from 'node:child_process';
import { appendFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

/** True when there is at least one changed file and every one is documentation. */
export function docsOnly(files) {
  return files.length > 0 && files.every(isDoc);
}

function isDoc(file) {
  if (file.startsWith('content/')) return false;
  return file.startsWith('docs/') || file.endsWith('.md');
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  // Renames count as a delete plus an add, so moving code into docs/ still shows the code file.
  const diff = execFileSync('git', ['diff', '--name-only', '--no-renames', '-z', 'HEAD^1', 'HEAD'], { encoding: 'utf8' });
  const files = diff.split('\0').filter(Boolean);
  const result = docsOnly(files);
  console.log(`${files.length} changed file(s); docs only: ${result}`);
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `docs-only=${result}\n`);
}
