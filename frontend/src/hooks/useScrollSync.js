import { useCallback, useRef, useEffect } from 'react';

/**
 * Hook for synchronized scrolling between two containers
 */
export const useScrollSync = (ref1, ref2) => {
  const isScrollingRef = useRef(false);
  const rafIdRef = useRef(null);

  const syncScrollFromDays = useCallback((e) => {
    if (isScrollingRef.current) return;
    isScrollingRef.current = true;
    
    if (ref1.current) {
      ref1.current.scrollTop = e.target.scrollTop;
    }
    
    if (rafIdRef.current) {
      cancelAnimationFrame(rafIdRef.current);
    }
    
    rafIdRef.current = requestAnimationFrame(() => {
      isScrollingRef.current = false;
      rafIdRef.current = null;
    });
  }, [ref1]);

  const syncScrollFromTimeLabels = useCallback((e) => {
    if (isScrollingRef.current) return;
    isScrollingRef.current = true;
    
    if (ref2.current) {
      ref2.current.scrollTop = e.target.scrollTop;
    }
    
    if (rafIdRef.current) {
      cancelAnimationFrame(rafIdRef.current);
    }
    
    rafIdRef.current = requestAnimationFrame(() => {
      isScrollingRef.current = false;
      rafIdRef.current = null;
    });
  }, [ref2]);

  // Cleanup on unmount
  useEffect(() => {
    return () => {
      if (rafIdRef.current) {
        cancelAnimationFrame(rafIdRef.current);
      }
    };
  }, []);

  return { syncScrollFromDays, syncScrollFromTimeLabels };
};

