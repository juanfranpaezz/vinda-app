package com.vinda.vinda.service.validator;

/**
 * Base interface for business rule validators.
 * 
 * Aplica Strategy Pattern - permite diferentes estrategias de validación
 * para diferentes reglas de negocio.
 * 
 * Aplica Single Responsibility Principle - cada validador maneja
 * un conjunto específico de reglas de negocio.
 */
public interface BusinessRuleValidator<T> {
    
    /**
     * Valida las reglas de negocio para el objeto dado.
     * 
     * @param entity Objeto a validar
     * @throws com.vinda.vinda.exception.InvalidEntityException si la validación falla
     */
    void validate(T entity);
    
    /**
     * Valida las reglas de negocio para una operación específica.
     * 
     * @param entity Objeto a validar
     * @param operation Operación que se está realizando (CREATE, UPDATE, DELETE, etc.)
     * @throws com.vinda.vinda.exception.InvalidEntityException si la validación falla
     */
    default void validate(T entity, String operation) {
        validate(entity);
    }
}

