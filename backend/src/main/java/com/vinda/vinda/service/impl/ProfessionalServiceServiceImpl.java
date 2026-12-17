package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.service.RemoveServiceResult;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalService;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.service.ProfessionalServiceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProfessionalServiceServiceImpl implements ProfessionalServiceService {

    private final ProfessionalServiceRepository professionalServiceRepository;
    private final AppointmentRepository appointmentRepository;

    @Override
    @Transactional
    public void assignService(ProfessionalProfile professional, Service service, UserAccount assignedBy) {
        log.debug("Assigning service {} to professional {}", service.getId(), professional.getId());

        // Verificar si ya existe la asignación
        var existing = professionalServiceRepository
                .findByProfessionalAndService(professional, service)
                .orElse(null);

        if (existing != null) {
            if (!existing.getIsActive()) {
                // Reactivar si estaba inactiva
                existing.setIsActive(true);
                professionalServiceRepository.save(existing);
                log.info("Reactivated service assignment for professional {}", professional.getId());
            } else {
                log.warn("Service already assigned to professional {}", professional.getId());
            }
            return;
        }

        // Crear nueva asignación
        ProfessionalService newAssignment = ProfessionalService.builder()
                .professional(professional)
                .service(service)
                .assignedBy(assignedBy)
                .isActive(true)
                .build();

        professionalServiceRepository.save(newAssignment);
        log.info("Service {} assigned to professional {}", service.getId(), professional.getId());
    }

    @Override
    @Transactional
    public RemoveServiceResult removeService(ProfessionalProfile professional, Service service) {
        log.info("[INFO] [V18] Removing service {} from professional {} with appointment cleanup",
                service.getId(), professional.getId());

        // 1. Verificar que el profesional tenga el servicio asignado
        var assignment = professionalServiceRepository
                .findByProfessionalAndService(professional, service)
                .orElseThrow(() -> new IllegalStateException("Service not assigned to professional"));

        // 2. Buscar todos los appointments del profesional con este servicio
        List<Appointment> allAppointments = appointmentRepository
                .findByProfessionalAndService(professional, service);
        
        log.info("Found {} appointments with service {} for professional {}", 
                allAppointments.size(), service.getId(), professional.getId());

        // 3. Separar appointments por estado
        List<Appointment> availableAppointments = appointmentRepository
                .findAvailableByProfessionalAndService(professional, service);
        
        List<Appointment> reservedAppointments = appointmentRepository
                .findReservedByProfessionalAndService(professional, service);

        log.info("Breakdown: {} AVAILABLE (to delete), {} RESERVED (to orphan)",
                availableAppointments.size(), reservedAppointments.size());

        // 4. Eliminar appointments AVAILABLE (sin reservas)
        int deletedCount = 0;
        for (Appointment apt : availableAppointments) {
            try {
                appointmentRepository.delete(apt);
                deletedCount++;
                log.debug("Deleted AVAILABLE appointment {}", apt.getId());
            } catch (Exception e) {
                log.error("Error deleting AVAILABLE appointment {}: {}", apt.getId(), e.getMessage());
            }
        }

        // 5. Manejar appointments RESERVED (con reservas)
        // ✅ V18: Marcar como huérfanos (desasignar profesional pero mantener reservas)
        // Esto permite que el owner tome acción (reasignar, cancelar, etc.)
        List<Long> orphanedIds = new ArrayList<>();
        for (Appointment apt : reservedAppointments) {
            try {
                // Marcar como huérfano usando el método del modelo
                apt.markAsOrphaned();
                appointmentRepository.save(apt);
                orphanedIds.add(apt.getId());
                log.warn("[WARN] Appointment {} marked as orphaned (has reservations, professional unassigned)", apt.getId());
            } catch (Exception e) {
                log.error("Error marking appointment {} as orphaned: {}", apt.getId(), e.getMessage(), e);
                // NO agregar el ID si falló - el appointment sigue con el profesional
            }
        }

        // 6. Desactivar asignación de servicio
        assignment.setIsActive(false);
        professionalServiceRepository.save(assignment);

        // 7. Construir resultado
        String message = buildResultMessage(deletedCount, orphanedIds.size());
        
        RemoveServiceResult result = RemoveServiceResult.builder()
                .totalAffectedAppointments(allAppointments.size())
                .deletedAvailableAppointments(deletedCount)
                .orphanedReservedAppointments(orphanedIds.size())
                .orphanedAppointmentIds(orphanedIds)
                .message(message)
                .hasOrphanedReservedAppointments(!orphanedIds.isEmpty())
                .build();

        log.info("[OK] Service {} removed from professional {}. Result: {}",
                service.getId(), professional.getId(), message);

        return result;
    }
    
    @Override
    @Transactional(readOnly = true)
    public RemoveServiceResult previewRemoval(ProfessionalProfile professional, Service service) {
        log.info("🔍 [V18] Previewing removal of service {} from professional {}", 
                service.getId(), professional.getId());

        // 1. Verificar que el profesional tenga el servicio asignado
        var assignment = professionalServiceRepository
                .findByProfessionalAndService(professional, service);
        
        if (assignment.isEmpty()) {
            // No tiene el servicio asignado, retornar preview vacío
            return RemoveServiceResult.builder()
                    .totalAffectedAppointments(0)
                    .deletedAvailableAppointments(0)
                    .orphanedReservedAppointments(0)
                    .orphanedAppointmentIds(new ArrayList<>())
                    .message("El profesional no tiene este servicio asignado")
                    .hasOrphanedReservedAppointments(false)
                    .build();
        }

        // 2. Buscar todos los appointments del profesional con este servicio
        List<Appointment> allAppointments = appointmentRepository
                .findByProfessionalAndService(professional, service);
        
        // 3. Separar appointments por estado
        List<Appointment> availableAppointments = appointmentRepository
                .findAvailableByProfessionalAndService(professional, service);
        
        List<Appointment> reservedAppointments = appointmentRepository
                .findReservedByProfessionalAndService(professional, service);

        log.info("Preview: {} total appointments, {} AVAILABLE (would be deleted), {} RESERVED (would be orphaned)",
                allAppointments.size(), availableAppointments.size(), reservedAppointments.size());

        // 4. Recopilar IDs de appointments reservados
        List<Long> orphanedIds = reservedAppointments.stream()
                .map(Appointment::getId)
                .collect(Collectors.toList());

        // 5. Construir resultado preview
        String message = buildResultMessage(availableAppointments.size(), orphanedIds.size());
        
        return RemoveServiceResult.builder()
                .totalAffectedAppointments(allAppointments.size())
                .deletedAvailableAppointments(availableAppointments.size())
                .orphanedReservedAppointments(orphanedIds.size())
                .orphanedAppointmentIds(orphanedIds)
                .message(message)
                .hasOrphanedReservedAppointments(!orphanedIds.isEmpty())
                .build();
    }

    /**
     * ✅ V18: Construye mensaje descriptivo del resultado.
     */
    private String buildResultMessage(int deleted, int orphaned) {
        StringBuilder msg = new StringBuilder();
        
        if (deleted > 0) {
            msg.append(String.format("Se eliminaron %d turno%s sin reservas. ", 
                    deleted, deleted == 1 ? "" : "s"));
        }
        
        if (orphaned > 0) {
            msg.append(String.format("⚠️ %d turno%s con reservas no %s eliminado%s. ", 
                    orphaned, 
                    orphaned == 1 ? "" : "s",
                    orphaned == 1 ? "fue" : "fueron",
                    orphaned == 1 ? "" : "s"));
            msg.append("Debe reasignar o cancelar manualmente.");
        }
        
        if (deleted == 0 && orphaned == 0) {
            msg.append("No había turnos asignados.");
        }
        
        return msg.toString().trim();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Service> getActiveServices(ProfessionalProfile professional) {
        return professionalServiceRepository
                .findByProfessionalAndIsActive(professional, true)
                .stream()
                .map(ProfessionalService::getService)
                .filter(service -> service.getIsActive()) // ✅ Filtrar solo servicios activos (no archivados)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalProfile> getProfessionalsForService(Service service) {
        return professionalServiceRepository.findProfessionalsByService(service);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isProfessionalQualifiedForService(ProfessionalProfile professional, Service service) {
        // ✅ Primero verificar que el servicio esté activo
        if (!service.getIsActive()) {
            log.debug("Service {} is archived, professional not qualified", service.getId());
            return false;
        }
        
        var assignment = professionalServiceRepository
                .findByProfessionalAndService(professional, service)
                .orElse(null);

        return assignment != null && assignment.getIsActive();
    }
}

