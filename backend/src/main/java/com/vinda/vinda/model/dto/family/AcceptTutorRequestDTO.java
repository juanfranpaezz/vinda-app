package com.vinda.vinda.model.dto.family;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para aceptar una solicitud de tutela con opciones de acceso.
 *
 * El familiar (linked user) puede aceptar la solicitud con distintas restricciones:
 *
 * ┌──────────────────────┬─────────────────┬───────────────────────────────────────┐
 * │ Modo                 │ allowManagement │ privateMode                           │
 * ├──────────────────────┼─────────────────┼───────────────────────────────────────┤
 * │ Gestión completa     │ true            │ false  — ve todo, puede reservar       │
 * │ Solo lectura         │ false           │ false  — ve detalle pero no actúa      │
 * │ Modo privado         │ false (forzado) │ true   — ve slots anónimos solo         │
 * └──────────────────────┴─────────────────┴───────────────────────────────────────┘
 *
 * Nota: privateMode=true fuerza allowManagement=false.
 *
 * @author VINDA Team
 * @since 2026-02-20 (V1.0 - #8 Hijos/Familiares - Fase 3 extensión)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AcceptTutorRequestDTO {

    /**
     * TRUE  → el tutor puede reservar y cancelar turnos a nombre del familiar.
     * FALSE → el tutor solo puede ver el calendario (sin poder actuar).
     *
     * Si el tutor solicitó gestión completa y el familiar pone false aquí,
     * el vínculo se establece como "solo lectura" independientemente
     * de lo que el tutor haya pedido.
     *
     * Default: true (acepta lo que pidió el tutor).
     */
    private boolean allowManagement = true;

    /**
     * TRUE  → modo privado: el tutor verá únicamente los horarios ocupados
     *         del familiar, sin detalles (servicio, profesional, notas...).
     *         Equivale a compartir solo "ocupado / libre".
     *         Fuerza allowManagement = false.
     * FALSE → el tutor ve los detalles completos del turno.
     *
     * Default: false.
     */
    private boolean privateMode = false;
}

