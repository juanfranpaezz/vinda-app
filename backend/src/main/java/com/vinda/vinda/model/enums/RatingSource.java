package com.vinda.vinda.model.enums;

/**
 * Origen de una calificación de turno.
 */
public enum RatingSource {
    /** Modal in-app disparado automáticamente post-turno. */
    IN_APP_MODAL,
    /** Calificación ingresada manualmente desde el historial. */
    MANUAL,
    /** Disparado por notificación push. */
    PUSH_PROMPTED
}
