import { Router } from 'express';

import type { CatalogService } from '../catalog/catalog.js';
import { FRESH_SECONDS, STEADY_SECONDS, sendFailure, sendShared, boundedString, nonNegativeInt, positiveInt, queryString } from './common.js';
import { parseLanguages } from '../lib/languages.js';
import { regionByCode, type IndianRegion } from '../shared/regions.js';

/** Nothing here is personal, so every answer may be shared at the edge. Failures are not: they keep the API's `no-store`. */
export function catalogRouter(catalog: CatalogService): Router {
  const router = Router();

  // As-you-type search: popular prefixes ("kes", "arij") are typed by many people and answered once per region.
  router.get('/search/suggest', async (request, response) => {
    const query = boundedString(request.query.q);
    if (!query) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, await catalog.suggest(query, positiveInt(request.query.limit, 8, 12)), FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  router.get('/search', async (request, response) => {
    const query = boundedString(request.query.q);
    if (!query) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, await catalog.search(query, positiveInt(request.query.limit, 20, 50), nonNegativeInt(request.query.page, 0, 100)), FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  // Albums by name: the catalog's own albums, so a soundtrack and its singles are separate results.
  router.get('/search/albums', async (request, response) => {
    const query = boundedString(request.query.q);
    if (!query) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, { results: await catalog.searchAlbums(query, positiveInt(request.query.limit, 8, 20)) }, FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  // A whole album by the catalog's id (a song's `albumId`).
  router.get('/albums/:id', async (request, response) => {
    const id = queryString(request.params.id);
    if (!id || !/^[A-Za-z0-9_-]{1,40}$/.test(id)) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, await catalog.getAlbum(id), STEADY_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  // Static path first so "faces" is never read as an artist name.
  router.get('/artists/faces', async (request, response) => {
    const names = queryString(request.query.names)?.split(',').map((name) => name.trim()).filter(Boolean) ?? [];
    if (names.length === 0 || names.length > 12) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, await catalog.getArtistFaces(names), FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  router.get('/artists/:name', async (request, response) => {
    const name = boundedString(request.params.name);
    if (!name) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, await catalog.getArtist(name), STEADY_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  router.get('/songs', async (request, response) => {
    const ids = queryString(request.query.ids)?.split(',').map((id) => id.trim()).filter(Boolean) ?? [];
    if (ids.length === 0 || ids.length > 50) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      // Songs that could not be found just now are left out, so this one is not kept as long as a single song.
      sendShared(response, await catalog.getSongs(ids), FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  router.get('/songs/:id/suggestions', async (request, response) => {
    const id = queryString(request.params.id);
    if (!id) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, await catalog.getSuggestions(id, positiveInt(request.query.limit, 15, 30), parseLanguages(request.query.languages)), FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  router.get('/songs/:id', async (request, response) => {
    const id = queryString(request.params.id);
    if (!id) {
      response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
      return;
    }
    try {
      sendShared(response, await catalog.getSong(id), STEADY_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  // `languages`: the listener's, for every shelf. `region`: a state code for the Top 10, `IN` for all of
  // India, or absent to use where the request comes from (Vercel's geo headers; never stored).
  router.get('/home', async (request, response) => {
    try {
      const region = homeRegion(request.query.region, request.header('x-vercel-ip-country'), request.header('x-vercel-ip-country-region'));
      const home = await catalog.getHome(parseLanguages(request.query.languages), region ? { region: region.code, regionName: region.name, language: region.language } : null);
      // The answer depends on where the listener is, so each state keeps its own.
      response.vary('X-Vercel-IP-Country').vary('X-Vercel-IP-Country-Region');
      sendShared(response, home, FRESH_SECONDS);
    } catch (error) {
      sendFailure(response, error);
    }
  });

  return router;
}

/** The state whose chart Top 10 shows: the one asked for, else where the request comes from in India. */
export function homeRegion(asked: unknown, country: string | undefined, subdivision: string | undefined): IndianRegion | null {
  if (typeof asked === 'string' && asked.trim() !== '' && asked.trim().toLowerCase() !== 'auto') return regionByCode(asked);
  return country?.toUpperCase() === 'IN' ? regionByCode(subdivision) : null;
}
