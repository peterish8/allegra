import assert from 'node:assert/strict';
import { readdir, readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../../', import.meta.url);

async function text(path) {
  return readFile(new URL(path, root), 'utf8');
}

async function json(path) {
  return JSON.parse(await text(path));
}

test('Vercel builds the Next.js app', async () => {
  const vercel = await json('vercel.json');
  assert.equal(vercel.framework, 'nextjs');
  assert.equal(vercel.buildCommand, 'node scripts/vercel-build.mjs');
  assert.equal(vercel.outputDirectory, 'apps/web/.next');
  const build = await text('scripts/vercel-build.mjs');
  assert.match(build, /apps\/web run build/);
});

test('a production build deploys Convex before the website', async () => {
  // A website ahead of its Convex functions fails silently: on 2026-10-01 every device was
  // refused by connect:register and Connect showed no devices.
  const build = await text('scripts/vercel-build.mjs');
  assert.match(build, /VERCEL_ENV === 'production'/);
  assert.match(build, /npx convex deploy --cmd/);
  assert.match(build, /CONVEX_DEPLOY_KEY/);
});

test('the /api rewrite still points at the Express function', async () => {
  // Next's optional catch-all route matches every path, including /api/*. Without
  // this rewrite the Express function is shadowed and the whole API 404s behind a
  // page that renders fine — so the failure looks like a frontend bug.
  const vercel = await json('vercel.json');
  const apiRewrite = vercel.rewrites?.find((rule) => rule.source.startsWith('/api'));
  assert.ok(apiRewrite, 'vercel.json must rewrite /api/* to the Express function');
  assert.equal(apiRewrite.destination, '/api');
});

test('one lockfile: every workspace installs from the root', async () => {
  // Vercel resolves function dependencies from the repo root. Per-app lockfiles let
  // a package exist locally but be missing in production (ERR_MODULE_NOT_FOUND).
  const pkg = await json('package.json');
  assert.deepEqual(pkg.workspaces, ['apps/api', 'apps/web', 'packages/*']);
  for (const stale of ['apps/api/package-lock.json', 'apps/web/package-lock.json']) {
    await assert.rejects(text(stale), 'per-workspace lockfiles must not come back');
  }
});

test('the mobile app stays out of the web deployment install', async () => {
  // apps/mobile is Expo/React Native with its own lockfile and an exact React pin.
  // As a workspace, Vercel's root install would pull native packages into every web
  // build and hoist a second React next to the web's.
  const pkg = await json('package.json');
  assert.ok(!pkg.workspaces.some((glob) => glob === 'apps/*' || glob === 'apps/mobile'));
});

test('the mobile app is built by root workflows, not a nested .github', async () => {
  // GitHub only reads the root .github; a copy under apps/mobile would silently never run.
  await assert.rejects(readdir(new URL('apps/mobile/.github', root)), 'apps/mobile/.github must not come back');
  for (const name of ['mobile-ci.yml', 'mobile-apk.yml', 'mobile-smoke.yml']) {
    const workflow = await text(`.github/workflows/${name}`);
    assert.match(workflow, /working-directory: apps\/mobile/, `${name} must run inside apps/mobile`);
    assert.match(workflow, /cache-dependency-path: apps\/mobile\/package-lock\.json/, `${name} must cache the app's own lockfile`);
  }
});

test('public Android publication fails closed on signing identity and checks the APK fingerprint', async () => {
  const workflow = await text('.github/workflows/mobile-apk.yml');
  assert.match(workflow, /name: Require the production signing identity[\s\S]*?if: github\.ref == 'refs\/heads\/main'/);
  for (const setting of ['ANDROID_RELEASE_KEYSTORE_BASE64', 'ANDROID_RELEASE_STORE_PASSWORD', 'ANDROID_RELEASE_KEY_ALIAS', 'ANDROID_RELEASE_KEY_PASSWORD', 'ANDROID_RELEASE_CERT_SHA256']) {
    assert.ok(workflow.includes(setting), `main publication must require ${setting}`);
  }
  assert.match(workflow, /name: Signing key for non-production builds[\s\S]*?if: github\.ref != 'refs\/heads\/main'/);
  const releaseBuild = workflow.split(/- name: Build release APK\r?\n/)[1]?.split('- name: Collect APK')[0];
  assert.ok(releaseBuild, 'the phone release build must exist');
  for (const setting of ['ANDROID_RELEASE_KEYSTORE_PATH', 'ANDROID_RELEASE_STORE_PASSWORD', 'ANDROID_RELEASE_KEY_ALIAS', 'ANDROID_RELEASE_KEY_PASSWORD']) {
    const assignment = releaseBuild.split('\n').find(line => line.trimStart().startsWith(`${setting}:`));
    assert.ok(assignment?.includes("github.ref == 'refs/heads/main' &&"), `${setting} must not select the private signer on a PR`);
    assert.ok(assignment?.includes("|| ''"), `${setting} must be empty outside main`);
  }
  // apksigner is not on PATH on the runner; the step finds it under build-tools and then calls it.
  assert.match(workflow, /name: Verify APK certificate\r?\n\s+env:[\s\S]*?-name apksigner[\s\S]*?mobile-signing-policy\.mjs --apk "\$EXPECTED_CERT_SHA256" "\$APKSIGNER" LuvLyrics\.apk/);
  assert.match(workflow, /cancel-in-progress: false/);
  assert.doesNotMatch(workflow, /EXPO_PUBLIC_GENIUS_ACCESS_TOKEN/);

  const { matchesExpectedFingerprint } = await import('../../scripts/mobile-signing-policy.mjs');
  const fingerprint = '0123456789abcdef'.repeat(4);
  assert.equal(matchesExpectedFingerprint('', fingerprint), false, 'missing expected fingerprint blocks release');
  assert.equal(matchesExpectedFingerprint(`${fingerprint.slice(0, 2)}:${fingerprint.slice(2)}`, fingerprint.toUpperCase()), true);
  assert.equal(matchesExpectedFingerprint(fingerprint, 'f'.repeat(64)), false, 'mismatched signer blocks release');
});

test('APK certificate verification accepts signer labels and excludes source stamps', async () => {
  const { apkSignerFingerprints } = await import('../../scripts/mobile-signing-policy.mjs');
  const digest = 'ab'.repeat(32);
  for (const label of ['Signer #1', 'Signer (minSdkVersion=24, maxSdkVersion=32) #1', 'Signer #1 (minSdkVersion=33)', 'V2 Signer:', 'V3 Signer:', 'V3.1 Signer:']) {
    assert.deepEqual(apkSignerFingerprints(`${label} certificate SHA-256 digest: ${digest}\r\n`), [digest.toUpperCase()]);
  }
  assert.deepEqual(apkSignerFingerprints(`Source Stamp Signer certificate SHA-256 digest: ${digest}`), []);
  assert.deepEqual(apkSignerFingerprints(`Signer #1 certificate SHA-256 digest: bad`), []);
  assert.deepEqual(apkSignerFingerprints(`Signer #1 certificate SHA-256 digest: ${digest}\nSigner #2 certificate SHA-256 digest: ${'cd'.repeat(32)}`), [digest.toUpperCase(), 'CD'.repeat(32)]);
});

test('the API copies of the shared sync rules match their source', async () => {
  // The API cannot import packages/shared (rootDir + NodeNext), so it gets generated copies. Two
  // diverging copies of the library rules would sync differently in tests than in Convex.
  const { SHARED_COPIES, apiCopyOf } = await import('../../scripts/sync-shared.mjs');
  const lf = (value) => value.replaceAll('\r\n', '\n');
  for (const name of SHARED_COPIES) {
    const expected = apiCopyOf(name, lf(await text(`packages/shared/${name}`)));
    assert.equal(lf(await text(`apps/api/src/shared/${name}`)), expected, `apps/api/src/shared/${name} is stale: run npm run sync:shared`);
  }
});

test('shared packages import no npm packages', async () => {
  // The phone bundles packages/ through Metro. A bare import there resolves from the root
  // node_modules (the web's React), not the app's — two Reacts in one bundle.
  const files = (await readdir(new URL('packages/', root), { recursive: true }))
    // Tests run under Node and are never bundled, so they may import node: modules.
    .filter((file) => /\.tsx?$/.test(file) && !/\.test\.tsx?$/.test(file) && !file.includes('node_modules'));
  assert.ok(files.length > 0);
  for (const file of files) {
    const source = await text(`packages/${file.replaceAll('\\', '/')}`);
    for (const [, specifier] of source.matchAll(/(?:import|export)[^'"]*?from\s+['"]([^'"]+)['"]/g)) {
      assert.ok(specifier.startsWith('.'), `packages/${file} imports "${specifier}"; shared code may only import relative paths`);
    }
  }
});

test('Convex schema and functions exist for the UserStore seam', async () => {
  const schema = await text('convex/schema.ts');
  // Convex Auth owns `users`; our listener data lives alongside it in `profiles`.
  assert.match(schema, /\.\.\.authTables/);
  assert.match(schema, /profiles:\s*defineTable/);
  const profiles = await text('convex/profiles.ts');
  assert.match(profiles, /export const get = query/);
  assert.match(profiles, /export const save = mutation/);
});

test('Google sign-in is wired through Convex Auth, not this repo', async () => {
  // A Google secret must never reach our API or the browser bundle: Convex holds it.
  const auth = await text('convex/auth.ts');
  assert.match(auth, /convexAuth/);
  assert.match(auth, /providers:\s*\[Google\]/);
  const http = await text('convex/http.ts');
  assert.match(http, /auth\.addHttpRoutes\(http\)/);
});

test('CI runs the release gates', async () => {
  const ci = await text('.github/workflows/ci.yml');
  assert.match(ci, /npm run typecheck/);
  assert.match(ci, /npm run lint/);
  assert.match(ci, /npm test/);
  assert.match(ci, /npm run build/);
});

test('no AWS anywhere: no SDK, no infra stack, no worker', async () => {
  // Karaoke separation runs in the browser, covers live in Convex storage, the cache is memory.
  for (const workspace of ['package.json', 'apps/api/package.json', 'apps/web/package.json']) {
    const pkg = await json(workspace);
    const deps = Object.keys({ ...pkg.dependencies, ...pkg.devDependencies });
    assert.deepEqual(deps.filter((name) => name.startsWith('@aws-sdk')), [], workspace);
  }
  for (const gone of ['infra/aws/karaoke-batch.yaml', 'workers/stem-separator/worker.py']) {
    await assert.rejects(text(gone), `${gone} must not come back`);
  }
});

test('OAuth discovery for the MCP connector is routed to the API function', async () => {
  // MCP clients look for these at the site root; without the rewrite Next renders a page there.
  const vercel = await json('vercel.json');
  const sources = (vercel.rewrites ?? []).filter((rule) => rule.destination === '/api').map((rule) => rule.source);
  assert.ok(sources.includes('/.well-known/oauth-protected-resource'));
  assert.ok(sources.includes('/.well-known/oauth-protected-resource/(.*)'));
  assert.ok(sources.includes('/.well-known/oauth-authorization-server'));
  const api = vercel.rewrites.findIndex((rule) => rule.source.startsWith('/api'));
  assert.equal(api, 0, '/api must stay the first rewrite');
});

test('Convex has cover storage and the OAuth grant ledger', async () => {
  const covers = await text('convex/covers.ts');
  assert.match(covers, /generateUploadUrl/);
  assert.match(covers, /requireSecret\(args\.secret\)/);
  const schema = await text('convex/schema.ts');
  assert.match(schema, /oauthGrants:\s*defineTable/);
});

test('no provider secrets are reachable from the browser bundle', async () => {
  // Anything NEXT_PUBLIC_* is inlined into public JavaScript.
  const env = await text('apps/api/.env.example');
  const publicKeys = env
    .split(/\r?\n/)
    .map((line) => line.match(/^\s*(NEXT_PUBLIC_[A-Z0-9_]+)=/)?.[1])
    .filter(Boolean);
  assert.deepEqual(publicKeys, [], 'server .env.example must not define NEXT_PUBLIC_* keys');
});

test('old site redirects pages while installed clients keep their service paths', async () => {
  const { redirects } = await json('vercel.json');
  const rule = redirects.find(({ has }) => has?.some(({ type, value }) =>
    type === 'host' && value === 'allegravibe.vercel.app'));
  assert.equal(rule.destination, 'https://allegramusic.vercel.app/$1');
  const pattern = new RegExp('^' + rule.source + '$');
  assert.equal('/song/a'.replace(pattern, rule.destination), 'https://allegramusic.vercel.app/song/a');
  for (const path of ['/api', '/api/home', '/.well-known/assetlinks.json', '/_next/static/app.js']) {
    assert.equal(pattern.test(path), false, path);
  }
});
