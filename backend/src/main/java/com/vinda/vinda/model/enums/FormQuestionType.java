package com.vinda.vinda.model.enums;

/**
 * Tipo de pregunta de un formulario de reserva (LF-8 2026-04-28).
 *
 * - SINGLE_CHOICE: el cliente elige una opción de una lista.
 * - MULTI_CHOICE: el cliente puede elegir N opciones.
 * - TEXT: campo de texto libre (sin opciones). XSS-escapeado al renderizar en el frontend.
 * - BOOLEAN: Sí / No (útil para anamnesis, consentimientos).
 */
public enum FormQuestionType {
    SINGLE_CHOICE,
    MULTI_CHOICE,
    TEXT,
    BOOLEAN
}
