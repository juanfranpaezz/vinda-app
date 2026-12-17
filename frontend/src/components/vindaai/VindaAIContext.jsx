import React, { createContext, useContext, useState, useCallback, useMemo } from 'react';

/**
 * Context for passing screen-aware information to the VINDA AI chat.
 * Each page sets its context on mount; the ChatModal reads it for greeting customization.
 *
 * Shape: { screen: string, appointmentId?, query?, companyId?, companyName?, filter? }
 */

const VindaAIContext = createContext({
  screenContext: { screen: 'home' },
  setScreenContext: () => {},
});

export function VindaAIContextProvider({ children }) {
  const [screenContext, setScreenContextState] = useState({ screen: 'home' });

  const setScreenContext = useCallback((ctx) => {
    setScreenContextState(ctx);
  }, []);

  const value = useMemo(
    () => ({ screenContext, setScreenContext }),
    [screenContext, setScreenContext],
  );

  return (
    <VindaAIContext.Provider value={value}>
      {children}
    </VindaAIContext.Provider>
  );
}

export function useVindaAIContext() {
  return useContext(VindaAIContext);
}

export default VindaAIContext;
