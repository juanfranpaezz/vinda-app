package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para gestionar empresas.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de empresas.
 * Aplica Interface Segregation Principle - define solo métodos necesarios.
 */
public interface CompanyService {

    /**
     * Crea una nueva empresa.
     * 
     * @param owner Dueño de la empresa
     * @param name Nombre de la empresa
     * @param legalName Razón social (opcional)
     * @param taxId CUIT/CUIL (opcional)
     * @param configurationPreset Preset de configuración en JSON (opcional)
     * @return Empresa creada
     */
    Company create(UserAccount owner, String name, String legalName, String taxId, String configurationPreset);

    /**
     * Obtiene una empresa por ID.
     * 
     * @param id ID de la empresa
     * @return Empresa encontrada
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no existe
     */
    Company findById(Long id);

    /**
     * Obtiene todas las empresas de un dueño.
     * 
     * @param owner Dueño
     * @return Lista de empresas del dueño
     */
    List<Company> findByOwner(UserAccount owner);

    /**
     * Obtiene todas las empresas activas.
     * 
     * @return Lista de empresas activas
     */
    List<Company> findAllActive();

    /**
     * Actualiza una empresa.
     * 
     * @param companyId ID de la empresa
     * @param name Nuevo nombre (opcional)
     * @param legalName Nueva razón social (opcional)
     * @param taxId Nuevo CUIT/CUIL (opcional)
     * @param configurationPreset Nuevo preset (opcional)
     * @return Empresa actualizada
     */
    Company update(Long companyId, String name, String legalName, String taxId, String configurationPreset);

    /**
     * Desactiva una empresa (soft delete).
     * 
     * @param companyId ID de la empresa
     */
    void deactivate(Long companyId);

    /**
     * Activa una empresa.
     * 
     * @param companyId ID de la empresa
     */
    void activate(Long companyId);

    /**
     * Valida que un usuario sea owner de una empresa.
     * 
     * @param company Empresa
     * @param userAccount Usuario a validar
     * @throws com.vinda.vinda.exception.UnauthorizedException si no es owner
     */
    void validateOwnership(Company company, UserAccount userAccount);

    /**
     * Verifica si existe una empresa con el nombre dado.
     *
     * @param name Nombre de la empresa
     * @return true si existe, false si no
     */
    boolean existsByName(String name);

    /**
     * Persists changes to an existing Company entity.
     *
     * Needed when callers mutate the entity directly (e.g. AuthController setting
     * subscriptionStatus/trialEndsAt after setup) and need to flush to DB without
     * going through a domain-specific update method.
     *
     * @param company the entity to persist (must already be managed or have an id)
     * @return the saved Company (may be the same instance or a new proxy)
     */
    Company save(Company company);

    /**
     * EXPLICITLY BLOCKED — Company hard-delete is not supported in V1 (B6 F-01 2026-04-25).
     *
     * Throws {@link UnsupportedOperationException} with an informative Spanish message.
     * Use {@link #deactivate(Long)} for soft-delete (sets isActive=false).
     *
     * Why blocked: ~30 child tables FK to companies.id with default ON DELETE RESTRICT.
     * A naive delete would cascade-fail at the first FK violation, rolling back the tx.
     * V2 may add a proper hard-delete path with explicit cleanup ordering.
     *
     * @param companyId company id
     * @throws UnsupportedOperationException always
     */
    void delete(Long companyId);
}
