package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * DTO público para información de empresa.
 * Usado en endpoints públicos para que clientes busquen y vean empresas disponibles.
 *
 * Incluye sucursales, salas y novedades publicadas (muro - Sprint 2 #10).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyPublicDTO {
    private Long id;
    private String name;
    /**
     * @username público (slug). FIX-HC-2-BIS (2026-05-22): necesario en flujo Laura para que
     * BookingFormStep pueda fetchear el form via getActiveBookingForm(companyUsername).
     * SECURITY: username es público — vive en el slug de URLs (/u/{username}).
     */
    private String username;
    // P-5 SEC: legalName removed from public API — exposes owner's legal identity
    private Boolean isActive;

    // Sucursales activas con sus salas
    private List<BranchPublicDTO> branches;

    // Rubro del negocio (filtro y perfil público)
    private String category;

    // Perfil público (muro)
    private String description;
    private String profilePictureUrl;
    private String coverPictureUrl;
    private String websiteUrl;
    private String phone;
    private String contactEmail;

    // Novedades publicadas (muro) — vacío si no hay ninguna
    private List<CompanyUpdateResponseDTO> updates;

    // Equipo visible en el muro
    private List<ProfessionalWallDTO> team;

    // Servicios activos de la empresa
    private List<ServiceWallDTO> services;

    // Estadísticas
    private Integer totalProfessionals;

    /** Cantidad de usuarios que tienen esta empresa en favoritos (seguidores). */
    private Long followerCount;

    // Estado de cierre temporal (#26)
    private Boolean isTemporarilyClosed;
    private String closureMessage;
    private LocalDate reopensAt;

    /**
     * Computed: true si la empresa está activa Y no está temporalmente cerrada.
     * Determina si se pueden tomar turnos. Usado por clientes y AI chat.
     */
    private Boolean isAcceptingBookings;

    // Sucursal predeterminada para mensajes desde el muro (#25)
    private Long defaultBranchId;
    private String defaultBranchName;

    /**
     * Mínimo de profesionales requeridos por turno (#17 Cero Profesionales).
     * 0 = empresa de alquiler de espacios (reserva sin profesional)
     * 1 = turno individual estándar
     * 2+ = múltiples profesionales por turno
     */
    private Integer minProfessionalsRequired;

    /** Preguntas frecuentes activas (visibles en el muro público). */
    private List<CompanyFAQDTO> faqs;

    /** FAQs generadas por VINDA según la config de la empresa (solo visibles, sin hidden). */
    private List<PresetFAQPublicDTO> presetFaqs;

    /** Redes sociales de la empresa. */
    private CompanySocialLinksDTO socialLinks;

    /** Si el chat está habilitado para clientes. Usado para ocultar botón Contactar. */
    private Boolean chatEnabled;

    // ==================== FLUJO MANUAL (V1.0 Laura — 2026-05-21) ====================

    /**
     * Si true, las reservas quedan PENDING hasta confirmación manual del coordinador.
     * El cliente debe esperar contacto vía WhatsApp. BranchBookingModal bifurca UX aquí.
     * false (default) = comportamiento estándar de todas las empresas existentes.
     */
    private Boolean manualConfirmationRequired;

    /**
     * Mensaje de bienvenida visible en pantalla de reserva antes de confirmar.
     * Ej: "Reservas sujetas a disponibilidad. Andy te confirma por WhatsApp en 24hs."
     * Null si la empresa no lo configuró.
     *
     * SECURITY: coordinatorWhatsapp NUNCA en este DTO (R1 — dato interno operativo).
     */
    private String bookingWelcomeMessage;
}

