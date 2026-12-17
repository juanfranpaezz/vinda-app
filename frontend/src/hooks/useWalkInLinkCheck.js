import { useState, useEffect, useCallback } from 'react';
import { getWalkInMatches } from '../services/api/walkInAPI';

const STORAGE_KEY = 'vinda_walkin_link_checked';

const useWalkInLinkCheck = (isAuthenticated, isClient) => {
  const [showLinkModal, setShowLinkModal] = useState(false);
  const [hasMatches, setHasMatches] = useState(false);

  useEffect(() => {
    if (!isAuthenticated || !isClient) return;

    // sessionStorage.getItem can throw in strict privacy mode — defensive try.
    let alreadyChecked = null;
    try {
      alreadyChecked = sessionStorage.getItem(STORAGE_KEY);
    } catch {
      // Treat as "not yet checked" — feature still works, just runs once per session
    }
    if (alreadyChecked) return;

    // F05: cancelled flag drops stale results if effect cleanup fires before fetch resolves
    let cancelled = false;

    const checkMatches = async () => {
      try {
        // F15 FIX: walkInAPI uses `api.get` which already returns r.data (unwrapped body).
        // Previously `res.data` was always undefined → matches always [] → modal NEVER shown.
        // Walk-in-link feature was silently broken since the migration to `api` helper.
        const res = await getWalkInMatches();
        if (cancelled) return;
        // Backend returns either the array directly OR { matches: [...] } — accept both.
        const matches = Array.isArray(res) ? res : (res?.matches || res?.data || []);
        if (matches.length > 0) {
          setHasMatches(true);
          setShowLinkModal(true);
        }
      } catch {
        // silently fail — walk-in linking is opportunistic, not critical
      } finally {
        try {
          sessionStorage.setItem(STORAGE_KEY, 'true');
        } catch {
          // sessionStorage may be blocked — accept the cost of re-asking next page-load
        }
      }
    };

    const timer = setTimeout(checkMatches, 2000);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [isAuthenticated, isClient]);

  const closeLinkModal = useCallback(() => {
    setShowLinkModal(false);
  }, []);

  return { showLinkModal, hasMatches, closeLinkModal };
};

export default useWalkInLinkCheck;
