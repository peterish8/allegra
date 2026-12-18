# MCP CONTRACT — the Allegra connector

> This is a **separate, additive surface**. It does not touch `docs/api-contract.md`, which stays
> frozen and browser-facing. This doc covers `POST /api/mcp` only — the endpoint an MCP client
> (ChatGPT, Claude, or any other MCP-compatible host) talks to. See
> `.planning/19-MCP-CONNECTOR-PLAN.md` for the design rationale.

Endpoint: `POST {API_BASE_URL}/api/mcp` — a stateless [Streamable HTTP](https://modelcontextprotocol.io)
MCP transport (`@modelcontextprotocol/sdk`). `GET`/`DELETE /api/mcp` return `405`; there is no session
to fetch or delete. Replies are plain `application/json` (the transport's JSON response mode), not
an SSE stream: every call is one request and one answer, so nothing holds a stream open.

## Statelessness

A fresh `McpServer` and transport are created for **every** HTTP request and torn down when it
closes (`src/mcp/server.ts`). Nothing about a caller is kept in memory between calls — every tool
re-reads the user fresh from Convex (or the in-memory store in local dev) on every single call,
never a snapshot taken earlier in the request. The catalog-only tools (`search_catalog`,
`get_lyrics`, `translate_lyrics`) skip that user read altogether, since they touch no listener data.
The SDK is imported once per function instance and reused.

## Authentication — OAuth 2.1, bearer tokens, never tool arguments

Checked against the [MCP authorization spec](https://modelcontextprotocol.io/specification/2025-06-18/basic/authorization):
the spec **requires** the bearer token in the `Authorization` HTTP header on every request
(`Authorization: Bearer <access-token>`), and explicitly forbids putting it in the URI query
string. An earlier version of this connector took the token as a plain tool argument instead —
that's fixed. A tool argument is worse than just being non-compliant: it puts the credential
inside the JSON-RPC payload the model itself constructs and reasons over, which means it can end
up in the model's own context, transcripts, and any logging the AI provider does on tool-call
arguments. The header never reaches the model at all.

`POST /api/mcp` verifies the bearer token **before** any JSON-RPC is parsed. Missing or invalid →
`401` with a `WWW-Authenticate` header that points the client to
`/.well-known/oauth-protected-resource/api/mcp`.

### Connecting

The listener approves an assistant on the web app's `/connect` page. `GET /api/oauth/authorize`
redirects there with a sealed `request`; the page reads it with `GET /api/oauth/request`, shows
which assistant is asking, where it will send them back and what it can do, asks them to sign in
with Google when accounts are on, and answers with `POST /api/oauth/approve` (`decision: 'allow' |
'deny'`) under their app session. Only an `http`/`https` redirect from that answer is followed.

To add it to Claude: Settings → Connectors → Add custom connector, URL `{API_BASE_URL}/api/mcp`,
then Connect and approve on `/connect`.

MCP hosts discover the authorization server from that protected-resource document, then use
`/.well-known/oauth-authorization-server` for the authorization, token, and registration endpoints.
The flow is OAuth 2.1 authorization code with S256 PKCE, RFC 8707 resource binding, and refresh-token
rotation. Dynamic registration registers every client as public: a request for `none`,
`client_secret_post` or `client_secret_basic` is accepted and answered as `none` with no secret
(RFC 7591 §3.2.1); any other method is refused. The token endpoint also reads `client_id` from an
HTTP Basic header and ignores the secret, for clients that send it that way. Registration allows HTTPS redirects or localhost
HTTP redirects; client-ID metadata documents are fetched with redirect, size, and private-address
guards. Authorization codes and refresh tokens are one-time and their spent-token ledger is durable
in Convex in production.

An issued access token is for this exact `/api/mcp` resource and this exact host. App session tokens,
codes, refresh tokens, and tokens minted for another host or resource are refused. A valid token
resolves to a `userId`, which every registered tool for that request closes over — each tool still
does its own fresh user read rather than trusting a request-start snapshot.

## Error shape

Every tool returns a normal MCP `CallToolResult`. On success: `{ content: [{ type: 'text', text:
'<JSON>' }] }`, compact (no indentation, since the assistant's model reads every byte) — the JSON is documented per tool below. On failure: the same shape with `isError:
true` and a user-facing sentence in `text` — never a stack trace, never a raw provider error (same
rule as the HTTP API). A tool never throws a protocol-level error for an expected failure
(not-found song, no available translation, or insufficient listening context); that discipline lives
in `withUser()` in `src/mcp/tools.ts`.
Auth failures are the one thing that short-circuits *before* any tool runs — see above.

## Tools

### Read-only

Every tool below also requires the `Authorization: Bearer <token>` header on the HTTP request — it
is never listed as a tool argument.

| Tool | Args | Returns |
|---|---|---|
| `get_taste_profile` | *(none)* | `{ topArtists, languages, signals, onboarded }` plus a private World Cup preference summary. The summary is empty when personalization is disabled |
| `get_listening_stats` | *(none)* | `{ totalPlaysLogged, playsLast7Days, minutesListenedLast7Days, distinctSongsLast30Days, topArtists, topLanguages, signals, onboarded }` |
| `search_catalog` | `query`, `limit?` (≤25), `artist?`, `language?`, `excludeVersions?` | `{ id, cupSongId?, title, artist, album?, duration, language?, artwork, version }[]` — no `streamUrl`, on purpose: an external AI has no reason to hold a playback URL. For a Gaana entry, use the additional `cupSongId` to prepare a Cup. With only `query`/`limit` the provider's order is kept; `artist`, `language` or `excludeVersions` re-rank by the match score and drop excluded versions. |
| `search_catalog_batch` | `queries` (1–50 of `{ queryId?, query?, title?, artist?, album? }`, each needs `query` or `title`), `language?`, `releaseYear?` (accepted, unused: the catalog has no release years), `excludeVersions?`, `limitPerQuery?` (1–5, default 3) | `{ total, matched, ambiguous, unmatched, error, results[] }`; one result per input query, in order: `{ queryId, status: 'matched' \| 'ambiguous' \| 'unmatched' \| 'error', best?, alternatives[] }`. A song is `{ id, cupSongId?, title, artist, album?, language?, duration (seconds), version, confidence }` with no artwork. Identical queries run once; at most 5 searches in flight; a provider failure only marks its own query `error`. `unmatched` means nothing scored above 0.62, so the tool never substitutes another song. Scoring and versions: `src/mcp/match.ts`. |
| `discover_music` | `category: 'top_songs'`, `country?` (two letters, default `IN`) | `{ category, country, source, chartUpdatedAt, fetchedAt, songs[] }`: the country's most-played chart (the `TopChartService` behind `GET /api/charts/top`, cached an hour). It is the only discovery category with real data behind it, so there are no "new releases" or "trending" categories. |
| `get_lyrics` | `songId`, `syncedOnly?` | `LyricsPayload` (`{ source, type, matchScore, matchReason, lines }`), same as `GET /api/lyrics` |
| `translate_lyrics` | `songId`, `targetLanguage?` (default `English`) | `{ lines, provider }` |
| `get_recommendations` | *(none)* | `{ reasoning, songs }` — same catalogue-and-taste engine as `GET /api/recommendations`, via the shared `buildRecommendationInput` helper |
| `list_playlists` | *(none)* | `{ id, name, description?, isPublic, songCount, createdAt }[]` — no song list; use `get_playlist` |
| `get_playlist` | `playlistId`, `offset?`, `limit?` (≤100, default 50) | The summary above plus `{ total, offset, songs, nextOffset? }`; a song the catalog can't resolve is `{ id, unavailable: true }` |
| `get_liked_songs` | `offset?`, `limit?` (≤100, default 50) | `{ total, offset, songs, nextOffset? }` |

Every playlist tool checks the playlist is in the caller's own library and otherwise answers
"Couldn't find that playlist." Tools carry MCP annotations: reads are `readOnlyHint` (the catalog, lyrics, translation and
recommendation tools are also `openWorldHint`, since they call outside providers), and
`delete_playlist`, `remove_song_from_playlist` and `remove_songs_from_playlist` are `destructiveHint`,
so hosts such as Claude ask the listener before running them. `search_catalog_batch` also has a
per-listener budget of 10 calls a minute (`src/mcp/tools.ts`).


### Music World Cup

| Tool | Args | Result |
| --- | --- | --- |
| `list_world_cups` | `archived?`, `before?` | The signed-in listener’s private Cup summaries. |
| `get_world_cup` | `tournamentId` | Participants, bracket, current battle, revision, and saved votes. |
| `get_world_cup_results` | `tournamentId` | The finished Cup’s podium, battles and votes. |
| `create_world_cup` | `name`, `description?`, `songIds`, `matchupMode: random \| ordered`, `seed?`, `roundNames?` | Prepare a private ready Cup from 8, 16, 32 or 64 unique catalog tracks. Return its browser path and initial matchups. |
| `submit_world_cup_vote` | `tournamentId`, `battleId`, `winningSongId`, `revision`, `userConfirmed: true` | Submit a listener’s explicitly selected winner to the current battle. Return the updated Cup. The client is responsible for obtaining that confirmation. |

### Write

| Tool | Args | Effect |
|---|---|---|
| `log_listen` | `songId`, `playedSeconds` (0–3600) | Runs the same `playWeight` → `applySignal` fold as the player's own `/api/me/taste/signal`. Returns the updated taste summary. |
| `record_feedback` | `songId`, `action: 'like' \| 'unlike' \| 'skip'` | `like`/`unlike` mirror `/api/me/liked` (mutates the liked list **and** the taste signal); `skip` is signal-only. Returns `{ songId, action, liked? }`. |
| `create_playlist` | `name`, `description?`, `isPublic?`, `songIds?` (≤500), `skipInvalid?` | Adds a playlist to the caller's library, private unless `isPublic: true`. With `songIds` the playlist and its songs are one library write, in the order given, repeats dropped (first kept). Any id that is not a valid song id refuses the whole call (nothing is created) unless `skipInvalid`. Returns the summary plus `path` (`/playlist/<id>`), `requested`, `added`, `duplicates`, `invalid`, `invalidIds?`, and `totalDurationSeconds`/`resolvedSongs` when the catalog could be read. |
| `update_playlist` | `playlistId`, `name?`, `description?`, `isPublic?` | Changes only the fields passed (at least one); an empty `description` clears it. |
| `add_songs_to_playlist` | `playlistId`, `songIds` (≤500), `position?: 'end' \| 'start' \| index` | One library write; songs already in the playlist and repeated ids are skipped, invalid ids reported. Returns the summary plus `requested`, `added`, `alreadyInPlaylist`, `duplicates`, `invalid`, `invalidIds?`. |
| `remove_songs_from_playlist` | `playlistId`, `songIds` (≤500) | Destructive. One write; removes only listed songs that are in the playlist. Returns the summary plus `removed` and `notFound[]`. |
| `reorder_playlist` | `playlistId`, `songIds`, `expectedSongCount?` | `songIds` must be exactly the current songs, each once; otherwise nothing changes and the error says what differs. One write. |
| `rename_playlist` | `playlistId`, `name`, `description?` | Mirrors `PATCH /api/libraries/:id`; an empty `description` clears it. Returns the summary. |
| `delete_playlist` | `playlistId` | Mirrors `DELETE /api/libraries/:id`. Returns `{ deleted: true, id, name }`. |
| `add_song_to_playlist` | `playlistId`, `songId` | Mirrors `POST /api/libraries/:id/songs`, including the `playlistAdd` taste signal on first add. Returns the summary. |
| `remove_song_from_playlist` | `playlistId`, `songId` | Mirrors `DELETE /api/libraries/:id/songs/:songId`; refuses a song that isn't in the playlist. Returns the summary. |
| `share_playlist` | `playlistId` | Mirrors `POST /api/libraries/:id/share` — creates or returns the existing share code, and makes the playlist public. Returns `{ code, path: '/shared/<code>' }`. |

Every write goes through `UserActions`, the same library operations the apps send, so it reaches the
listener's other devices (LuvLyrics included) through the normal library sync.

### Realtime playback

The connector uses Allegra Connect to reach an open app. Ordinary controls go to the active device
and carry the ownership epoch so a stale call cannot control a replacement device. Mutations
wait up to 4.5 seconds for a device acknowledgement. An unconfirmed command may still finish
on the device, so read state before retrying. The server does not update playback from the model's
description of what happened.

| Tool | Args | Returns |
|---|---|---|
| `list_devices` | *(none)* | The account's online devices plus the active device, including `deviceId`, name, kind, online/active status, playback availability and protocol version. |
| `get_now_playing` | *(none)* | `{ nowPlaying, device }`. Now playing includes the track, extrapolated position in seconds, device ID, playing, volume, shuffle and repeat. |
| `transfer_playback` | `deviceId` | Asks that device to take over through the normal Connect handoff. |
| `play`, `pause`, `next_track`, `previous_track` | *(none)* | Confirmed command ID and current playback state. |
| `seek` | `seconds` (nonnegative) | Confirmed command ID and current playback state. |
| `set_volume` | `volume` (0–1) | Confirmed command ID and current playback state. |
| `set_shuffle`, `set_repeat` | `enabled` (boolean), `mode` (`off` / `all` / `one`) respectively | Confirmed command ID and current playback state. |

Realtime tools require the listener to opt into playback control when approving the assistant. Reconnect to grant it to an existing assistant. Realtime tools use the bearer-bound account directly on Connect. They need no profile or catalog
lookup for device reads and transport controls.

| Realtime queue tool | Args | Effect |
|---|---|---|
| `get_queue` | *(none)* | Current track and ordered queue tracks with a zero-based `index` and cross-device `ref`. |
| `add_to_queue` | `songIds` (1–50), `position?` (`next` or `end`, default `end`) | Resolves the catalog in one batch and sends one command. |
| `remove_from_queue` | `index`, `ref` | Removes the matching item. Read the queue again if it has changed. |
| `move_in_queue` | `from`, `to`, `ref` | Moves the matching item to the destination index. |
| `clear_queue` | *(none)* | Clears queued songs. The current song continues. |
| `save_queue_as_playlist` | `name` | Copies the current queue into a private playlist through normal library sync and reports unsupported entries. |

Queue writes need an updated Allegra device (Connect protocol 3 or later). A device must
acknowledge the edit before the connector returns the refreshed queue.

| Play a selection | Args | Effect |
|---|---|---|
| `play_song` | One of `songId` or `query`, optional `artist` with a query | Plays a catalog song. Search uses the same version-aware matcher as batch search and asks for an ID if the match is ambiguous. |
| `play_playlist` | `playlistId`, optional `fromSongId`, `shuffle` | Plays a playlist in library order by default. |
| `play_liked_songs` | Optional `fromSongId`, `shuffle` | Plays your liked songs in library order by default. |
| `play_album` | `albumId`, optional `fromSongId`, `shuffle` | Plays the album tracks. |
| `play_artist` | `artist`, optional `fromSongId`, `shuffle` | Plays the artist's top tracks. |
| `play_mix` | Up to five `playlistIds` and five `artists`, optional `saveAs` | Builds one shuffled selection and optionally saves it privately after the target confirms playback. |
| `play_radio` | `songId` | Starts the seed song and queues radio suggestions. |

Playback selections include one current song and up to 50 upcoming tracks. The API resolves and
orders the selection before sending one `play_song` command to the active device.

## Not yet built (see the plan for why)

- `nudge_taste` — free-text taste correction ("more Anuv Jain lately")
- `set_home_feed` — write a personalized override that `/api/home` would prefer
- `blend_taste` — the two-user Duet/Blend feature built on `mergeTaste()`
- `generate_wrapped` — narrative monthly listening summary

## Rate limiting

`/api/mcp` has two per-instance buckets. The main one is keyed by a SHA-256 hash of the bearer
token, 120 requests per minute by default, because every Claude user arrives from the same few
Anthropic addresses and a per-IP bucket would let one busy user throttle the rest. A looser per-IP
ceiling (1,200 a minute) still caps a flood of different tokens. Inside a request,
`translate_lyrics` and `get_recommendations` share a per-listener budget of 20 calls a minute
(`src/mcp/throttle.ts`), since they spend shared provider quota. The limiters live in
[the Express app](../apps/api/src/app.ts). OAuth registration and token routes use the separate
auth/OAuth bucket.

## Origin and outbound metadata

MCP resource validation binds bearer tokens to the resource. The OAuth client metadata resolver
also makes an outbound HTTPS request for eligible URL client IDs. It refuses redirects and checks
resolved addresses before fetch. That DNS check is separate from the connection, and the body read
occurs after the current headers deadline. See [the OAuth client resolver](../apps/api/src/oauth/clients.ts)
and [the audit backlog](../audit/FIX-BACKLOG.md) for remaining work.

## Token lifetime

Access tokens last one hour. Refresh tokens last 30 days and rotate on every use; replaying a spent
refresh token fails. There is no manual revocation endpoint yet, so removing an existing connector
still requires its access token to expire and its refresh token to become unusable at its next rotation.
