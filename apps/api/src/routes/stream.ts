import { Router } from 'express';

import { correlationId } from '../lib/diagnostics.js';
import { parseStreamKbps } from '../lib/streamResolver.js';
import type { StreamResolver } from '../lib/streamResolver.js';
import { sendFailure, songId } from './common.js';

/** Shared by everyone who plays the song, and short: the server does not see it when a file stops answering. */
export const LOCATION_CACHE_CONTROL = 'public, max-age=300, s-maxage=900';

/**
 * `GET /api/stream/:songId` answers where the song is, and the player fetches it there itself. Songs sent through this
 * server used up a whole month of the host's data and took the site down on 2026-12-31.
 */
export function streamRouter(stream: StreamResolver): Router {
  const router = Router();
  router.get('/stream/:songId', async (request, response) => {
    const id = songId(request.params.songId);
    if (!id) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    const corr = correlationId('str', request.header('x-vercel-id'));
    const kbps = parseStreamKbps(request.query.quality);
    try {
      const { url, readable } = await stream.locate(id, corr, kbps);
      // Only a web page's own reads are held to the file host's rules. Apps play it from there either way.
      if (!readable && request.header('sec-fetch-mode') === 'cors') {
        await stream.pipe(id, request.header('range'), response, corr, kbps);
        return;
      }
      // An address with a query is signed for a time of its own, so nobody else may be handed it later.
      response.setHeader('Cache-Control', readable && !new URL(url).search ? LOCATION_CACHE_CONTROL : 'private, no-store');
      response.setHeader('Referrer-Policy', 'no-referrer');
      response.setHeader('Cross-Origin-Resource-Policy', 'cross-origin');
      response.redirect(302, url);
    } catch (error) {
      sendFailure(response, error);
    }
  });
  return router;
}
