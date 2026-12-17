package com.vinda.vinda.model.dto.company.settings;

/**
 * Candidato a coordinador del flujo de confirmación manual.
 *
 * Se devuelve en GET /api/owner/companies/{id}/settings/coordinator-candidates.
 * Lista de OWNER + SUPERVISOR activos de la empresa, ordenada por role (OWNER primero)
 * y luego por nombre.
 *
 * Q-Coordinator-Verify 2026-05-29 — el dropdown del frontend autopopula el WhatsApp
 * con el campo `phone` del User cuando el owner selecciona un candidato. El owner
 * puede sobreescribir el número antes de pedir el OTP.
 *
 * SECURITY: estos datos son visibles solo al OWNER de la empresa (verificado en
 * SecurityRoles.IS_OWNER_FOR_COMPANY del controller). El email/phone se devuelve
 * porque ya son visibles para el OWNER en "Mi equipo".
 */
public record CoordinatorCandidateDTO(
        Long userId,
        String fullName,
        String email,
        /** Teléfono del User en formato E.164 o null si no lo cargó. Autopopula el input WA. */
        String phone,
        /** UserRole.name() — "OWNER" o "SUPERVISOR". Para mostrar badge en dropdown. */
        String role
) {}
