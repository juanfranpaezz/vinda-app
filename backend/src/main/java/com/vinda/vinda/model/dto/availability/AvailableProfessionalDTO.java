package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para un profesional disponible en un slot.
 * 
 * @author VINDA Team
 * @since 2026-02-09
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AvailableProfessionalDTO {
    
    /**
     * ID del profesional.
     */
    private Long id;
    
    /**
     * Nombre completo del profesional.
     */
    private String fullName;
    
    /**
     * Biografía/descripción del profesional.
     */
    private String bio;
    
    /**
     * URL de la foto de perfil.
     */
    private String profilePictureUrl;

    /**
     * Modos de reserva permitidos por el ScheduleSet de este profesional en la fecha del slot.
     * Si null, se asume solo turno normal (backward compatible).
     */
    private Boolean allowNormalBooking;
    private Boolean allowMembership;
    private Boolean allowFixedClass;

    /**
     * ID del ScheduleSet que permite clase fija (para inscripción desde el flujo de reserva).
     * Solo presente cuando allowFixedClass es true.
     */
    private Long scheduleSetId;

    /**
     * Precio mensual de la clase fija (para mostrar "Inscribirme a la clase fija ($X/mes)").
     */
    private java.math.BigDecimal fixedClassMonthlyPrice;

    /**
     * Moneda del precio (ej. ARS).
     */
    private String fixedClassCurrency;
}

