package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO público para información de sucursal.
 * Usado en endpoints públicos para que clientes vean sucursales disponibles.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BranchPublicDTO {
    private Long id;
    private String name;
    private String address;
    private String country;
    private String state;
    private String city;
    private String phone;
    private Boolean isVirtual;
    /** URL de sesión virtual (Zoom/Meet/Teams). Solo presente cuando isVirtual = true. */
    private String meetingUrl;
    private String timezone;
    private Boolean isActive;
    private List<RoomPublicDTO> rooms;
    
    /**
     * Información mínima de la empresa a la que pertenece
     */
    private CompanyBasicInfo company;
    
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CompanyBasicInfo {
        private Long id;
        private String name;
        /**
         * V1.0 Laura (FIX-HC-2 2026-05-22): username de la empresa (slug público @username).
         * Necesario en flujo manual confirm para que BookingFormStep pueda fetchear el
         * form via getActiveBookingForm(companyUsername). Sin esto, el form NUNCA carga
         * cuando el cliente entra al modal por el path UnifiedSearch (que pasa branch.company
         * a BranchBookingModal). SECURITY R1: username es público — está en el slug de URL.
         */
        private String username;
        /**
         * V1.0 Laura (FIX-HC-2 2026-05-22): flag de flujo manual. true = BranchBookingModal
         * activa STEPS_MANUAL bifurcación. false (default) = flujo legacy. Necesario en
         * CompanyBasicInfo para que UnifiedSearchPage (consumer de branchAPI.getById) también
         * pueda activar el flujo. SECURITY R1 preservado: coordinatorWhatsapp NUNCA acá.
         */
        private Boolean manualConfirmationRequired;
        /**
         * V1.0 Laura (FIX-HC-2 2026-05-22): mensaje configurable de bienvenida en pantalla
         * tentativa. Null si no se configuró → BookingWelcome usa fallback hardcoded.
         */
        private String bookingWelcomeMessage;
    }
}

