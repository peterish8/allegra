import { httpRouter } from 'convex/server';

import { auth } from './auth';
import { cancelTransfer, receiveTransfer, sendTransfer } from './transfers';

/** Convex Auth's OAuth callback and token endpoints. Without these, Google sign-in has nowhere to land. */
const http = httpRouter();
auth.addHttpRoutes(http);

// Move to a new phone (convex/transfers.ts). POST only: the transfer id never appears in a URL.
http.route({ path: '/transfer/send', method: 'POST', handler: sendTransfer });
http.route({ path: '/transfer/receive', method: 'POST', handler: receiveTransfer });
http.route({ path: '/transfer/cancel', method: 'POST', handler: cancelTransfer });

export default http;
