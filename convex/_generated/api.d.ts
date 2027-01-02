/* eslint-disable */
/**
 * Generated `api` utility.
 *
 * THIS CODE IS AUTOMATICALLY GENERATED.
 *
 * To regenerate, run `npx convex dev`.
 * @module
 */

import type * as account from "../account.js";
import type * as auth from "../auth.js";
import type * as authRedirect from "../authRedirect.js";
import type * as blends from "../blends.js";
import type * as connect from "../connect.js";
import type * as covers from "../covers.js";
import type * as crons from "../crons.js";
import type * as faces from "../faces.js";
import type * as friends from "../friends.js";
import type * as http from "../http.js";
import type * as knocks from "../knocks.js";
import type * as library from "../library.js";
import type * as liveUser from "../liveUser.js";
import type * as luvLink from "../luvLink.js";
import type * as moments from "../moments.js";
import type * as nearby from "../nearby.js";
import type * as oauth from "../oauth.js";
import type * as profiles from "../profiles.js";
import type * as relations from "../relations.js";
import type * as reports from "../reports.js";
import type * as retention from "../retention.js";
import type * as savedRooms from "../savedRooms.js";
import type * as shares from "../shares.js";
import type * as spotify from "../spotify.js";
import type * as spotifyCron from "../spotifyCron.js";
import type * as taste from "../taste.js";
import type * as transfers from "../transfers.js";
import type * as verifiedLyrics from "../verifiedLyrics.js";
import type * as worldCup from "../worldCup.js";

/**
 * A utility for referencing Convex functions in your app's API.
 *
 * Usage:
 * ```js
 * const myFunctionReference = api.myModule.myFunction;
 * ```
 */
import type {
  ApiFromModules,
  FilterApi,
  FunctionReference,
} from "convex/server";

declare const fullApi: ApiFromModules<{
  account: typeof account;
  auth: typeof auth;
  authRedirect: typeof authRedirect;
  blends: typeof blends;
  connect: typeof connect;
  covers: typeof covers;
  crons: typeof crons;
  faces: typeof faces;
  friends: typeof friends;
  http: typeof http;
  knocks: typeof knocks;
  library: typeof library;
  liveUser: typeof liveUser;
  luvLink: typeof luvLink;
  moments: typeof moments;
  nearby: typeof nearby;
  oauth: typeof oauth;
  profiles: typeof profiles;
  relations: typeof relations;
  reports: typeof reports;
  retention: typeof retention;
  savedRooms: typeof savedRooms;
  shares: typeof shares;
  spotify: typeof spotify;
  spotifyCron: typeof spotifyCron;
  taste: typeof taste;
  transfers: typeof transfers;
  verifiedLyrics: typeof verifiedLyrics;
  worldCup: typeof worldCup;
}>;
export declare const api: FilterApi<
  typeof fullApi,
  FunctionReference<any, "public">
>;

/**
 * A utility for referencing Convex functions in your app's internal API.
 *
 * Usage:
 * ```js
 * const myFunctionReference = internal.myModule.myFunction;
 * ```
 */
export declare const internal: FilterApi<
  typeof fullApi,
  FunctionReference<any, "internal">
>;

export declare const components: {
  presence: import("@convex-dev/presence/_generated/component.js").ComponentApi<"presence">;
  rateLimiter: import("@convex-dev/rate-limiter/_generated/component.js").ComponentApi<"rateLimiter">;
};
