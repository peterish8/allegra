import { LogIn, ShieldCheck } from 'lucide-react';
import { motion } from 'motion/react';
import Link from 'next/link';
import { useEffect, useState } from 'react';

import { answerAssistantConnect, ApiError, getAssistantConnectRequest, type AssistantConnectRequest } from '../lib/api';
import { safeRedirect, sealedRequestFrom } from '../lib/assistantConnect';
import { paths } from '../lib/routes';
import { pageVariants } from '../motion';
import { TactileButton } from './ui';

type PageState =
  | { readonly kind: 'loading' }
  | { readonly kind: 'ok'; readonly details: AssistantConnectRequest }
  | { readonly kind: 'expired' | 'missing' }
  | { readonly kind: 'network'; readonly message: string }
  | { readonly kind: 'leaving'; readonly allowed: boolean };

/** What a connected assistant can do, in the order a listener cares about. Matches the MCP tools. */
const CAN_DO = [
  'See your playlists, liked songs, taste and listening stats',
  'Make, rename and delete playlists, and add or remove songs',
  'Like songs and share playlists you ask it to',
  'Search songs and read lyrics'
] as const;

/**
 * `/connect`: the consent step of the MCP OAuth flow (docs/mcp-contract.md). An assistant such as
 * Claude sends the listener here from `/api/oauth/authorize`; they sign in with Google, see who is
 * asking and what it can do, and Allow or Deny. Either answer sends the browser back to the
 * assistant. Nothing is kept here: the request travels sealed in the address.
 */
export function ConnectAssistantPage({ signedIn, resolving, onSignIn }: { readonly signedIn: boolean; readonly resolving: boolean; readonly onSignIn: () => void }) {
  const [sealed] = useState(() => (typeof window === 'undefined' ? null : sealedRequestFrom(window.location.search)));
  const [state, setState] = useState<PageState>(() => (sealed ? { kind: 'loading' } : { kind: 'missing' }));
  const [busy, setBusy] = useState(false);
  const [approvePlayback, setApprovePlayback] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (!sealed) return undefined;
    const controller = new AbortController();
    setState({ kind: 'loading' });
    getAssistantConnectRequest(sealed, controller.signal)
      .then((details) => setState({ kind: 'ok', details }))
      .catch((failure: unknown) => {
        if (controller.signal.aborted) return;
        if (failure instanceof ApiError && failure.status === 400) setState({ kind: 'expired' });
        else setState({ kind: 'network', message: failure instanceof Error ? failure.message : 'That did not load.' });
      });
    return () => controller.abort();
  }, [sealed, attempt]);

  const answer = async (decision: 'allow' | 'deny'): Promise<void> => {
    if (busy || !sealed) return;
    setBusy(true);
    setError(null);
    try {
      const { redirectTo } = await answerAssistantConnect(sealed, decision, approvePlayback);
      const target = safeRedirect(redirectTo);
      if (!target) throw new Error('That connection request is not valid. Start again from your assistant.');
      setState({ kind: 'leaving', allowed: decision === 'allow' });
      window.location.assign(target);
    } catch (failure) {
      if (failure instanceof ApiError && failure.status === 400) setState({ kind: 'expired' });
      else setError(failure instanceof Error ? failure.message : 'That did not work. Try again.');
      setBusy(false);
    }
  };

  return (
    <motion.section className="blend-join connect-assistant" aria-labelledby="connect-title" variants={pageVariants} initial="hidden" animate="visible">
      {state.kind === 'loading' || (state.kind === 'ok' && resolving) ? (
        <div className="blend-join__card" aria-busy="true">
          <span className="skeleton-line skeleton-line-long" />
          <span className="skeleton-line skeleton-line-short" />
          <h1 id="connect-title" className="sr-only">Loading the connection request</h1>
        </div>
      ) : state.kind === 'ok' ? (
        <div className="blend-join__card connect-assistant__card">
          <ShieldCheck size={36} strokeWidth={1.6} aria-hidden="true" className="connect-assistant__icon" />
          <h1 id="connect-title">{state.details.clientName} wants to use your Allegra account</h1>
          <ul className="connect-assistant__list">
            {CAN_DO.map((line) => <li key={line}>{line}</li>)}
          </ul>
          <p className="connect-assistant__fine">
            It can only access your Allegra account. It never sees your Google password. After you answer, you go back to{' '}
            <strong>{state.details.redirectHost}</strong>{state.details.localRedirect ? ', an app on this computer' : ''}.
            {state.details.clientId ? <> The app says it is <span className="connect-assistant__id">{state.details.clientId}</span>.</> : null}
          </p>
          <label className="connect-assistant__fine">
            <input type="checkbox" checked={approvePlayback} disabled={busy} onChange={(event) => setApprovePlayback(event.target.checked)} />
            {' '}Allow this assistant to see and control playback, devices, and the queue
          </label>
          {signedIn || !state.details.requiresAccount ? (
            <div className="blend-join__actions">
              <TactileButton variant="accent" disabled={busy} aria-busy={busy || undefined} onClick={() => void answer('allow')}>{busy ? 'Connecting…' : 'Allow'}</TactileButton>
              <TactileButton variant="ghost" disabled={busy} onClick={() => void answer('deny')}>Deny</TactileButton>
            </div>
          ) : (
            <div className="blend-join__actions">
              <TactileButton variant="accent" icon={LogIn} onClick={onSignIn}>Sign in with Google to continue</TactileButton>
            </div>
          )}
          {error ? <p className="blend-sheet__error" role="alert">{error}</p> : null}
        </div>
      ) : state.kind === 'leaving' ? (
        <div className="state-card" role="status">
          <h1 id="connect-title" className="blend-join__stop-title">{state.allowed ? 'Connected' : 'Not connected'}</h1>
          <p>Taking you back to your assistant…</p>
        </div>
      ) : state.kind === 'network' ? (
        <div className="state-card" role="alert">
          <h1 id="connect-title" className="blend-join__stop-title">That did not load</h1>
          <p>{state.message}</p>
          <TactileButton variant="accent" onClick={() => setAttempt((count) => count + 1)}>Try again</TactileButton>
        </div>
      ) : (
        <div className="state-card">
          <h1 id="connect-title" className="blend-join__stop-title">{state.kind === 'expired' ? 'Request expired' : 'Nothing to connect'}</h1>
          <p>{state.kind === 'expired' ? 'This connection request is too old. Start connecting again from your assistant.' : 'Open this page from your assistant, such as Claude, when you add Allegra as a connector.'}</p>
          <Link className="import-link" href={paths.home}>Go to Allegra</Link>
        </div>
      )}
    </motion.section>
  );
}
