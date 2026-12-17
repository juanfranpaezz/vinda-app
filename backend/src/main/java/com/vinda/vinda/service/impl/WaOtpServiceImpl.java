package com.vinda.vinda.service.impl;

import com.vinda.vinda.service.OtpService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

/**
 * Primary OTP service via WhatsApp Meta authentication template (D-SEC-5).
 *
 * STUB implementation for Worker-E: logs OTP clearly instead of sending.
 * Real implementation (Batch 3 Worker-G) will call WhatsAppMessageService
 * with template "vinda_otp_consumer" (registered in Meta Console by CEO-B5).
 *
 * Rate-limit: handled in ConsumerAuthServiceImpl (MF-1: 3 OTP/phone/hour).
 *
 * @Order(1) = primary bean when both WaOtpServiceImpl + TwilioOtpServiceImpl exist.
 */
@Slf4j
@Service
@Order(1)
@ConditionalOnProperty(name = "otp.provider.wa.enabled", havingValue = "true", matchIfMissing = true)
public class WaOtpServiceImpl implements OtpService {

    @Override
    public void sendOtp(String e164Phone, String otpCode) {
        // D-SEC-5 stub: log OTP clearly for Worker-E testing.
        // Real implementation (Worker-G Batch 3): whatsAppMessageService.sendTemplateMessage(...).
        log.info("[OTP-STUB] Phone: {} Code: {} (WhatsApp template vinda_otp_consumer — not sent yet, stub mode)",
                maskPhoneForLog(e164Phone), otpCode);
        // TODO (Worker-G Batch 3): replace with real WhatsApp template send via WhatsAppMessageService
        // Template name: "vinda_otp_consumer" (registered by CEO per WA_TEMPLATES_META_2026-04-19.md)
        // Variables: {{1}} = otpCode
    }

    @Override
    public String getProviderName() {
        return "WHATSAPP";
    }

    @Override
    public String getChannelName() {
        return "WHATSAPP";
    }

    /**
     * Masks phone for logging (PII protection).
     * +5491112345678 → +549***5678
     */
    private String maskPhoneForLog(String phone) {
        if (phone == null || phone.length() < 8) {
            return "***";
        }
        String prefix = phone.substring(0, Math.min(4, phone.length() - 4));
        String suffix = phone.substring(phone.length() - 4);
        return prefix + "***" + suffix;
    }
}
