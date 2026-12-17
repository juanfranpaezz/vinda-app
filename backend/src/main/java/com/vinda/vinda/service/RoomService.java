package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Room;

import java.util.List;

/**
 * Servicio para gestionar salones.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de salones.
 */
public interface RoomService {

    /**
     * Crea un nuevo salón.
     * 
     * @param branch Sucursal a la que pertenece
     * @param name Nombre del salón
     * @param description Descripción (opcional)
     * @param capacity Capacidad (opcional)
     * @param equipment Equipamiento en JSON (opcional)
     * @return Salón creado
     */
    Room create(Branch branch, String name, String description, Integer capacity, String equipment);

    /**
     * Obtiene un salón por ID.
     * 
     * @param id ID del salón
     * @return Salón encontrado
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no existe
     */
    Room findById(Long id);

    /**
     * Obtiene todos los salones de una sucursal.
     * 
     * @param branch Sucursal
     * @return Lista de salones
     */
    List<Room> findByBranch(Branch branch);

    /**
     * Obtiene todos los salones activos de una sucursal.
     * 
     * @param branch Sucursal
     * @return Lista de salones activos
     */
    List<Room> findActiveByBranch(Branch branch);

    /**
     * Actualiza un salón.
     * 
     * @param roomId ID del salón
     * @param name Nuevo nombre (opcional)
     * @param description Nueva descripción (opcional)
     * @param capacity Nueva capacidad (opcional)
     * @param equipment Nuevo equipamiento (opcional)
     * @return Salón actualizado
     */
    Room update(Long roomId, String name, String description, Integer capacity, String equipment);

    /**
     * Desactiva un salón (soft delete).
     * Valida que no haya turnos guardados antes de eliminar.
     * Elimina automáticamente todos los horarios disponibles y desasigna profesionales.
     * 
     * @param roomId ID del salón
     * @throws com.vinda.vinda.exception.InvalidEntityException si hay turnos guardados
     */
    void deactivate(Long roomId);

    /**
     * Activa un salón.
     * 
     * @param roomId ID del salón
     */
    void activate(Long roomId);
}

