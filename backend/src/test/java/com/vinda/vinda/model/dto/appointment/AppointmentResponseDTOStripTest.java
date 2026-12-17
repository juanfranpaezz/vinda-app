package com.vinda.vinda.model.dto.appointment;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests para FIX PENTEST-OFF-04 (Agent C2 2026-05-22):
 * AppointmentResponseDTO.stripPrivilegedFieldsForClient() debe null-out
 * prefilledWhatsAppUrl (campo owner-only) y mantener coordinatorWhatsapp/coordinatorName
 * (esos SÍ se exponen al cliente post-reserva, decisión PO Sub-D).
 */
@DisplayName("AppointmentResponseDTO.stripPrivilegedFieldsForClient (FIX PENTEST-OFF-04)")
class AppointmentResponseDTOStripTest {

    @Test
    @DisplayName("strip null-outs prefilledWhatsAppUrl pero conserva coordinator{Name,Whatsapp}")
    void strip_nullsPrefilledWa_keepsCoordinatorFields() {
        AppointmentResponseDTO dto = AppointmentResponseDTO.builder()
                .id(1L)
                .prefilledWhatsAppUrl("https://wa.me/5491111111111?text=hola")
                .coordinatorName("Andy")
                .coordinatorWhatsapp("+5491122223333")
                .postBookingMessage("Te contactamos pronto")
                .build();

        dto.stripPrivilegedFieldsForClient();

        // El campo owner-only debe quedar null
        assertNull(dto.getPrefilledWhatsAppUrl(),
                "prefilledWhatsAppUrl debe ser null para el CLIENT viewer");

        // Los campos que SÍ se exponen al cliente quedan intactos (decisión PO Sub-D)
        assertEquals("Andy", dto.getCoordinatorName(),
                "coordinatorName debe seguir visible al cliente (decisión PO Sub-D)");
        assertEquals("+5491122223333", dto.getCoordinatorWhatsapp(),
                "coordinatorWhatsapp debe seguir visible al cliente (decisión PO Sub-D)");
        assertEquals("Te contactamos pronto", dto.getPostBookingMessage(),
                "postBookingMessage debe seguir visible al cliente");
    }

    @Test
    @DisplayName("strip retorna `this` (fluent — sirve para encadenar)")
    void strip_returnsSelf() {
        AppointmentResponseDTO dto = AppointmentResponseDTO.builder()
                .id(1L)
                .prefilledWhatsAppUrl("https://wa.me/5491111111111?text=hola")
                .build();

        AppointmentResponseDTO returned = dto.stripPrivilegedFieldsForClient();

        assertSame(dto, returned,
                "stripPrivilegedFieldsForClient debe devolver this para fluent chaining");
    }

    @Test
    @DisplayName("strip idempotente — llamar dos veces no rompe nada")
    void strip_idempotent() {
        AppointmentResponseDTO dto = AppointmentResponseDTO.builder()
                .id(1L)
                .prefilledWhatsAppUrl("https://wa.me/5491111111111?text=hola")
                .build();

        dto.stripPrivilegedFieldsForClient();
        assertNull(dto.getPrefilledWhatsAppUrl());

        // Segundo llamado no rompe — sigue null
        assertDoesNotThrow(dto::stripPrivilegedFieldsForClient);
        assertNull(dto.getPrefilledWhatsAppUrl());
    }

    @Test
    @DisplayName("strip sobre DTO con prefilledWhatsAppUrl ya null → no error")
    void strip_alreadyNull_safe() {
        AppointmentResponseDTO dto = AppointmentResponseDTO.builder()
                .id(1L)
                // sin prefilledWhatsAppUrl
                .coordinatorName("Andy")
                .build();

        assertDoesNotThrow(dto::stripPrivilegedFieldsForClient);
        assertNull(dto.getPrefilledWhatsAppUrl());
        assertEquals("Andy", dto.getCoordinatorName());
    }
}
