package com.vinda.vinda.model.dto.consumer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * OTP verification request (C.7 — D-SEC-5).
 *
 * Matches phone to UserAccount, verifies otpCode against hashed phoneVerificationCode.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsumerVerifyOtpDTO {

    /**
     * Phone in E.164 format (+5491112345678).
     * Lookup key for UserAccount.
     */
    @NotBlank(message = "Teléfono es obligatorio")
    @Pattern(regexp = "^\\+[1-9]\\d{1,14}$", message = "Teléfono debe estar en formato E.164")
    private String phone;

    /**
     * 6-digit OTP code received via WA/SMS.
     */
    @NotBlank(message = "Código OTP es obligatorio")
    @Size(min = 6, max = 6, message = "Código OTP debe tener 6 dígitos")
    @Pattern(regexp = "^\\d{6}$", message = "Código OTP debe ser numérico de 6 dígitos")
    private String otpCode;
}
