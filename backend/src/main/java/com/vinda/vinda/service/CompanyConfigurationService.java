package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.company.CompanyConfigurationDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;

/**
 * Servicio para gestionar la configuración de empresas.
 * 
 * Responsabilidades:
 * - Validar respuestas del cuestionario
 * - Generar preset JSON
 * - Aplicar reglas de negocio según preset
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de configuración.
 */
public interface CompanyConfigurationService {

    /**
     * Genera un preset de configuración en formato JSON a partir de las respuestas del cuestionario.
     * 
     * @param config DTO con las respuestas del cuestionario
     * @return JSON string con el preset de configuración
     */
    String generateConfigurationPreset(CompanyConfigurationDTO config);

    /**
     * Valida las respuestas del cuestionario de configuración.
     * Aplica reglas de negocio:
     * - Si branchType es VIRTUAL_ONLY, hasMultipleRooms debe ser null
     * - Validaciones adicionales según el tipo de dueño
     * 
     * @param config DTO con las respuestas del cuestionario
     * @throws com.vinda.vinda.exception.InvalidEntityException si la configuración es inválida
     */
    void validateConfiguration(CompanyConfigurationDTO config);

    /**
     * Crea una empresa con su configuración.
     * 
     * @param owner Dueño de la empresa
     * @param companyName Nombre de la empresa
     * @param config DTO con las respuestas del cuestionario
     * @return Empresa creada con preset configurado
     */
    Company createCompanyWithConfiguration(UserAccount owner, String companyName, CompanyConfigurationDTO config);
}

