/**
 * usePhoneBanner — manages the post-Google OAuth phone number banner.
 *
 * Shows when:
 * 1. User is authenticated (CLIENT role)
 * 2. User has no phone number set in their profile
 * 3. Banner was not dismissed in the last 7 days
 *
 * Phone is sourced from the client profile API.
 * Dismissal is persisted in SecureStore with 7-day cooldown.
 */
import { useCallback, useEffect, useState } from 'react';
import { clientAPI } from '../services/api/clientAPI';
import { secureStorage } from '../services/storage/secureStorage';
import { useAuth } from '../state/AuthContext';

const SEVEN_DAYS_MS = 7 * 24 * 60 * 60 * 1000;

export function usePhoneBanner() {
  const { isAuthenticated, user } = useAuth();
  const [showBanner, setShowBanner] = useState(false);

  useEffect(() => {
    if (!isAuthenticated || user?.role !== 'CLIENT') return;
    checkShouldShow();
  }, [isAuthenticated, user]);

  async function checkShouldShow() {
    try {
      // Check cooldown
      const dismissedAt = await secureStorage.getPhoneBannerDismissedAt();
      if (dismissedAt) {
        const elapsed = Date.now() - parseInt(dismissedAt, 10);
        if (elapsed < SEVEN_DAYS_MS) return;
      }

      // Check if user has phone
      const profile = await clientAPI.getProfile();
      const hasPhone = profile.phone && profile.phone.trim().length > 0;
      if (!hasPhone) {
        setShowBanner(true);
      }
    } catch {
      // If profile check fails, don't show banner — don't block the user
    }
  }

  const dismiss = useCallback(async () => {
    await secureStorage.setPhoneBannerDismissedAt(String(Date.now()));
    setShowBanner(false);
  }, []);

  const savePhone = useCallback(async (phone: string) => {
    // Get current profile to preserve other fields
    const profile = await clientAPI.getProfile();
    await clientAPI.updateProfile({
      fullName: profile.fullName,
      phone,
    });
    setShowBanner(false);
    // No dismissal timestamp needed — phone is now set
  }, []);

  return { showBanner, dismiss, savePhone };
}
