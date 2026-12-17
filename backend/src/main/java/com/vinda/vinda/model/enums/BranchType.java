package com.vinda.vinda.model.enums;

/**
 * Tipo de sucursal o estructura de trabajo.
 * Define cómo está organizada la empresa en términos de ubicaciones físicas.
 */
public enum BranchType {
    /**
     * Múltiples sucursales físicas.
     */
    MULTIPLE,
    
    /**
     * Una única sucursal física.
     */
    SINGLE,
    
    /**
     * Solo trabajo virtual, sin ubicaciones físicas.
     */
    VIRTUAL_ONLY,
    
    /**
     * Mix de trabajo presencial y virtual.
     */
    MIX
}

