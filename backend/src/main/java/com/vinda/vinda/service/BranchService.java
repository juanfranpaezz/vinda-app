package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;

import java.util.List;

/**
 * Servicio para gestionar sucursales.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de sucursales.
 */
public interface BranchService {

    /**
     * Crea una nueva sucursal.
     *
     * @param company Empresa a la que pertenece
     * @param name Nombre de la sucursal
     * @param address Dirección (opcional)
     * @param phone Teléfono (opcional)
     * @param isVirtual Indica si es virtual
     * @param timezone Zona horaria
     * @return Sucursal creada
     */
    Branch create(Company company, String name, String address, String phone, Boolean isVirtual, String timezone);

    /**
     * Crea sucursal de forma ATÓMICA con todos los campos (ubicación + meetingUrl).
     *
     * Bug fix 2026-05-17 (incidente CEO): el flujo anterior partía la creación entre
     * branchService.create() (transacción A) y branchService.save() (transacción B).
     * Si la validación de meetingUrl fallaba ENTRE A y B, el primer commit dejaba la
     * branch huérfana sin meetingUrl en DB; el siguiente intento con el mismo nombre
     * chocaba con el unique-by-name y devolvía 500 (no había catch específico).
     *
     * Este método encapsula TODA la lógica en una sola @Transactional: validación de
     * unicidad de nombre → validación whitelist meetingUrl → validación unicidad
     * meetingUrl → persistencia → seed de sala default. Cualquier IllegalArgumentException
     * lanzada hace rollback automático del branch + room creados.
     *
     * @param company        empresa (multi-tenant R-04)
     * @param name           nombre de la sucursal
     * @param address        dirección física (ignorado si isVirtual=true)
     * @param country        país (opcional)
     * @param state          provincia (opcional)
     * @param city           ciudad (opcional)
     * @param phone          teléfono (opcional)
     * @param isVirtual      true = sala virtual sin dirección
     * @param timezone       zona horaria (default America/Argentina/Buenos_Aires)
     * @param meetingUrl     URL Zoom/Meet/Teams (obligatorio si isVirtual=true)
     * @return Branch persistido
     * @throws IllegalArgumentException si nombre o meetingUrl duplicado, URL inválida
     */
    Branch createWithLocation(Company company, String name, String address,
                              String country, String state, String city,
                              String phone, Boolean isVirtual, String timezone,
                              String meetingUrl);

    /**
     * Obtiene una sucursal por ID.
     * 
     * @param id ID de la sucursal
     * @return Sucursal encontrada
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no existe
     */
    Branch findById(Long id);

    /**
     * Encuentra una sucursal activa por ID.
     * Lanza excepción si no existe o está inactiva.
     * 
     * @param id ID de la sucursal
     * @return Sucursal activa encontrada
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no existe o está inactiva
     */
    Branch findActiveById(Long id);

    /**
     * Obtiene todas las sucursales de una empresa.
     * 
     * @param company Empresa
     * @return Lista de sucursales
     */
    List<Branch> findByCompany(Company company);

    /**
     * Obtiene todas las sucursales activas de una empresa.
     * 
     * @param company Empresa
     * @return Lista de sucursales activas
     */
    List<Branch> findActiveByCompany(Company company);

    /**
     * Actualiza una sucursal.
     * 
     * @param branchId ID de la sucursal
     * @param name Nuevo nombre (opcional)
     * @param address Nueva dirección (opcional)
     * @param phone Nuevo teléfono (opcional)
     * @param isVirtual Nuevo estado virtual (opcional)
     * @param timezone Nueva zona horaria (opcional)
     * @return Sucursal actualizada
     */
    Branch update(Long branchId, String name, String address, String phone, Boolean isVirtual, String timezone);

    /**
     * Guarda una sucursal (para actualizaciones directas).
     * 
     * @param branch Sucursal a guardar
     * @return Sucursal guardada
     */
    Branch save(Branch branch);

    /**
     * Desactiva una sucursal (soft delete).
     * Valida que ninguna de sus salas tenga turnos guardados antes de eliminar.
     * Elimina automáticamente todas las salas, sus horarios disponibles y desasigna profesionales.
     * 
     * @param branchId ID de la sucursal
     * @throws com.vinda.vinda.exception.InvalidEntityException si alguna sala tiene turnos guardados
     */
    void deactivate(Long branchId);

    /**
     * Activa una sucursal.
     *
     * @param branchId ID de la sucursal
     */
    void activate(Long branchId);

    /**
     * Valida que el meetingUrl sea único dentro de la empresa (Q3.1=A, CEO 2026-05-15).
     * En creación: pasar excludeBranchId=0L. En edición: pasar el id del branch que se edita
     * para que no se rechace por su propio link existente.
     *
     * @param company Empresa (multi-tenant R-04)
     * @param meetingUrl URL a validar
     * @param excludeBranchId Branch a excluir de la búsqueda (0L en creación)
     * @throws IllegalArgumentException si ya existe otra sala con ese link en la empresa
     */
    void validateMeetingUrlUnique(Company company, String meetingUrl, Long excludeBranchId);

    /**
     * Valida que el nombre sea único dentro de la empresa por tipo (2026-05-15).
     * Regla CEO: sala virtual no puede coincidir en nombre con otra sala virtual de la misma empresa.
     * Sala física no puede coincidir en nombre con otra sala física de la misma empresa.
     * Las virtuales y físicas SÍ pueden compartir nombre (tipos distintos = namespaces distintos).
     *
     * En creación: pasar excludeBranchId=0L. En edición: pasar el id del branch que se edita.
     *
     * @param company Empresa (multi-tenant R-04)
     * @param name Nombre a validar
     * @param isVirtual Tipo de sala (true=virtual, false=física)
     * @param excludeBranchId Branch a excluir de la búsqueda (0L en creación)
     * @throws IllegalArgumentException si ya existe otra sala del mismo tipo con ese nombre
     */
    void validateBranchNameUnique(Company company, String name, boolean isVirtual, Long excludeBranchId);
}

