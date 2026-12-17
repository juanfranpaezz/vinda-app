package com.vinda.vinda.model.dto.consumer;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response after OTP send initiated (C.6).
 *
 * otpSentChannel: "WHATSAPP" | "SMS_FALLBACK" | "ERROR"
 * expiresInSeconds: 600 (10 min)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsumerRegisterStartDTO {

    /**
     * Channel used to send OTP.
     * "WHATSAPP" = Meta WA template sent successfully
     * "SMS_FALLBACK" = Twilio SMS sent (WA template failed)
     * "ERROR" = could not send OTP (rare)
     */
    private String otpSentChannel;

    /**
     * OTP expiration in seconds (always 600 for 10 min).
     */
    private Integer expiresInSeconds;
}
