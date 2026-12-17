import { useState, useEffect } from 'react';
import * as SecureStore from 'expo-secure-store';

const ONBOARDING_KEY = 'vinda_has_seen_onboarding_v1';

interface UseOnboardingReturn {
  /** null = still loading from storage */
  hasSeenOnboarding: boolean | null;
  markOnboardingDone: () => Promise<void>;
}

export function useOnboarding(): UseOnboardingReturn {
  const [hasSeenOnboarding, setHasSeenOnboarding] = useState<boolean | null>(null);

  useEffect(() => {
    SecureStore.getItemAsync(ONBOARDING_KEY)
      .then((value) => {
        setHasSeenOnboarding(value === 'true');
      })
      .catch(() => {
        // On storage error, assume already seen to avoid blocking the user
        setHasSeenOnboarding(true);
      });
  }, []);

  const markOnboardingDone = async (): Promise<void> => {
    try {
      await SecureStore.setItemAsync(ONBOARDING_KEY, 'true');
    } finally {
      // Update state regardless of storage success
      setHasSeenOnboarding(true);
    }
  };

  return { hasSeenOnboarding, markOnboardingDone };
}
