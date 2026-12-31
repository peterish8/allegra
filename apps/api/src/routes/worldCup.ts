import { Router, type Request, type Response } from 'express';
import { z } from 'zod';
import type { AppServices } from '../services.js';
import { buildRecommendationInput } from '../services/recommendationContext.js';
import { WorldCupError, worldCupSummary, worldCupView } from '../services/worldCup.js';
import type { UserData } from '../user/store.js';
import { sendFailure, sendSuccess } from './common.js';
import { accountUser } from './imports.js';

const trackId = z.string().trim().min(1).max(200);
const revision = z.number().int().nonnegative();
const quick = z.object({
  size: z.union([z.literal(8), z.literal(16), z.literal(32), z.literal(64)]),
  pool: z.enum(['surprise', 'library', 'liked', 'history', 'artists', 'languages', 'playlist']),
  playlistId: z.string().max(100).optional(), artist: z.string().trim().max(100).optional(),
  language: z.string().trim().max(40).optional(), source: z.enum(['Saavn', 'Gaana']).optional()
});
const command = z.discriminatedUnion('action', [
  z.object({ action: z.enum(['start', 'undo', 'restart', 'reshuffle']), revision }),
  z.object({ action: z.literal('replace'), revision, songId: trackId, replacementId: trackId }),
  z.object({ action: z.literal('vote'), revision, battleId: z.string().max(100), winnerId: trackId })
]);

function validated<S extends z.ZodType>(schema: S, body: unknown): z.output<S> {
  const parsed = schema.safeParse(body);
  if (!parsed.success) throw new WorldCupError('Check your Cup options and try again.');
  return parsed.data;
}

export function worldCupRouter({ auth, worldCups, catalog, recommendations }: AppServices): Router {
  const router = Router();
  const respond = (handler: (request: Request, user: UserData) => Promise<unknown>, status = 200) =>
    async (request: Request, response: Response) => {
      response.setHeader('Cache-Control', 'private, no-store');
      const user = await accountUser(auth, request, response, 'Sign in to play and continue your Cup across devices.');
      if (!user) return;
      try {
        sendSuccess(response, await handler(request, user), status);
      } catch (error) {
        if (error instanceof WorldCupError) response.status(error.status).json({ success: false, data: null, error: error.message });
        else sendFailure(response, error);
      }
    };
  const id = (request: Request) => validated(z.string().uuid(), request.params.id);
  router.get('/', respond(async (request, user) => {
    const before = request.query.before === undefined ? undefined : validated(z.coerce.number().int().positive(), request.query.before);
    return (await worldCups.list(user.userId, request.query.archived === '1', before)).map(worldCupSummary);
  }));
  router.get('/mix', respond(async (_request, user) => {
    const preference = await worldCups.preference(user);
    if (preference.comparisons < 3) return null;
    const { context, excludeIds, excludeSongs } = await buildRecommendationInput(catalog, user);
    return recommendations.worldCupMix(context, excludeIds, excludeSongs, preference);
  }));
  router.post('/quick', respond(async (request, user) => worldCupView(await worldCups.createQuick(user, validated(quick, request.body))), 201));
  router.get('/:id', respond(async (request, user) => worldCupView(await worldCups.get(user.userId, id(request)))));
  router.post('/:id/action', respond(async (request, user) => {
    const input = validated(command, request.body);
    const cup = input.action === 'replace'
      ? await worldCups.replace(user.userId, id(request), input.revision, input.songId, input.replacementId)
      : await worldCups.change(user.userId, id(request), input);
    return worldCupView(cup);
  }));
  router.post('/:id/playlist', respond(async (request, user) => {
    const { size } = validated(z.object({ size: z.union([z.literal(4), z.literal(8), z.literal('all')]) }), request.body);
    return worldCups.export(user.userId, id(request), size);
  }, 201));
  return router;
}
