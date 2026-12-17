package com.vinda.vinda.model.dto.publicapi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para la respuesta pública de resolución de negocios por @username.
 *
 * Usado por GET /api/public/businesses/by-username/{slug} (endpoint público, no requiere auth).
 * Contiene solo campos públicos visibles para cualquier visitante — no expone data sensible
 * (subscription, billing, config, etc.).
 *
 * MF-4 2026-04-19: Este endpoint es la implementación de D_IMPLEMENTATION_PLAN C.4.
 * La resolución case-insensitive previene URLs rotas cuando el usuario tipea manualmente
 * (@PalermoFit vs @palermofit). Leading @ es stripeado en el controller.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicBusinessResolveDTO {

    /**
     * ID interno del negocio. Usado para deep-links a endpoints que requieren companyId
     * (ej: GET /api/branches?companyId={id}, GET /api/professionals?companyId={id}).
     */
    private Long id;

    /**
     * Nombre comercial del negocio (Company.name).
     */
    private String name;

    /**
     * Username público del negocio (slug). Formato: ^[a-z0-9_]{3,30}$.
     * Siempre lowercase, sin leading @.
     */
    private String username;

    /**
     * URL de logo del negocio (Company.profilePictureUrl).
     * Nullable si el negocio no tiene logo configurado.
     */
    private String profilePictureUrl;

    /**
     * Descripción pública del negocio (Company.description).
     * Nullable si no está configurada.
     */
    private String description;

    /**
     * Indica si el negocio está activo y aceptando reservas.
     * Siempre true en la respuesta de este endpoint (el repo filtra por isActive=true).
     */
    private Boolean isActive;
}
