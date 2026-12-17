import * as SecureStore from 'expo-secure-store';
import {
  AUTH_TOKEN_KEY,
  REFRESH_TOKEN_KEY,
  USER_DATA_KEY,
  PENDING_FRIEND_INVITE_KEY,
  PUSH_TOKEN_KEY,
  CURRENT_COMPANY_KEY,
  PHONE_BANNER_DISMISSED_KEY,
  ACCOUNT_DELETE_SCHEDULED_AT_KEY,
} from '../../utils/constants';

export const secureStorage = {
  async getToken(): Promise<string | null> {
    return SecureStore.getItemAsync(AUTH_TOKEN_KEY);
  },

  async setToken(token: string): Promise<void> {
    await SecureStore.setItemAsync(AUTH_TOKEN_KEY, token);
  },

  async getRefreshToken(): Promise<string | null> {
    return SecureStore.getItemAsync(REFRESH_TOKEN_KEY);
  },

  async setRefreshToken(token: string): Promise<void> {
    await SecureStore.setItemAsync(REFRESH_TOKEN_KEY, token);
  },

  async getUserData(): Promise<string | null> {
    return SecureStore.getItemAsync(USER_DATA_KEY);
  },

  async setUserData(data: string): Promise<void> {
    await SecureStore.setItemAsync(USER_DATA_KEY, data);
  },

  async getPushToken(): Promise<string | null> {
    return SecureStore.getItemAsync(PUSH_TOKEN_KEY);
  },

  async setPushToken(token: string): Promise<void> {
    await SecureStore.setItemAsync(PUSH_TOKEN_KEY, token);
  },

  async clearAll(): Promise<void> {
    await Promise.allSettled([
      SecureStore.deleteItemAsync(AUTH_TOKEN_KEY),
      SecureStore.deleteItemAsync(REFRESH_TOKEN_KEY),
      SecureStore.deleteItemAsync(USER_DATA_KEY),
      SecureStore.deleteItemAsync(PENDING_FRIEND_INVITE_KEY),
      SecureStore.deleteItemAsync(PUSH_TOKEN_KEY),
      SecureStore.deleteItemAsync(CURRENT_COMPANY_KEY),
      // WAVE-B7 fix CAT08-03: clear pending-deletion timestamp on logout to avoid stale UI
      SecureStore.deleteItemAsync(ACCOUNT_DELETE_SCHEDULED_AT_KEY),
    ]);
  },

  async getPendingFriendInvite(): Promise<string | null> {
    return SecureStore.getItemAsync(PENDING_FRIEND_INVITE_KEY);
  },

  async setPendingFriendInvite(token: string): Promise<void> {
    await SecureStore.setItemAsync(PENDING_FRIEND_INVITE_KEY, token);
  },

  async clearPendingFriendInvite(): Promise<void> {
    await SecureStore.deleteItemAsync(PENDING_FRIEND_INVITE_KEY);
  },

  async getCurrentCompany(): Promise<string | null> {
    return SecureStore.getItemAsync(CURRENT_COMPANY_KEY);
  },

  async setCurrentCompany(data: string): Promise<void> {
    await SecureStore.setItemAsync(CURRENT_COMPANY_KEY, data);
  },

  async clearCurrentCompany(): Promise<void> {
    await SecureStore.deleteItemAsync(CURRENT_COMPANY_KEY);
  },

  /** Phone banner dismissal (7-day cooldown post Google OAuth login) */
  async getPhoneBannerDismissedAt(): Promise<string | null> {
    return SecureStore.getItemAsync(PHONE_BANNER_DISMISSED_KEY);
  },

  async setPhoneBannerDismissedAt(timestamp: string): Promise<void> {
    await SecureStore.setItemAsync(PHONE_BANNER_DISMISSED_KEY, timestamp);
  },

  async clearPhoneBannerDismissedAt(): Promise<void> {
    await SecureStore.deleteItemAsync(PHONE_BANNER_DISMISSED_KEY);
  },

  // WAVE-B7 fix CAT08-03 (audit 2026-04-25): Ley 25.326 Art 16 grace-period state.
  // Stored locally so the app can render the deletion banner across launches without
  // adding a new GET endpoint. Server remains source of truth on actual deletion date.
  async getAccountDeleteScheduledAt(): Promise<string | null> {
    return SecureStore.getItemAsync(ACCOUNT_DELETE_SCHEDULED_AT_KEY);
  },

  async setAccountDeleteScheduledAt(isoTimestamp: string): Promise<void> {
    await SecureStore.setItemAsync(ACCOUNT_DELETE_SCHEDULED_AT_KEY, isoTimestamp);
  },

  async clearAccountDeleteScheduledAt(): Promise<void> {
    await SecureStore.deleteItemAsync(ACCOUNT_DELETE_SCHEDULED_AT_KEY);
  },
};
