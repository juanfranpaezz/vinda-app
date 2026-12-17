package com.vinda.vinda.service.impl;

import com.vinda.vinda.service.OtpService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

/**
 * Fallback OTP service via Twilio SMS (D-SEC-5).
 *
 * STUB implementation for Worker-E: logs OTP instead of sending.
 * Real implementation (future): Twilio REST API call with SMS template.
 *
 * Cost: ~ARS 50/SMS per 2026-04-19 estimates.
 * Used only when WaOtpServiceImpl fails (e.g., consumer never messaged VINDA WA before).
 *
 * @Order(2) = fallback bean (lower priority than WaOtpServiceImpl).
 */
@Slf4j
@Service
@Order(2)
@ConditionalOnProperty(name = "otp.provider.twilio.enabled", havingValue = "true", matchIfMissing = false)
public class TwilioOtpServiceImpl implements OtpService {

    @Override
    public void sendOtp(String e164Phone, String otpCode) {
        // Stub: log warning (Twilio not yet integrated for Worker-E).
        // Real implementation: TwilioRestClient.sendMessage(to: e164Phone, body: "Tu código VINDA: {otpCode}").
        log.warn("[TWILIO-STUB] Would SMS phone {} with code {} (Twilio not integrated — stub mode)",
                maskPhoneForLog(e164Phone), otpCode);
        // TODO (future): Twilio REST API integration
        // Env vars needed: TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN, TWILIO_FROM_PHONE
    }

    @Override
    public String getProviderName() {
        return "TWILIO_SMS";
    }

    @Override
    public String getChannelName() {
        return "SMS_FALLBACK";
    }

    private String maskPhoneForLog(String phone) {
        if (phone == null || phone.length() < 8) {
            return "***";
        }
        String prefix = phone.substring(0, Math.min(4, phone.length() - 4));
        String suffix = phone.substring(phone.length() - 4);
        return prefix + "***" + suffix;
    }
}
