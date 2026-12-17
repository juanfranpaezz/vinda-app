package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.service.EntitlementService;
import com.vinda.vinda.service.RoomService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Implementación del servicio para gestionar salones.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de salones.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoomServiceImpl implements RoomService {

    private final RoomRepository roomRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProfessionalRoomAssignmentRepository assignmentRepository;
    private final EntityManager entityManager;
    // Pricing V4 D6.1 (2026-04-28) — gate de capacidad por plan: MAX_SALAS_POR_SUCURSAL
    // antes de crear. Sin esto, owner ESENCIAL crea infinitas salas (revenue leak).
    // El check evalua contra la sucursal con MAS salas en la company (ver
    // EntitlementServiceImpl.checkRoomsPerBranch), porque el cap es per-branch.
    private final EntitlementService entitlementService;

    @Override
    @Transactional
    public Room create(Branch branch, String name, String description, Integer capacity, String equipment) {
        // Pricing V4 D6.1 (2026-04-28) — Gate ANTES de persistir.
        // El check usa company.getId() y mira la branch con mas salas activas
        // (currentMaxRoomsInAnyBranch). ESENCIAL=1, ASISTENTE=3, SECRETARIA=5, OFICINA=ilim.
        // Nota: BranchServiceImpl.create() llama RoomService.create() para auto-seed
        // "Sala Principal" — pasa porque la branch recien creada tiene 0 salas (0<1=OK).
        entitlementService.enforce(branch.getCompany(), EntitlementType.ADD_ROOM_TO_BRANCH);

        log.debug("Creating room with name: {} for branch: {}", name, branch.getName());

        Room room = Room.builder()
                .branch(branch)
                .name(name)
                .description(description)
                .capacity(capacity)
                .equipment(equipment)
                .isActive(true)
                .build();

        room = roomRepository.save(room);
        log.info("Room created with id: {} and name: {}", room.getId(), room.getName());

        return room;
    }

    @Override
    @Transactional(readOnly = true)
    public Room findById(Long id) {
        return roomRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Room", id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Room> findByBranch(Branch branch) {
        log.debug("Finding rooms for branch: {}", branch.getName());
        return roomRepository.findByBranch(branch);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Room> findActiveByBranch(Branch branch) {
        log.debug("Finding active rooms for branch: {}", branch.getName());
        return roomRepository.findByBranchAndIsActiveTrue(branch);
    }

    @Override
    @Transactional
    public Room update(Long roomId, String name, String description, Integer capacity, String equipment) {
        log.debug("Updating room id: {}", roomId);

        Room room = findById(roomId);

        if (name != null) {
            room.setName(name);
        }
        if (description != null) {
            room.setDescription(description);
        }
        if (capacity != null) {
            room.setCapacity(capacity);
        }
        if (equipment != null) {
            room.setEquipment(equipment);
        }

        room = roomRepository.save(room);
        log.info("Room updated with id: {}", room.getId());

        return room;
    }

    @Override
    @Transactional
    public void deactivate(Long roomId) {
        log.debug("Deactivating room id: {}", roomId);

        Room room = findById(roomId);
        
        // Validar que no haya turnos guardados
        long bookedCount = appointmentRepository.countBookedAppointmentsByRoomId(roomId);
        if (bookedCount > 0) {
            throw new InvalidEntityException("Room", 
                String.format("No se puede eliminar la sala porque tiene %d turno(s) guardado(s). " +
                             "Debe cancelar o completar todos los turnos antes de eliminar la sala.", bookedCount));
        }
        
        // C-02: Soft-delete AVAILABLE appointments instead of hard delete.
        // Soft delete preserves referential integrity with linked records
        // (AppointmentRating, AppointmentReminderSent, CreditTransaction).
        // Native UPDATE bypasses @SQLRestriction so it finds all active rows.
        appointmentRepository.softDeleteAvailableByRoomId(roomId, room.getBranch().getCompany().getId());
        entityManager.flush(); // ✅ Flush inmediato para asegurar que se apliquen los cambios
        entityManager.clear(); // ✅ Limpiar cache de Hibernate para forzar recarga desde BD
        log.info("Soft-deleted available appointments for room {}", roomId);
        
        // Desasignar todos los profesionales de esta sala
        List<ProfessionalRoomAssignment> assignments = assignmentRepository.findActiveByRoomId(roomId);
        for (ProfessionalRoomAssignment assignment : assignments) {
            assignment.setIsActive(false);
            log.debug("Deactivating assignment id: {} for room {}", assignment.getId(), roomId);
        }
        assignmentRepository.saveAll(assignments);
        entityManager.flush(); // ✅ Flush inmediato
        entityManager.clear(); // ✅ Limpiar cache de Hibernate
        log.info("Deactivated {} professional assignments for room {}", assignments.size(), roomId);
        
        // Desactivar la sala (al final, después de eliminar appointments)
        room.setIsActive(false);
        room = roomRepository.save(room);
        entityManager.flush(); // ✅ Forzar flush para asegurar que se persista inmediatamente
        entityManager.clear(); // ✅ Limpiar cache de Hibernate para forzar recarga desde BD

        log.info("Room deactivated with id: {} (isActive={}) (soft-deleted available appointments, deactivated {} assignments)",
                 roomId, room.getIsActive(), assignments.size());
    }

    @Override
    @Transactional
    public void activate(Long roomId) {
        log.debug("Activating room id: {}", roomId);

        Room room = findById(roomId);
        room.setIsActive(true);
        roomRepository.save(room);

        log.info("Room activated with id: {}", roomId);
    }
}

