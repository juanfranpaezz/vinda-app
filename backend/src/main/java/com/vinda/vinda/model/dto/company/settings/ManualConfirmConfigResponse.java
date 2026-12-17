package com.vinda.vinda.model.dto.company.settings;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Respuesta con la configuración de confirmación manual de reservas (V1.0 Laura).
 *
 * SECURITY R1: coordinatorWhatsapp (el NÚMERO) está AUSENTE de esta respuesta por diseño.
 * El número WhatsApp del coordinador es dato interno operativo y NUNCA se expone
 * en la API de configuración de empresa. Solo se incluye en AppointmentResponseDTO
 * post-booking (contexto autenticado de owner/profesional).
 *
 * FIX-UX3 (F3 LAURA-HIGH-01 2026-05-22): SE EXPONE el FLAG hasCoordinatorWhatsapp
 * (boolean derivado, sin el valor sensible) para que el frontend muestre "✓ WhatsApp
 * configurado" sin que el owner sienta que perdió la configuración. SECURITY R1 sigue
 * preservado — solo se expone presence (true/false), nunca el número en sí.
 *
 * @see ManualConfirmConfigRequest para el request correspondiente.
 */
public record ManualConfirmConfigResponse(

        boolean manualConfirmationRequired,

        // CEO 2026-05-29: requiresClientAccount eliminado del response DTO.
        // Decisión: "siempre requerirán cuenta". El campo Company.requiresClientAccount sigue
        // siendo legacy defensive (Builder.Default true) pero NO se expone al frontend.

        /** Mensaje post-reserva para el cliente (estado PENDING). Max 2000 chars. */
        String postBookingMessage,

        /** Mensaje de bienvenida en pantalla de reserva. Max 1000 chars. */
        String bookingWelcomeMessage,

        /** Nombre del coordinador visible en la configuración del owner. Ej: "Andy". */
        String coordinatorName,

        /**
         * Horas de expiración de PENDING_MANUAL sin confirmar.
         * Default 48. CM2 (CEO 2026-05-23 voto B): NULL = owner eligió "sin expiración automática"
         * — el scheduler skipea esta empresa y el owner asume responsabilidad manual.
         * Integer (no int primitivo) para soportar el tri-state guardado/clampeado/null.
         */
        Integer pendingManualExpiryHours,

        /**
         * FIX-UX3: TRUE si la empresa ya tiene un coordinatorWhatsapp configurado y no-blank.
         * SECURITY R1 preservado: SOLO se expone presence/ausencia, NUNCA el valor.
         * Frontend usa este flag para mostrar badge "✓ WhatsApp configurado" + cambiar
         * el hint del input. @JsonProperty defensivo contra Lombok/Jackson boolean isXxx
         * stripping del prefijo "has" (feedback_jackson_lombok_boolean_is_serializacion.md
         * — "has" NO sufre el mismo stripping que "is", pero el @JsonProperty hace explícito
         * el contrato JSON y previene regresiones si alguien renombra el campo a isXxx).
         */
        @JsonProperty("hasCoordinatorWhatsapp")
        boolean hasCoordinatorWhatsapp,

        /**
         * Q-Coordinator-Verify 2026-05-29: TRUE si el WhatsApp del coordinador fue verificado
         * vía OTP por Meta Cloud API. Frontend bloquea el toggle "Activar confirmación manual"
         * si verified=false con tooltip "Verificá primero el WhatsApp del coordinador/a".
         *
         * @JsonProperty defensivo per feedback_jackson_lombok_boolean_is_serializacion.md.
         */
        @JsonProperty("coordinatorWhatsappVerified")
        boolean coordinatorWhatsappVerified,

        /**
         * Q-Coordinator-Verify 2026-05-29: userId del coordinador actualmente atado a la
         * empresa (NULL si todavía no se asignó vía dropdown). El dropdown del frontend
         * usa este valor para preseleccionar la opción al cargar la pantalla.
         */
        Long coordinatorUserId

        // coordinatorWhatsapp (NÚMERO) EXCLUIDO INTENCIONALMENTE (SECURITY R1).
        // Si owner necesita verlo/editarlo: endpoint dedicado PUT /api/companies/{id}/settings/manual-confirm/whatsapp
        // con validación E.164 y log de auditoría. No exponer en config genérica.

) {}
