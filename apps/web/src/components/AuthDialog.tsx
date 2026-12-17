import { lockScroll } from '../lib/scrollLock';
import Link from 'next/link';
import { LEGAL_PATHS, MINIMUM_AGE } from '@shared/legal';
import { rememberConsent, clearPendingConsent } from '../lib/consent';
import { deleteAccount, recordConsent } from '../lib/api';
import { X } from 'lucide-react';
import { AnimatePresence, motion, useReducedMotion } from 'motion/react';
import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';

import { useSignIn } from '../auth/SignInContext';
import type { AccountApi } from '../hooks/useAccount';
import { useFocusTrap } from '../hooks/useFocusTrap';
import { isResolvingAccount } from '../lib/accountState';
import { motionTokens, spring } from '../motion';
import { ProfileSheet } from './ProfileSheet';

interface AuthDialogProps {
  readonly open: boolean;
  readonly account: AccountApi;
  readonly onClose: () => void;
}

/** Google's mark, inlined so the button never waits on a third-party request. */
function GoogleMark() {
  return (
    <svg viewBox="0 0 18 18" width="18" height="18" aria-hidden="true" focusable="false">
      <path fill="currentColor" d="M17.64 9.2c0-.64-.06-1.25-.16-1.84H9v3.48h4.84a4.14 4.14 0 0 1-1.8 2.72v2.26h2.92c1.7-1.57 2.68-3.88 2.68-6.62Z" />
      <path fill="currentColor" d="M9 18c2.43 0 4.47-.8 5.96-2.18l-2.92-2.26c-.8.54-1.84.86-3.04.86-2.34 0-4.32-1.58-5.03-3.7H.96v2.33A9 9 0 0 0 9 18Z" />
      <path fill="currentColor" d="M3.97 10.72a5.4 5.4 0 0 1 0-3.44V4.95H.96a9 9 0 0 0 0 8.1l3.01-2.33Z" />
      <path fill="currentColor" d="M9 3.58c1.32 0 2.5.45 3.44 1.35l2.58-2.58C13.46.9 11.43 0 9 0A9 9 0 0 0 .96 4.95l3.01 2.33C4.68 5.16 6.66 3.58 9 3.58Z" />
    </svg>
  );
}

/**
 * Sign in, and once signed in the account panel.
 *
 * Google is the only way in: Convex Auth owns the credentials, so this app never
 * holds a password. Whatever was liked or built as a guest follows the listener in.
 */
