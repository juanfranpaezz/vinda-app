package com.vinda.vinda.model.dto.consumer;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO para la vista del NEGOCIO sobre un consumer link (stripped version — D-SEC-1).
 * Usado en endpoints C.1.c y C.1.d (business-facing).
 *
 * STRIP CROSS-TENANT FIELDS per D-SEC-1:
 *  - NO expone full phone number (solo últimos 4 dígitos masked)
 *  - NO expone lista de otros negocios que el consumidor visita
 *  - NO expone permisos individuales (solo count de permisos granted)
 *
 * Razón: evitar que Business A infiera si el consumidor también visita Business B,
 * o que pueda agregar patrones cross-business (health inference risk — Ley 25.326 Art. 5.2).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BusinessConsumerLinkDTO {

    private Long id;

    /**
     * ID del link (no del consumidor — evita leaks si el consumerId es secuencial cross-tenant).
     */
    private Long linkId;

    /**
     * Nombre del consumidor (ej: "Carla").
     */
    private String displayName;

    /**
     * Teléfono masked — solo últimos 4 dígitos (ej: "***-1234").
     * D-SEC-1: NUNCA exponer el teléfono completo en endpoints business-facing.
     */
    private String phoneMasked;

    /**
     * Cantidad total de visitas del consumidor EN ESTE NEGOCIO (no cross-business).
     */
    private Integer visitCount;

    /**
     * Fecha de la última visita EN ESTE NEGOCIO.
     */
    private LocalDateTime lastVisitAt;

    /**
     * Cantidad de permisos granted (de 0 a 7).
     * NO expone CUÁLES permisos — solo el count total.
     * Razón: el negocio sabe si el consumidor es "activo" pero no puede inferir preferencias
     * específicas cross-business (ej: si allowShareHistory=true en otro negocio pero false aquí).
     */
    private Integer permissionsGrantedCount;

    /**
     * Indica si el consumidor tiene consentimiento activo para este negocio.
     * D-SEC-1: solo se devuelven consumers con activeConsentVersion != null.
     */
    private Boolean hasActiveConsent;
}
