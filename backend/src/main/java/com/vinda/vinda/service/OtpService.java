package com.vinda.vinda.service;

/**
 * OTP sending service for phone verification (D-SEC-5).
 *
 * Primary implementation: WaOtpServiceImpl (WhatsApp via Meta template).
 * Fallback implementation: TwilioOtpServiceImpl (SMS when WA fails).
 */
public interface OtpService {

    /**
     * Sends OTP code to the given E.164 phone number.
     *
     * @param e164Phone Phone in E.164 format (+5491112345678)
     * @param otpCode 6-digit code (plaintext — not hashed)
     * @throws com.vinda.vinda.exception.InvalidEntityException if phone invalid or send fails
     */
    void sendOtp(String e164Phone, String otpCode);

    /**
     * Returns the name of this OTP provider for logging/debugging.
     * E.g., "WHATSAPP", "TWILIO_SMS"
     */
    String getProviderName();

    /**
     * Returns the channel name for API responses.
     * Alias for getProviderName() — same value, different semantic use.
     * E.g., "WHATSAPP", "SMS_FALLBACK"
     */
    default String getChannelName() {
        return getProviderName();
    }
}
