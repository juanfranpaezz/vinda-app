package com.vinda.vinda.model.enums;

/**
 * Configuración de cuántos clientes participan en un turno.
 * Parte del preset de configuración de la empresa.
 */
public enum ClientsPerAppointment {
    /**
     * Un solo cliente por turno (configuración estándar).
     */
    ONE,

    /**
     * Múltiples clientes por turno (sesiones grupales, talleres).
     */
    MULTIPLE,

    /**
     * Flexible: puede ser individual o grupal según el servicio.
     */
    BOTH,

    /**
     * Sin clientes externos (empresa cerrada, uso interno, alquiler de espacios).
     */
    NONE
}

