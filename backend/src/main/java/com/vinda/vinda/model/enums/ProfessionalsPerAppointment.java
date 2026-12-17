package com.vinda.vinda.model.enums;

/**
 * Configuración de cuántos profesionales participan en un turno.
 * Parte del preset de configuración de la empresa.
 */
public enum ProfessionalsPerAppointment {
    /**
     * Un solo profesional por turno (configuración estándar).
     */
    ONE,

    /**
     * Sin profesionales (alquiler de espacios sin profesional asignado).
     */
    NONE,

    /**
     * Múltiples profesionales por turno (mínimo 2, sesiones colaborativas).
     */
    MULTIPLE,

    /**
     * Uno o más profesionales (mínimo 1, sin límite superior). Caso más común.
     */
    ONE_OR_MORE,

    /**
     * Cualquier cantidad (cero o más, sin restricción).
     */
    ANY,

    /**
     * Cero o uno: el profesional es opcional en el turno.
     */
    ZERO_OR_ONE
}

