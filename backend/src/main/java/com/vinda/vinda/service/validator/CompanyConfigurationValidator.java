package com.vinda.vinda.service.validator;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.company.CompanyConfigurationDTO;
import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ClientsPerAppointment;
import com.vinda.vinda.model.enums.OwnerType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;
import org.springframework.stereotype.Component;

/**
 * Validator for company configuration business rules.
 * 
 * Centralizes validation logic for company setup:
 * - Branch type constraints
 * - Owner type constraints
 * - Employee constraints
 */
@Component
public class CompanyConfigurationValidator {

    /**
     * Validates company configuration business rules.
     * 
     * @param config Configuration to validate
     * @throws InvalidEntityException if validation fails
     */
    public void validate(CompanyConfigurationDTO config) {
        validateRequiredFields(config);
        validateBranchTypeRules(config);
        validateOwnerTypeRules(config);
        validateAppointmentRules(config);
        validatePreferenceRules(config);
    }

    /**
     * Validates branch type specific rules.
     */
    private void validateBranchTypeRules(CompanyConfigurationDTO config) {
        // VIRTUAL_ONLY: hasMultipleRooms no aplica (no hay salas físicas)
        if (config.getBranchType() == BranchType.VIRTUAL_ONLY && config.getHasMultipleRooms() != null) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "hasMultipleRooms debe ser null si branchType es VIRTUAL_ONLY");
        }

        // Para todos los tipos con presencia física (SINGLE, MULTIPLE, MIX),
        // hasMultipleRooms es obligatorio — incluyendo SINGLE, ya que puede tener
        // múltiples consultorios en una única ubicación.
        if (config.getBranchType() != BranchType.VIRTUAL_ONLY && config.getHasMultipleRooms() == null) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "hasMultipleRooms es obligatorio para branchType: " + config.getBranchType());
        }
    }

    /**
     * Validates required fields that must always be present.
     */
    private void validateRequiredFields(CompanyConfigurationDTO config) {
        if (config.getOwnerType() == null) {
            throw new InvalidEntityException("CompanyConfiguration", "ownerType es obligatorio");
        }
        if (config.getBranchType() == null) {
            throw new InvalidEntityException("CompanyConfiguration", "branchType es obligatorio");
        }
        if (config.getClientsPerAppointment() == null) {
            throw new InvalidEntityException("CompanyConfiguration", "clientsPerAppointment es obligatorio");
        }
        if (config.getProfessionalsPerAppointment() == null) {
            throw new InvalidEntityException("CompanyConfiguration", "professionalsPerAppointment es obligatorio");
        }
        if (config.getDefaultSlotMinutes() != null && config.getDefaultSlotMinutes() <= 0) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "defaultSlotMinutes debe ser mayor que 0");
        }
    }

    /**
     * Validates owner type specific rules.
     */
    private void validateOwnerTypeRules(CompanyConfigurationDTO config) {
        if (config.getOwnerType() == OwnerType.INDEPENDENT_ACTOR
                && Boolean.TRUE.equals(config.getHasEmployees())) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "Un actor independiente no puede tener empleados");
        }
    }

    /**
     * Validates consistency between clientsPerAppointment and professionalsPerAppointment.
     */
    private void validateAppointmentRules(CompanyConfigurationDTO config) {
        // Con clientes y sin profesionales: válido para alquiler de espacios autogestionados
        // Con ambos en NONE: válido para uso interno puro
        // No hay combinaciones inválidas desde el punto de vista del negocio — solo informamos.
    }

    /**
     * Validates reservation preference values.
     */
    private void validatePreferenceRules(CompanyConfigurationDTO config) {
        if (config.getMinHoursBeforeBooking() != null && config.getMinHoursBeforeBooking() < 0) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "minHoursBeforeBooking no puede ser negativo");
        }
        if (config.getMaxDaysBeforeBooking() != null && config.getMaxDaysBeforeBooking() <= 0) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "maxDaysBeforeBooking debe ser mayor que 0 o null (sin límite)");
        }
        if (config.getMinHoursBeforeCancel() != null && config.getMinHoursBeforeCancel() < 0) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "minHoursBeforeCancel no puede ser negativo");
        }
        if (config.getMaxStrikes() != null && config.getMaxStrikes() <= 0) {
            throw new InvalidEntityException("CompanyConfiguration",
                    "maxStrikes debe ser mayor que 0 o null (sin límite)");
        }
    }
}

