import axios from 'axios';

const API_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080';

/**
 * Consumer auth API client.
 * Endpoints per Batch 2 backend (AuthController lines 1085-1164).
 */
export const consumerAuthAPI = {
  /**
   * Start consumer registration — sends OTP to phone via WhatsApp.
   * @param {string} email - Consumer's email address
   * @param {string} phone - E.164 format (e.g., +5491112345678)
   * @param {string} fullName - Consumer's full name
   * @returns {Promise<{otpSentChannel: string, expiresInSeconds: number}>}
   */
  // URL + email field fix per pentest BP-01 2026-04-20 (consumer onboarding 401 in prod)
  // Backend DTO: {email, phone, fullName, acceptedTosVersion, acceptedPrivacyVersion}
  // OR-07 2026-04-24: added consent version params for Ley 25.326 Art 5.2 server-side capture
  async registerStart(email, fullName, phone, acceptedTosVersion, acceptedPrivacyVersion) {
    const response = await axios.post(`${API_URL}/api/auth/consumer-register`, {
      email,
      phone,
      fullName,
      acceptedTosVersion,
      acceptedPrivacyVersion,
    });
    return response.data;
  },

  /**
   * Verify OTP and get JWT token.
   * @param {string} phone - E.164 format
   * @param {string} otpCode - 6-digit code
   * @returns {Promise<{token: string, refreshToken: string, userId: number, role: string}>}
   */
  async verifyOtp(phone, otpCode) {
    const response = await axios.post(`${API_URL}/api/auth/consumer-verify-otp`, {
      phone,
      otpCode,
    });
    return response.data;
  },
};

export default consumerAuthAPI;
