import { Router } from 'express';

import type { ArtworkService } from '../services/artwork.js';
import { FRESH_SECONDS, sendFailure, sendShared, boundedString, positiveInt } from './common.js';

export function artworkRouter(artwork: ArtworkService): Router {
  const router = Router();
  router.get('/artwork', async (request, response) => {
    const title = boundedString(request.query.title);
    const artist = boundedString(request.query.artist);
    if (!title || !artist) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, { urls: await artwork.find(title, artist, positiveInt(request.query.limit, 5, 20)) }, FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });
  return router;
}
