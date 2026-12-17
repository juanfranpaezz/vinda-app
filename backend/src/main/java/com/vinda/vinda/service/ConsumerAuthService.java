package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.consumer.ConsumerRegisterDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerVerifyOtpDTO;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;

/**
 * Consumer authentication service for phone-based OTP flow (D-SEC-5, Bloque D 2026-04-19).
 *
 * Handles:
 * - Consumer registration with phone E.164 validation
 * - OTP generation + send (via OtpService)
 * - OTP verification + JWT issuance
 * - MF-1 rate limiting: 3 OTP requests/phone/hour
 */
public interface ConsumerAuthService {

    /**
     * Registers a new consumer and sends OTP to phone (C.6).
     *
     * D-SEC-5 gates:
     * - Validates phone E.164 format via libphonenumber
     * - Enforces email+phone uniqueness
     * - MF-1 rate limit: max 3 OTP sends per phone per hour (prevents OTP bombing)
     * - OTP hashed with bcrypt before storage
     * - 10 min expiry
     *
     * @param dto email, phone (E.164), fullName
     * @return channel used ("WHATSAPP" | "SMS_FALLBACK") + expiry seconds
     * @throws com.vinda.vinda.exception.InvalidEntityException if validation fails or rate limit exceeded
     */
    ConsumerRegisterStartDTO registerConsumer(ConsumerRegisterDTO dto);

    /**
     * Verifies OTP and issues JWT (C.7).
     *
     * D-SEC-5 gates:
     * - Checks OTP not expired (10 min)
     * - Verifies OTP matches hashed phoneVerificationCode (bcrypt)
     * - Clears OTP after success (no reuse)
     * - Sets phoneVerified=true
     *
     * @param dto phone (E.164), otpCode (6 digits)
     * @return JWT + refresh token (same format as /api/auth/login)
     * @throws com.vinda.vinda.exception.InvalidEntityException if OTP wrong/expired
     * @throws com.vinda.vinda.exception.EntityNotFoundException if phone not found
     */
    LoginResponseDTO verifyOtp(ConsumerVerifyOtpDTO dto);
}
