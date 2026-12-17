import { Router, type Request, type Response } from 'express';

import type { Transport } from '@modelcontextprotocol/sdk/shared/transport.js';

import { publicOrigin, resourceMetadataUrl, verifyMcpAccess } from '../oauth/router.js';
import type { OAuthSigner } from '../oauth/tokens.js';
import type { AppServices } from '../services.js';

/**
 * The SDK (with zod) costs about 400 ms of CPU to load, and every cold start of the function paid
 * it although almost no request is an MCP call. Loaded on the first authorised call instead.
 */
let mcpModules: ReturnType<typeof importMcp> | null = null;

function importMcp() {
  return Promise.all([
    import('@modelcontextprotocol/sdk/server/mcp.js'),
    import('@modelcontextprotocol/sdk/server/streamableHttp.js'),
    import('./tools.js')
  ]).then(([{ McpServer }, { StreamableHTTPServerTransport }, { registerTools }]) => ({ McpServer, StreamableHTTPServerTransport, registerTools }));
}

/** Loaded once per warm instance; a failed load is retried on the next call rather than cached. */
function loadMcp(): ReturnType<typeof importMcp> {
  mcpModules ??= importMcp().catch((error: unknown) => {
    mcpModules = null;
    throw error;
  });
  return mcpModules;
}

function unauthorized(request: Request, response: Response, hadToken: boolean): void {
  // Per the MCP authorization spec: 401 with a WWW-Authenticate that points at the protected
  // resource metadata, which is how a client (ChatGPT, Claude…) discovers where to sign in.
  const metadata = resourceMetadataUrl(publicOrigin(request));
  const invalid = hadToken ? ', error="invalid_token"' : '';
  response.setHeader('WWW-Authenticate', `Bearer resource_metadata="${metadata}", scope="music"${invalid}`);
  response.status(401).json({ jsonrpc: '2.0', error: { code: -32001, message: 'Authorization required. Connect Allegra from your assistant to sign in.' }, id: null });
}

/**
 * Mounts a stateless MCP endpoint at `POST /mcp`. Stateless by construction: a fresh McpServer
 * and transport are built for every request and torn down when it closes, so nothing about a
 * caller survives between calls — every tool re-reads the user fresh from Convex on its own
 * (see `.planning/19-MCP-CONNECTOR-PLAN.md` and `docs/mcp-contract.md`).
 *
 * Auth is an OAuth access token this API issued for exactly this endpoint (see oauth/router.ts),
 * in the `Authorization` header — verified once per HTTP request, here, never taken from a tool
 * argument. App session tokens and tokens for any other resource are refused (no passthrough).
 */
export function mcpRouter(services: AppServices, signer: OAuthSigner): Router {
  const router = Router();

  router.post('/mcp', async (request, response) => {
    const verified = verifyMcpAccess(signer, request);
    if (!verified) {
      unauthorized(request, response, Boolean(request.header('authorization')));
      return;
    }

    try {
      const { McpServer, StreamableHTTPServerTransport, registerTools } = await loadMcp();
      const server = new McpServer({ name: 'allegra', version: '1.1.0' });
      registerTools(server, services, verified.userId, verified.canControlPlayback);
      // Omitting sessionIdGenerator (rather than setting it to `undefined`) is what puts the
      // transport in stateless mode; the SDK's own optional-callback types collide with this
      // project's `exactOptionalPropertyTypes`, hence the cast on connect().
      // enableJsonResponse: every answer is one plain JSON body instead of an SSE stream, so the
      // function returns as soon as the tool does and never holds a connection open.
      const transport = new StreamableHTTPServerTransport({ enableJsonResponse: true });
      // Registered before handling: a JSON answer can finish (and close) inside handleRequest.
      response.on('close', () => {
        void transport.close();
        void server.close();
      });
      await server.connect(transport as unknown as Transport);
      await transport.handleRequest(request, response, request.body);
    } catch (error) {
      request.log?.error({ err: error }, 'mcp request failed');
      if (!response.headersSent) {
        response.status(500).json({ jsonrpc: '2.0', error: { code: -32603, message: 'Internal server error' }, id: null });
      }
    }
  });

  const methodNotAllowed = (_request: Request, response: Response): void => {
    response.status(405).json({ jsonrpc: '2.0', error: { code: -32000, message: 'Method not allowed. This is a stateless MCP endpoint — POST only.' }, id: null });
  };
  router.get('/mcp', methodNotAllowed);
  router.delete('/mcp', methodNotAllowed);

  return router;
}
