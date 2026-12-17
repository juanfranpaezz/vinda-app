// "use no memo" — opt-out the React Compiler from transforming this hook.
// The React Compiler (babel-plugin-react-compiler) transforms hooks it finds
// suspicious. This hook receives an inline object literal on every render, so
// the compiler flags it as a Rules-of-React violation (deps include object
// property accesses without the object itself). Under Strict Mode + lazy loading
// the compiler-transformed version can execute `useEffect` before React's
// internal dispatcher is ready, producing:
//   "Cannot read properties of null (reading 'useEffect')"
// Opt-out restores the plain runtime behaviour and eliminates the race.
// See: https://react.dev/learn/react-compiler#opting-out-components-and-hooks
"use no memo";

import { useEffect } from 'react';
import { useVindaAIContext } from '../components/vindaai/VindaAIContext';

/**
 * Hook to set the VINDA AI screen context when a page mounts.
 * The AI ChatModal will use this context to customize the greeting.
 *
 * Usage:
 *   useAIScreenContext({ screen: 'appointments', filter: 'upcoming' });
 */
export function useAIScreenContext(context) {
  const { setScreenContext } = useVindaAIContext();

  // Destructure stable primitive values as local variables so the exhaustive-deps
  // rule is satisfied without the React Compiler needing to track the object.
  // This also prevents stale-closure bugs when the caller passes an inline literal.
  const { screen, appointmentId, companyId, companyName, query } = context;

  useEffect(() => {
    setScreenContext(context);
    // Depend only on the primitive fields that actually change, not the object
    // reference (which is a new literal on every render from the call sites).
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [screen, appointmentId, companyId, companyName, query]);
}
