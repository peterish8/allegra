import { useEffect } from 'react';
import { useAccount } from '../../services/account/AccountProvider';
import { useQuickPicksStore } from '../../store/quickPicksStore';
export function useSavedQuickPicks() {
  const account = useAccount();
  const scope = account.loading ? null : account.signedIn ? account.profile?.userId ?? null : 'guest';
  const entry = useQuickPicksStore(s => scope ? s.entries[scope] : undefined);
  useEffect(() => { if (scope) useQuickPicksStore.getState().hydrate(scope); }, [scope]);
  return { scope, entry };
}
