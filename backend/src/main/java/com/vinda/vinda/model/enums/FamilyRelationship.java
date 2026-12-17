package com.vinda.vinda.model.enums;

/**
 * Tipos de relación familiar para FamilyMember.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
public enum FamilyRelationship {
    CHILD,      // Hijo/hija
    PARENT,     // Padre/madre
    SIBLING,    // Hermano/hermana
    SPOUSE,     // Cónyuge/pareja
    GRANDPARENT,// Abuelo/abuela
    DEPENDENT,  // Persona dependiente (sin relación específica)
    OTHER       // Otra relación
}

