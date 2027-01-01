/**
 * Listeners' profile pictures, on Cloudflare. Anybody who knows a picture's address can look at it, and the address is random;
 * only convex/faces.ts can permit putting one here or taking it away, with the FACES_SECRET both of them hold.
 */
const MOST = 300 * 1024;
const SAFE = { 'X-Content-Type-Options': 'nosniff', 'Content-Security-Policy': "default-src 'none'" };
const say = (status) => new Response(null, { status, headers: { ...SAFE, 'Cache-Control': 'no-store' } });

const key = (secret) => crypto.subtle.importKey('raw', new TextEncoder().encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['verify']);

/** The permit is for one picture, one act and a few minutes. */
async function permitted(request, url, face, secret) {
  const until = Number(url.searchParams.get('until')); const sig = url.searchParams.get('sig') ?? '';
  if (!secret || !/^[0-9a-f]{64}$/.test(sig) || !(until > Date.now())) return false;
  const bytes = Uint8Array.from(sig.match(/../g), (h) => parseInt(h, 16));
  return crypto.subtle.verify('HMAC', await key(secret), bytes, new TextEncoder().encode(`${request.method}\n${face}\n${until}`));
}

/** Read from the bytes, never from what the sender calls them. */
const isJpeg = (b) => b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff;

export default {
  async fetch(request, env) {
    const url = new URL(request.url); const face = url.pathname.slice(1);
    if (!/^[0-9a-f]{32}$/.test(face)) return say(404);
    if (request.method === 'GET' || request.method === 'HEAD') {
      const body = await env.FACES.get(face, { type: 'arrayBuffer', cacheTtl: 3600 });
      if (!body) return say(404);
      return new Response(request.method === 'HEAD' ? null : body, { headers: { ...SAFE, 'Content-Type': 'image/jpeg', 'Cache-Control': 'public, max-age=86400' } });
    }
    if (request.method !== 'PUT' && request.method !== 'DELETE') return say(405);
    if (!(await permitted(request, url, face, env.FACES_SECRET))) return say(403);
    if (request.method === 'DELETE') { await env.FACES.delete(face); return say(204); }
    if (!(Number(request.headers.get('Content-Length')) <= MOST)) return say(413);
    const body = new Uint8Array(await request.arrayBuffer());
    if (body.length > MOST) return say(413);
    if (!isJpeg(body)) return say(415);
    await env.FACES.put(face, body);
    return say(201);
  }
};
