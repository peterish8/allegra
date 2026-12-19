import { readFileSync, mkdirSync, writeFileSync } from 'node:fs';

const escape = (value) => String(value).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
const event = JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));
const checks = [
  ['INSTALL', 'Install', 'npm ci', 'Install the locked workspace dependencies'],
  ['TYPECHECK', 'Typecheck', 'npm run typecheck', 'Check TypeScript types'],
  ['LINT', 'Lint', 'npm run lint', 'Check lint rules'],
  ['TEST', 'Test', 'npm test', 'Run the existing test suite'],
  ['BUILD', 'Build', 'npm run build', 'Build the application'],
  ['SMOKE', 'Smoke disconnect regression', 'bash .github/scripts/mobile-smoke-disconnect-test.sh', 'Check that a disconnected emulator fails after diagnostics'],
];
const sha = process.env.GITHUB_SHA ?? 'unavailable';
const head = event.pull_request?.head?.sha ?? 'unavailable';
const title = event.pull_request?.title ?? 'Pull request';
const run = `${process.env.GITHUB_SERVER_URL}/${process.env.GITHUB_REPOSITORY}/actions/runs/${process.env.GITHUB_RUN_ID}`;
const rows = checks.map(([key, label, command, purpose]) => {
  const outcome = process.env[`${key}_RESULT`] ?? '';
  const exit = process.env[`${key}_EXIT`] ?? '';
  const status = outcome === 'success' && exit === '0' ? 'PASSED' : outcome === 'failure' ? 'FAILED' : outcome === 'skipped' ? 'NOT RUN' : 'BLOCKED';
  const detail = exit ? `Exit status: ${exit}` : outcome === 'skipped' ? 'Not run: an earlier step failed or the job was cancelled.' : 'Exit status unavailable: the step did not complete.';
  return `<article><h2>${escape(label)} <span>${status}</span></h2><p>${escape(purpose)}.</p><details><summary>Command and result</summary><p><code>${escape(command)}</code><br>${escape(detail)}<br>GitHub step outcome: ${escape(outcome || 'unavailable')}</p></details></article>`;
}).join('\n');
const html = `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>PR evidence</title><style>body{font:1rem/1.5 system-ui,sans-serif;max-width:60rem;margin:auto;padding:1.25rem;color:#18212b}article{border:1px solid #aaa;border-radius:.5rem;padding:0 1rem;margin:1rem 0}h2{font-size:1.1rem}span{font-size:.85rem}code{overflow-wrap:anywhere}a{color:#064b95}</style><h1>${escape(title)}</h1><p>PR head: <code>${escape(head)}</code><br>Checked commit: <code>${escape(sha)}</code></p><p>This report covers the application CI job only. Other workflows and manual checks are not included. <a href="${escape(run)}">Open workflow run and logs</a>.</p>${rows}<article><h2>Android emulator walkthrough <span>NOT RUN</span></h2><p>The standalone smoke workflow is manually triggered and is not part of this PR run.</p></article><p>Results describe executed checks, not proof of correctness.</p></html>`;
mkdirSync('pr-evidence', { recursive: true });
writeFileSync('pr-evidence/index.html', html);