export function AuthDialog({ open, account, onClose }: AuthDialogProps) {
  const reduced = useReducedMotion();
  const signIn = useSignIn();
  const { profile } = account;
  const signedIn = profile !== null && !profile.isGuest;

  // A returning Google session is found a moment after the page loads. Until it is, offering "Continue with
  // Google" is wrong (they are signed in) and it then swaps for their profile; say "checking" instead.
  // If it is still unknown after a while (the profile cannot be reached), show the sign-in anyway.
  const resolvingNow = isResolvingAccount({ loading: signIn.loading, signedIn: signIn.signedIn, ready: account.ready, profile });
  const [gaveUp, setGaveUp] = useState(false);
  useEffect(() => {
    if (!open || !resolvingNow) {
      setGaveUp(false);
      return undefined;
    }
    const timer = window.setTimeout(() => setGaveUp(true), 8000);
    return () => window.clearTimeout(timer);
  }, [open, resolvingNow]);
  const resolving = resolvingNow && !gaveUp;
  // Convex holds a Google session but the profile has not come through yet: never offer to sign in again.
  const accountSlow = resolvingNow && gaveUp && signIn.signedIn;

  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [agreed, setAgreed] = useState(false);

  // Focus moves into the dialog on open, Tab stays inside it, and the opener gets focus back on close.
  const sheetRef = useRef<HTMLDivElement>(null);
  useFocusTrap(open, sheetRef);

  useEffect(() => {
    if (!open) return undefined;
    setError(null);
    setBusy(false);
    if (signIn.signedIn && (profile === null || profile.isGuest)) {
      void account.refresh();
    }
  }, [open, profile, signIn.signedIn, account]);

  useEffect(() => {
    if (!open) return undefined;
    const onKey = (event: KeyboardEvent): void => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  useEffect(() => {
    if (!open) return undefined;
    return lockScroll();
  }, [open]);

  const startGoogle = async (): Promise<void> => {
    if (busy || !agreed) return;
    rememberConsent();
    setBusy(true);
    setError(null);
    // signInWithGoogle() takes no signal, so a blocked popup or a broken redirect
    // can leave it neither resolving nor rejecting. Race it against a timeout so
    // the button always recovers instead of staying disabled until a reload.
    let timedOut = false;
    const timeout = new Promise<void>((resolve) => {
      window.setTimeout(() => {
        timedOut = true;
        resolve();
      }, 20000);
    });
    try {
      await Promise.race([signIn.signInWithGoogle(), timeout]);
      if (timedOut) {
        clearPendingConsent();
        setError("That's taking a while — try again.");
        setBusy(false);
      }
      // Otherwise the redirect back from Google re-mounts the app, so there is
      // nothing to close here on success; only a failure returns to this dialog.
    } catch {
      clearPendingConsent();
      setError('Google sign-in did not complete. Try again.');
      setBusy(false);
    }
  };

  const leave = async (): Promise<void> => {
    setBusy(true);
    try {
      await signIn.signOut();
      await account.startGuest();
      onClose();
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : 'Could not sign out.');
    } finally {
      setBusy(false);
    }
  };

  const enter = reduced ? { duration: motionTokens.duration.instant } : spring.sheet;

  return createPortal(
    <AnimatePresence>
      {open ? (
        <div className="cmdk-layer auth-layer" key="auth">
          <motion.div className="cmdk-scrim" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} transition={{ duration: motionTokens.duration.base }} onClick={onClose} />
          <motion.div
            ref={sheetRef}
            className="glass-sheet auth-sheet"
            role="dialog"
            aria-modal="true"
            aria-label={signedIn ? 'Your account' : 'Sign in'}
            initial={{ opacity: 0, y: 22, scale: 0.96 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 14, scale: 0.975 }}
            style={{ transformOrigin: 'top center' }}
            transition={enter}
          >
            <button type="button" className="sheet-close" onClick={onClose} aria-label="Close"><X size={16} aria-hidden="true" /></button>

            {signedIn ? (
              <div className="auth-body">
                <ProfileSheet
                  profile={profile}
                  onOpenPolicy={onClose}
                  onAgree={async () => { await recordConsent(); await account.refresh(); }}
                  onDelete={async () => {
                    await deleteAccount();
                    await signIn.signOut().catch(() => undefined);
                    await account.startGuest();
                    onClose();
                  }}
                  busy={busy}
                  error={error}
                  onSaveName={async (displayName) => {
                    setBusy(true);
                    setError(null);
                    try {
                      await account.rename(displayName);
                    } catch (caught) {
                      setError(caught instanceof Error ? caught.message : 'Could not save that name.');
                    } finally {
                      setBusy(false);
                    }
                  }}
                  onSignOut={async () => {
                    setBusy(true);
                    setError(null);
                    try {
                      await leave();
                    } catch (caught) {
                      setError(caught instanceof Error ? caught.message : 'Could not sign out.');
                      setBusy(false);
                    }
                  }}
                />
              </div>
            ) : resolving ? (
              <div className="auth-body" role="status" aria-live="polite">
                <h2>Checking your account…</h2>
                <p className="auth-lede">One moment. If you are signed in, your library comes up here.</p>
              </div>
            ) : accountSlow ? (
              <div className="auth-body" role="status" aria-live="polite">
                <h2>Your account is taking a moment</h2>
                <p className="auth-lede">You are signed in. Allegra keeps trying and your library appears here as soon as it loads.</p>
                <button
                  type="button"
                  className="btn-glass tactile-control auth-submit"
                  disabled={busy}
                  onClick={async () => {
                    setBusy(true);
                    await account.refresh();
                    setBusy(false);
                  }}
                >
                  {busy ? 'Trying…' : 'Try again'}
                </button>
              </div>
            ) : (
              <div className="auth-body">
                <h2>Keep your music</h2>
                <p className="auth-lede">
                  Sign in and everything you have liked, every playlist and your taste comes with you, on any device.
                  What you played as a guest on this device joins your library.
                </p>
                {signIn.available ? (
                  <>
                    <label className="consent-check">
                      <input type="checkbox" checked={agreed} onChange={(event) => setAgreed(event.target.checked)} />
                      <span>I am {MINIMUM_AGE} or older and agree to the <Link href={LEGAL_PATHS.terms} onClick={onClose}>Terms</Link> and <Link href={LEGAL_PATHS.privacy} onClick={onClose}>Privacy policy</Link>.</span>
                    </label>
                    <button
                      type="button"
                      className="btn-glass tactile-control auth-google"
                      onClick={() => void startGoogle()}
                      disabled={busy || signIn.loading || !agreed}
                    >
                      <GoogleMark />
                      <span>{busy ? 'Taking you to Google…' : 'Continue with Google'}</span>
                    </button>
                    {error ? <p className="auth-error" role="alert">{error}</p> : null}
                    <p className="auth-hint">You can keep listening as a guest — nothing is lost either way.</p>
                  </>
                ) : (
                  <p className="auth-hint">
                    Accounts are not switched on for this deployment yet. Everything still works as a guest on
                    this device.
                  </p>
                )}
              </div>
            )}
          </motion.div>
        </div>
      ) : null}
    </AnimatePresence>,
    document.body
  );
}
