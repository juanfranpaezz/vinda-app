package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.service.ServicePriceRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.enums.DepositMode;

import java.util.List;

/**
 * Servicio para gestionar servicios ofrecidos por empresas.
 * 
 * Responsabilidades:
 * - CRUD de servicios
 * - Validaciones de negocio (nombre único, capacidad válida)
 * - Verificar si servicio está en uso antes de eliminar
 * - Búsqueda y filtrado
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
public interface ServiceService {

    /**
     * Crea un nuevo servicio con sus precios en distintas monedas (CEO Q8=B, 2026-05-10).
     *
     * @param company Empresa
     * @param name Nombre del servicio
     * @param description Descripción
     * @param durationMinutes Duración en minutos
     * @param maxCapacity Capacidad máxima
     * @param prices Lista de precios (moneda + monto). Debe tener al menos 1 elemento.
     * @param isDefaultForNewProfessionals Si se asigna automáticamente a nuevos profesionales
     * @return Servicio creado
     * @throws IllegalArgumentException si nombre ya existe, parámetros inválidos, o prices vacío
     */
    Service createService(Company company, String name, String description,
                         int durationMinutes,
                         int maxCapacity, List<ServicePriceRequestDTO> prices,
                         Boolean isDefaultForNewProfessionals);

    /**
     * Actualiza un servicio existente.
     *
     * @param prices Lista de precios a establecer. Si null, no modifica los precios existentes.
     *               Si non-null (incluso vacía), reemplaza toda la lista (orphanRemoval en relación).
     */
    Service updateService(Long serviceId, String name, String description,
                         Integer durationMinutes,
                         Integer maxCapacity, List<ServicePriceRequestDTO> prices,
                         Boolean isDefaultForNewProfessionals);

    /**
     * Desactiva un servicio (soft delete).
     * Verifica que no esté en uso en appointments activos.
     */
    void deactivateService(Long serviceId);

    /**
     * Activa un servicio previamente desactivado.
     * Returns the updated Service entity to avoid a second fetch.
     */
    Service activateService(Long serviceId);

    /**
     * Elimina un servicio permanentemente.
     * Solo si no está en uso.
     */
    void deleteService(Long serviceId);

    /**
     * Obtiene un servicio por ID.
     */
    Service getServiceById(Long serviceId);

    /**
     * Obtiene servicios activos de una empresa.
     */
    List<Service> getActiveServices(Company company);

    /**
     * Obtiene todos los servicios de una empresa (incluidos inactivos).
     */
    List<Service> getAllServices(Company company);

    /**
     * Busca servicios por nombre.
     */
    List<Service> searchByName(Company company, String name);

    /**
     * Obtiene servicios individuales (capacidad = 1).
     */
    List<Service> getIndividualServices(Company company);

    /**
     * Obtiene servicios grupales (capacidad > 1).
     */
    List<Service> getGroupServices(Company company);
    
    /**
     * Obtiene servicios con auto-asignación a nuevos profesionales.
     * ✅ V18: Servicios marcados como isDefaultForNewProfessionals = true.
     */
    List<Service> getDefaultServicesForNewProfessionals(Company company);

    /**
     * Verifica si un servicio está en uso en appointments.
     */
    boolean isServiceInUse(Long serviceId);

    /**
     * Updates the deposit configuration for a service (MercadoPago D4).
     *
     * @param serviceId     ID of the service to update
     * @param depositRequired whether a deposit is required to book this service
     * @param depositAmount   deposit amount (null = charge full price when deposit required)
     * @return updated service
     */
    Service updateDepositConfig(Long serviceId, Boolean depositRequired, java.math.BigDecimal depositAmount);

    /**
     * Updates the deposit mode and percentage for a service (LF-1 2026-04-28).
     * Separate from updateDepositConfig to preserve existing method signature.
     *
     * When depositMode = PERCENT: depositPercent must be non-null, depositAmount is cleared.
     * When depositMode = FIXED:   depositAmount is kept, depositPercent is cleared.
     * Validation XOR is enforced in Service.@PrePersist/@PreUpdate.
     *
     * @param serviceId      ID of the service to update
     * @param depositMode    PERCENT or FIXED; null clears the mode (no change to depositRequired)
     * @param depositPercent percentage 0.00–100.00 (required when depositMode=PERCENT)
     * @return updated service
     */
    Service updateDepositMode(Long serviceId, DepositMode depositMode, java.math.BigDecimal depositPercent);

    /**
     * Updates dynamic-slots metadata flags for a service (E-004 Opción B, 2026-04-20).
     * Separate from updateService to avoid changing existing method signatures.
     *
     * @param serviceId       ID of the service to update
     * @param isMostRequested if true, shows "Más pedido" badge in ServiceSelector (social proof)
     * @param creditCost      credits required to book; null means no change
     * @return updated service
     */
    Service updateDynamicSlotsFlags(Long serviceId, Boolean isMostRequested, Integer creditCost);

    /**
     * Updates the info block for a service (LF-7 2026-04-28).
     * Separate from updateService to avoid changing existing method signatures.
     * HTML sanitization happens in Service.@PrePersist/@PreUpdate via jsoup Safelist.basic().
     *
     * @param serviceId        ID of the service to update
     * @param infoBlockEnabled if true, shows (i) button in client ServiceSelector
     * @param infoBlockContent HTML content to display in the modal; null clears it
     * @return updated service
     */
    Service updateInfoBlock(Long serviceId, Boolean infoBlockEnabled, String infoBlockContent);

    /**
     * Valida que el nombre del servicio sea único en la empresa.
     */
    void validateUniqueName(Company company, String name, Long excludeServiceId);
}

