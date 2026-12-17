package com.vinda.vinda.model.dto.company.settings;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Respuesta del POST verify-code.
 *
 * Si el código es correcto: verified=true + datos persistidos en Company
 * (coordinatorUserId + coordinatorWhatsapp + coordinatorWhatsappVerified=true). El frontend
 * cierra la modal y muestra badge "✓ WhatsApp verificado".
 *
 * Si el código es inválido / expirado / quemado: el service tira excepción 400 con mensaje
 * criollo (NO devuelve verified=false acá, la excepción es la señal).
 *
 * @JsonProperty defensivo contra Jackson+Lombok boolean isXxx stripping
 * (feedback_jackson_lombok_boolean_is_serializacion.md — pattern ya ocurrió 3 veces).
 * Aunque "verified" no tiene prefijo "is", el @JsonProperty hace explícito el contrato y
 * previene regresiones si alguien renombra el campo.
 */
public record CoordinatorVerifyCodeResponse(

        @JsonProperty("verified")
        boolean verified,

        String coordinatorName,

        @JsonProperty("hasCoordinatorWhatsapp")
        boolean hasCoordinatorWhatsapp,

        Long coordinatorUserId,

        @JsonProperty("coordinatorWhatsappVerified")
        boolean coordinatorWhatsappVerified
) {}
