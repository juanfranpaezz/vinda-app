package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.scheduleset.*;
import com.vinda.vinda.model.entity.ProfessionalSchedule;

import java.util.List;

/**
 * Servicio para gestión de Conjuntos de Horarios (Schedule Sets).
 * 
 * Un Schedule Set agrupa múltiples bloques de horario bajo un mismo identificador,
 * facilitando su gestión, visualización y eliminación masiva.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
public interface ScheduleSetService {
    
    // ===== CRUD BÁSICO =====
    
    /**
     * Crea un nuevo conjunto de horarios y genera automáticamente los bloques.
     * @param professionalId ID del profesional
     * @param companyId ID de la empresa (nullable para independientes)
     * @param dto Datos del conjunto a crear
     * @return DTO del conjunto creado con sus bloques
     * @throws com.vinda.vinda.exception.NotFoundException Si el profesional o empresa no existe
     * @throws com.vinda.vinda.exception.BadRequestException Si ya existe un conjunto activo con el mismo nombre
     */
    ScheduleSetDTO createScheduleSet(Long professionalId, Long companyId, ScheduleSetCreateRequestDTO dto);
    
    /**
     * Obtiene el detalle completo de un conjunto incluyendo todos sus bloques.
     * @param id ID del conjunto
     * @return DTO del conjunto con bloques
     * @throws com.vinda.vinda.exception.NotFoundException Si el conjunto no existe
     */
    ScheduleSetDTO getScheduleSetById(Long id);
    
    /**
     * Lista todos los conjuntos de un profesional en una empresa.
     * @param professionalId ID del profesional
     * @param companyId ID de la empresa
     * @return Lista de resúmenes de conjuntos
     */
    List<ScheduleSetSummaryDTO> getScheduleSetsByProfessional(Long professionalId, Long companyId);
    
    /**
     * Actualiza un conjunto existente.
     * Los bloques antiguos se eliminan y se regeneran automáticamente.
     * @param id ID del conjunto
     * @param dto Nuevos datos del conjunto
     * @return DTO del conjunto actualizado
     * @throws com.vinda.vinda.exception.NotFoundException Si el conjunto no existe
     * @throws com.vinda.vinda.exception.BadRequestException Si el nuevo nombre ya existe
     */
    ScheduleSetDTO updateScheduleSet(Long id, ScheduleSetCreateRequestDTO dto);
    
    /**
     * Elimina un conjunto (soft delete).
     * Marca el conjunto y sus bloques como inactivos.
     * @param id ID del conjunto
     * @throws com.vinda.vinda.exception.NotFoundException Si el conjunto no existe
     */
    void deleteScheduleSet(Long id);
    
    /**
     * Elimina físicamente un conjunto y todos sus bloques.
     * @param id ID del conjunto
     * @throws com.vinda.vinda.exception.NotFoundException Si el conjunto no existe
     */
    void hardDeleteScheduleSet(Long id);
    
    // ===== OPERACIONES AVANZADAS =====
    
    /**
     * Obtiene todos los bloques de un conjunto.
     * @param scheduleSetId ID del conjunto
     * @return Lista de bloques
     */
    List<ProfessionalSchedule> getScheduleBlocksBySet(Long scheduleSetId);
    
    /**
     * Genera una vista previa sin persistir datos.
     * Muestra cuántos bloques se generarían con la configuración dada.
     * @param dto Datos del conjunto a previsualizar
     * @return Preview con totales y bloques de ejemplo
     */
    ScheduleSetPreviewDTO previewScheduleSet(ScheduleSetCreateRequestDTO dto);
    
    // ===== ELIMINACIÓN MASIVA =====
    
    /**
     * Elimina todos los bloques de un conjunto.
     * @param scheduleSetId ID del conjunto
     * @return Cantidad de bloques eliminados
     */
    int deleteScheduleBlocksBySet(Long scheduleSetId);
    
    /**
     * Elimina bloques por criterios flexibles.
     * Soporta eliminación por: conjunto, rango de fechas, días de semana, horario específico.
     * @param criteria Criterios de eliminación
     * @return Cantidad de bloques eliminados
     */
    int deleteScheduleBlocksByCriteria(DeleteScheduleCriteriaDTO criteria);
    
    // ===== ACTIVACIÓN/DESACTIVACIÓN =====
    
    /**
     * Activa un conjunto y todos sus bloques.
     * @param id ID del conjunto
     * @throws com.vinda.vinda.exception.NotFoundException Si el conjunto no existe
     */
    void activateScheduleSet(Long id);
    
    /**
     * Desactiva un conjunto y todos sus bloques sin eliminarlos.
     * @param id ID del conjunto
     * @throws com.vinda.vinda.exception.NotFoundException Si el conjunto no existe
     */
    void deactivateScheduleSet(Long id);
    
    // ===== DUPLICACIÓN =====
    
    /**
     * Crea una copia de un conjunto existente con un nuevo nombre.
     * @param id ID del conjunto a duplicar
     * @param newName Nombre para el duplicado
     * @return DTO del nuevo conjunto creado
     * @throws com.vinda.vinda.exception.NotFoundException Si el conjunto no existe
     * @throws com.vinda.vinda.exception.BadRequestException Si el nuevo nombre ya existe
     */
    ScheduleSetDTO duplicateScheduleSet(Long id, String newName);
}

