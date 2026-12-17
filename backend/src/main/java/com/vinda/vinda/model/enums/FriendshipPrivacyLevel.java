package com.vinda.vinda.model.enums;

/**
 * Qué ve un amigo del calendario del otro (Fase B infra; Fase C consume estos niveles).
 */
public enum FriendshipPrivacyLevel {
    /** Solo libre/ocupado, sin títulos. */
    FREE_BUSY,
    /** Libre/ocupado + si es fijo o flexible, sin títulos. */
    PRIORITY_ONLY,
    /** Títulos y notas de eventos personales; turnos B2B siguen como ocupado sin detalle. */
    FULL
}
