package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.dto.AppointmentSummaryDTO;
import com.vinda.vinda.dto.ScheduleBlockDTO;
import com.vinda.vinda.dto.ScheduleBlockWithStatusDTO;
import com.vinda.vinda.dto.ScheduleOverviewDTO;
import com.vinda.vinda.dto.ScheduleUpdateResultDTO;
import com.vinda.vinda.dto.SchedulePatternRequestDTO;
import com.vinda.vinda.dto.SchedulePatternResponseDTO;
import com.vinda.vinda.dto.DayScheduleConfigDTO;
import com.vinda.vinda.dto.ScheduleChangeRequestDTO;
import com.vinda.vinda.dto.ProfessionalDetailDTO;
import com.vinda.vinda.dto.ProfessionalListItemDTO;
import com.vinda.vinda.dto.CompanySummaryDTO;
import com.vinda.vinda.model.dto.scheduleset.ScheduleSetPreviewDTO;
import com.vinda.vinda.model.dto.schedule.CompleteProfessionalScheduleDTO;
import com.vinda.vinda.model.dto.schedule.ProfessionalScheduleItemDTO;
import com.vinda.vinda.model.dto.schedule.RoomScheduleAssignmentDTO;
import com.vinda.vinda.model.dto.schedule.RoomBasicInfoDTO;
import com.vinda.vinda.model.dto.schedule.ProfessionalBasicInfoDTO;
import com.vinda.vinda.model.dto.schedule.CompanyInfoDTO;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidScheduleException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.model.enums.ScheduleChangeStatus;
import com.vinda.vinda.model.enums.ScheduleChangeType;
import com.vinda.vinda.model.enums.ScheduleSource;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.ScheduleManagementService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.CompanyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de gestión de horarios.
 * ✅ LIMPIO: No usa tablas deprecadas (appointment_participants, room_schedule_templates)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleManagementServiceImpl implements ScheduleManagementService {

    private final ProfessionalSchedulePermissionRepository permissionRepository;
    private final ScheduleChangeRequestRepository changeRequestRepository;
    private final ProfessionalScheduleRepository scheduleRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository roomAssignmentRepository;
    private final com.vinda.vinda.repository.RoomRepository roomRepository;
    private final RealTimeNotificationService notificationService;
    private final ProfessionalProfileService professionalProfileService;
    private final CompanyService companyService;
    private final ObjectMapper objectMapper;
    
    // ❌ ELIMINADO: appointmentParticipantRepository (deprecado - V12+)
    // ❌ ELIMINADO: roomScheduleTemplateRepository (deprecado - V1.1+)

    @Override
    @Transactional(readOnly = true)
    public boolean canManageScheduleDirectly(ProfessionalProfile professional, Company company) {
        Optional<ProfessionalSchedulePermission> permission = 
            permissionRepository.findByProfessionalAndCompany(professional.getId(), company.getId());
        
        return permission.map(ProfessionalSchedulePermission::getAllowsFullManagement).orElse(false);
    }

    @Override
    @Transactional
    public ScheduleUpdateResultDTO updateProfessionalSchedule(
            ProfessionalProfile professional,
            Company company,
            UserAccount requester,
            List<ScheduleBlockDTO> newSchedule) {

        // ✅ FIX: Si el requester es el mismo profesional, actualizar directamente (sin verificación)
        boolean isSelfAssignment = requester != null && 
            professional.getUserAccount() != null &&
            requester.getId().equals(professional.getUserAccount().getId());
        
        if (isSelfAssignment) {
            log.info("[OK] Self-assignment detected: User {} is updating their own schedule (Professional {})",
                requester.getId(), professional.getId());
            
            // Actualizar directamente (el profesional se actualiza a sí mismo)
            updateScheduleDirectly(professional, company, newSchedule);
            
            log.info("Schedule updated directly (self-assignment) for professional {} in company {}", 
                     professional.getId(), company.getId());
            
            return ScheduleUpdateResultDTO.builder()
                .success(true)
                .updatedDirectly(true)
                .message("Horarios actualizados exitosamente")
                .build();
        }

        boolean canManageDirectly = canManageScheduleDirectly(professional, company);

        if (canManageDirectly) {
            // Actualizar directamente
            updateScheduleDirectly(professional, company, newSchedule);
            
            // Notificar al profesional
            Map<String, Object> notificationData = new HashMap<>();
            notificationData.put("companyName", company.getName());
            notificationData.put("changesCount", newSchedule.size());
            notificationService.createAndSendNotification(
                professional.getUserAccount(),
                NotificationType.SCHEDULE_UPDATED_DIRECTLY,
                notificationData
            );
            
            log.info("Schedule updated directly for professional {} in company {}", 
                     professional.getId(), company.getId());
            
            return ScheduleUpdateResultDTO.builder()
                .success(true)
                .updatedDirectly(true)
                .message("Horarios actualizados exitosamente")
                .build();
                
        } else {
            // Crear solicitud de cambio
            ScheduleChangeRequest request = createChangeRequest(
                professional, company, requester, newSchedule
            );
            
            // Notificar al profesional
            Map<String, Object> notificationData = new HashMap<>();
            notificationData.put("requestId", request.getId());
            notificationData.put("companyName", company.getName());
            notificationData.put("changesCount", newSchedule.size());
            notificationService.createAndSendNotification(
                professional.getUserAccount(),
                NotificationType.SCHEDULE_CHANGE_REQUEST,
                notificationData
            );
            
            log.info("Schedule change request created: {} for professional {} in company {}", 
                     request.getId(), professional.getId(), company.getId());
            
            return ScheduleUpdateResultDTO.builder()
                .success(true)
                .updatedDirectly(false)
                .requestId(request.getId())
                .message("Solicitud de cambio de horarios creada. El profesional debe aprobarla.")
                .build();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleOverviewDTO getProfessionalScheduleOverview(
            ProfessionalProfile professional,
            Company company,
            LocalDate startDate,
            LocalDate endDate) {

        // Obtener horarios disponibles
        List<ProfessionalSchedule> schedules = scheduleRepository
            .findByProfessionalAndCompanyAndIsActive(professional, company, true);

        List<ScheduleBlockWithStatusDTO> scheduleBlocks = schedules.stream()
            .map(this::toScheduleBlockWithStatus)
            .collect(Collectors.toList());

        // ✅ FIX V12+: Obtener turnos reservados directamente desde appointments usando professional_id
        LocalDateTime startDateTime = startDate.atStartOfDay();
        LocalDateTime endDateTime = endDate.plusDays(1).atStartOfDay();
        
        // Usar appointmentRepository con professional_id directo (V12+)
        List<Appointment> appointments = appointmentRepository
            .findByProfessionalAndCompanyAndDateBetween(professional, company, startDate, endDate)
            .stream()
            .filter(apt -> apt.getStatus() != com.vinda.vinda.model.enums.AppointmentStatus.CANCELLED)
            .collect(Collectors.toList());
        
        // Mapear a DTOs
        List<AppointmentSummaryDTO> appointmentSummaries = appointments.stream()
            .map(this::toAppointmentSummaryDTO)
            .collect(Collectors.toList());

        return ScheduleOverviewDTO.builder()
            .professionalId(professional.getId())
            .professionalName(professional.getFullName())
            .companyId(company.getId())
            .companyName(company.getName())
            .scheduleBlocks(scheduleBlocks)
            .appointments(appointmentSummaries)
            .startDate(startDate)
            .endDate(endDate)
            .build();
    }

    @Override
    @Transactional
    public void approveScheduleChange(Long requestId, Long professionalId, String responseMessage) {
        ScheduleChangeRequest request = changeRequestRepository.findById(requestId)
            .orElseThrow(() -> new EntityNotFoundException("ScheduleChangeRequest", requestId));

        // Validar que el profesional es el correcto
        if (!request.getProfessional().getId().equals(professionalId)) {
            throw new UnauthorizedException("No autorizado para aprobar esta solicitud");
        }

        // Validar que la solicitud esté pendiente
        if (request.getStatus() != ScheduleChangeStatus.PENDING) {
            throw new IllegalStateException("La solicitud no está pendiente");
        }

        // Aplicar cambios
        try {
            // ✅ SOPORTE PARA DOS FORMATOS:
            // 1. Formato estándar: List<ScheduleBlockDTO> (updateScheduleDirectly)
            // 2. Formato batch generation: Map con roomId, daysOfWeek, etc. (buildSchedulesForBatchApproval)
            
            String changeData = request.getChangeData();
            
            // Detectar formato por presencia de "roomId" (batch) vs array (standard)
            if (changeData.trim().startsWith("{") && changeData.contains("\"roomId\"")) {
                // Formato batch generation - crear schedules desde configuración
                applyBatchGenerationApproval(request);
                log.info("Applied batch generation approval for request {}", requestId);
            } else {
                // Formato estándar - usar updateScheduleDirectly
                List<ScheduleBlockDTO> newSchedule = objectMapper.readValue(
                    changeData,
                    new TypeReference<List<ScheduleBlockDTO>>() {}
                );
                updateScheduleDirectly(request.getProfessional(), request.getCompany(), newSchedule);
                log.info("Applied standard schedule update for request {}", requestId);
            }
        } catch (Exception e) {
            log.error("Error applying schedule changes for request {}", requestId, e);
            throw new RuntimeException("Error al aplicar cambios de horario", e);
        }

        // Actualizar solicitud usando método helper
        request.approve(responseMessage);
        changeRequestRepository.save(request);

        // Notificar al requester (owner) solo si existe (batch generation puede no tener requester)
        if (request.getRequestedBy() != null) {
            ProfessionalProfile professional = request.getProfessional();
            Map<String, Object> notificationData = new HashMap<>();
            notificationData.put("requestId", requestId);
            notificationData.put("professionalName", professional.getFullName());
            notificationData.put("responseMessage", responseMessage);
            notificationService.createAndSendNotification(
                request.getRequestedBy(),
                NotificationType.SCHEDULE_CHANGE_APPROVED,
                notificationData
            );
        }

        log.info("Schedule change request {} approved by professional {}", requestId, professionalId);
    }
    
    /**
     * Aplica la aprobación de un batch generation request.
     * Crea los professional_schedules desde la configuración almacenada en changeData.
     */
    private void applyBatchGenerationApproval(ScheduleChangeRequest request) throws Exception {
        // Parse changeData (formato Map con roomId, daysOfWeek, etc.)
        Map<String, Object> config = objectMapper.readValue(
            request.getChangeData(),
            new TypeReference<Map<String, Object>>() {}
        );
        
        Long roomId = ((Number) config.get("roomId")).longValue();
        @SuppressWarnings("unchecked")
        List<String> daysOfWeekStr = (List<String>) config.get("daysOfWeek");
        String startTimeStr = (String) config.get("startTime");
        String endTimeStr = (String) config.get("endTime");
        Integer slotDurationMinutes = (Integer) config.get("slotDurationMinutes");
        
        // Buscar la sala
        Room room = roomRepository.findById(roomId)
            .orElseThrow(() -> new EntityNotFoundException("Room", roomId));
        
        // Parsear días de semana
        List<Weekday> daysOfWeek = daysOfWeekStr.stream()
            .map(Weekday::valueOf)
            .collect(Collectors.toList());
        
        LocalTime startTime = LocalTime.parse(startTimeStr);
        LocalTime endTime = LocalTime.parse(endTimeStr);
        
        // Crear schedules
        Set<ProfessionalSchedule> schedulesToCreate = new HashSet<>();
        ProfessionalProfile professional = request.getProfessional();
        Company company = request.getCompany();
        
        for (Weekday weekday : daysOfWeek) {
            LocalTime currentTime = startTime;
            
            while (currentTime.plusMinutes(slotDurationMinutes).isBefore(endTime) ||
                   currentTime.plusMinutes(slotDurationMinutes).equals(endTime)) {
                
                LocalTime slotStart = currentTime;
                LocalTime slotEnd = currentTime.plusMinutes(slotDurationMinutes);
                
                // Verificar si ya existe
                boolean exists = scheduleRepository.existsByProfessionalAndCompanyAndWeekdayAndRoomAndStartTimeAndEndTime(
                    professional, company, weekday, room, slotStart, slotEnd
                );
                
                if (!exists) {
                    ProfessionalSchedule schedule = ProfessionalSchedule.builder()
                        .professional(professional)
                        .company(company)
                        .branch(room.getBranch())
                        .room(room)
                        .weekday(weekday)
                        .startTime(slotStart)
                        .endTime(slotEnd)
                        .source(ScheduleSource.ROOM_ASSIGNMENT)
                        .isActive(true)
                        .isEditable(false)
                        .build();
                    
                    schedulesToCreate.add(schedule);
                }
                
                currentTime = currentTime.plusMinutes(slotDurationMinutes);
            }
        }
        
        if (!schedulesToCreate.isEmpty()) {
            scheduleRepository.saveAll(schedulesToCreate);
            log.info("Created {} professional_schedules from batch approval", schedulesToCreate.size());
        } else {
            log.info("No new schedules needed (all already exist)");
        }
        
        // ✅ CAMBIAR APPOINTMENTS DE PENDING_PROFESSIONAL_APPROVAL → AVAILABLE
        LocalDate validFrom = config.get("validFrom") != null 
            ? LocalDate.parse((String) config.get("validFrom"))
            : LocalDate.now();
        LocalDate validUntil = config.get("validUntil") != null 
            ? LocalDate.parse((String) config.get("validUntil"))
            : validFrom.plusMonths(1);
        
        List<Appointment> pendingAppointments = appointmentRepository
            .findByProfessionalAndCompanyAndDateBetweenAndStatus(
                professional,
                company,
                validFrom,
                validUntil,
                com.vinda.vinda.model.enums.AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL
            );
        
        if (!pendingAppointments.isEmpty()) {
            pendingAppointments.forEach(apt -> apt.setStatus(com.vinda.vinda.model.enums.AppointmentStatus.AVAILABLE));
            appointmentRepository.saveAll(pendingAppointments);
            log.info("Updated {} appointments from PENDING_PROFESSIONAL_APPROVAL to AVAILABLE", 
                pendingAppointments.size());
        }
    }

    @Override
    @Transactional
    public void rejectScheduleChange(Long requestId, Long professionalId, String responseMessage) {
        ScheduleChangeRequest request = changeRequestRepository.findById(requestId)
            .orElseThrow(() -> new EntityNotFoundException("ScheduleChangeRequest", requestId));

        // Validar que el profesional es el correcto
        if (!request.getProfessional().getId().equals(professionalId)) {
            throw new UnauthorizedException("No autorizado para rechazar esta solicitud");
        }

        // Validar que la solicitud esté pendiente
        if (request.getStatus() != ScheduleChangeStatus.PENDING) {
            throw new IllegalStateException("La solicitud no está pendiente");
        }

        // Actualizar solicitud usando método helper
        request.reject(responseMessage);
        changeRequestRepository.save(request);
        
        // ✅ Si es batch generation, eliminar appointments PENDING_PROFESSIONAL_APPROVAL
        String changeData = request.getChangeData();
        if (changeData != null && changeData.trim().startsWith("{") && changeData.contains("\"roomId\"")) {
            try {
                // Parse para obtener fechas
                Map<String, Object> config = objectMapper.readValue(
                    changeData,
                    new TypeReference<Map<String, Object>>() {}
                );
                
                LocalDate validFrom = config.get("validFrom") != null 
                    ? LocalDate.parse((String) config.get("validFrom"))
                    : LocalDate.now();
                LocalDate validUntil = config.get("validUntil") != null 
                    ? LocalDate.parse((String) config.get("validUntil"))
                    : validFrom.plusMonths(1);
                
                List<Appointment> pendingAppointments = appointmentRepository
                    .findByProfessionalAndCompanyAndDateBetweenAndStatus(
                        request.getProfessional(),
                        request.getCompany(),
                        validFrom,
                        validUntil,
                        com.vinda.vinda.model.enums.AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL
                    );
                
                if (!pendingAppointments.isEmpty()) {
                    // Soft delete (isActive=false)
                    pendingAppointments.forEach(apt -> apt.setIsActive(false));
                    appointmentRepository.saveAll(pendingAppointments);
                    log.info("Soft-deleted {} PENDING_PROFESSIONAL_APPROVAL appointments after rejection", 
                        pendingAppointments.size());
                }
            } catch (Exception e) {
                log.warn("Could not delete pending appointments after rejection: {}", e.getMessage());
            }
        }

        // Notificar al requester (owner) solo si existe
        ProfessionalProfile professional = request.getProfessional();
        Map<String, Object> notificationData = new HashMap<>();
        notificationData.put("requestId", requestId);
        notificationData.put("professionalName", professional.getFullName());
        notificationData.put("responseMessage", responseMessage);
        notificationService.createAndSendNotification(
            request.getRequestedBy(),
            NotificationType.SCHEDULE_CHANGE_REJECTED,
            notificationData
        );

        log.info("Schedule change request {} rejected by professional {}", requestId, professionalId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleChangeRequestDTO> getPendingRequests(Long professionalId) {
        List<ScheduleChangeRequest> requests = changeRequestRepository
            .findByProfessionalIdAndStatus(professionalId, ScheduleChangeStatus.PENDING);

        return requests.stream()
            .map(this::toScheduleChangeRequestDTO)
            .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalDetailDTO getProfessionalDetails(Long professionalId, Long companyId) {
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);

        // Verificar asignación activa
        assignmentRepository
            .findByProfessionalAndCompany(professional, company)
            .orElseThrow(() -> new EntityNotFoundException(
                "ProfessionalCompanyAssignment for professional " + professionalId + " and company " + companyId));

        // Obtener todas las empresas del profesional
        List<ProfessionalCompanyAssignment> allAssignments = assignmentRepository
            .findByProfessionalAndIsActiveTrue(professional);

        List<CompanySummaryDTO> companies = allAssignments.stream()
            .map(a -> CompanySummaryDTO.builder()
                .id(a.getCompany().getId())
                .name(a.getCompany().getName())
                .role(a.getRole().name())
                .build())
            .collect(Collectors.toList());

        // Obtener permisos de horarios
        Optional<ProfessionalSchedulePermission> permission = permissionRepository
            .findByProfessionalAndCompany(professionalId, companyId);

        return ProfessionalDetailDTO.builder()
            .id(professional.getId())
            .fullName(professional.getFullName())
            .email(professional.getUserAccount().getEmail())
            .phone(professional.getPhone())
            .bio(professional.getBio())
            .avatarUrl(professional.getAvatarUrl())
            .allowsScheduleManagement(permission.map(ProfessionalSchedulePermission::getAllowsFullManagement).orElse(false))
            .companies(companies)
            .build();
    }

    @Override
    @Transactional
    public void expirePendingRequests() {
        List<ScheduleChangeRequest> expiredRequests = changeRequestRepository
            .findExpiredPendingRequests(TimezoneUtils.nowDateTimeFallback());

        for (ScheduleChangeRequest request : expiredRequests) {
            // Usar método helper de la entidad
            request.expire();
            changeRequestRepository.save(request);

            // Notificar al requester
            Map<String, Object> notificationData = new HashMap<>();
            notificationData.put("requestId", request.getId());
            notificationData.put("professionalName", request.getProfessional().getFullName());
            notificationService.createAndSendNotification(
                request.getRequestedBy(),
                NotificationType.SCHEDULE_CHANGE_REJECTED,
                notificationData
            );
        }

        log.info("Expired {} pending schedule change requests", expiredRequests.size());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppointmentSummaryDTO> getOccupiedSchedule(
            ProfessionalProfile professional,
            Company company,
            String range) {
        
        LocalDateTime startDate;
        LocalDateTime endDate;
        
        // Calcular rango de fechas según el parámetro
        switch (range.toLowerCase()) {
            case "week":
                startDate = TimezoneUtils.nowDateTimeFallback();
                endDate = startDate.plusDays(7);
                break;
            case "month":
                startDate = TimezoneUtils.nowDateTimeFallback();
                endDate = startDate.plusMonths(1);
                break;
            case "all":
            default:
                startDate = TimezoneUtils.nowDateTimeFallback();
                endDate = startDate.plusYears(1); // Máximo 1 año hacia adelante
                break;
        }
        
        // ✅ FIX V12+: Obtener appointments directamente usando professional_id (no usar appointment_participants)
        LocalDate startLocalDate = startDate.toLocalDate();
        LocalDate endLocalDate = endDate.toLocalDate();
        
        List<Appointment> filteredAppointments = appointmentRepository
            .findByProfessionalAndCompanyAndDateBetween(professional, company, startLocalDate, endLocalDate)
            .stream()
            .filter(apt -> apt.getStatus() != com.vinda.vinda.model.enums.AppointmentStatus.CANCELLED)
            .collect(Collectors.toList());
        
        log.debug("Found {} appointments for professional {} in company {} from {} to {}", 
                  filteredAppointments.size(), professional.getId(), company.getId(), startDate, endDate);
        
        // Convertir a DTOs
        return filteredAppointments.stream()
            .map(this::toAppointmentSummaryDTO)
            .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalListItemDTO> getCompanyProfessionals(Long companyId) {
        Company company = companyService.findById(companyId);
        
        // Obtener todas las asignaciones activas de profesionales en esta empresa
        List<ProfessionalCompanyAssignment> assignments = assignmentRepository
            .findByCompanyAndIsActiveTrue(company);
        
        return assignments.stream()
            .map(assignment -> {
                ProfessionalProfile professional = assignment.getProfessional();
                
                // Verificar si es el owner
                boolean isOwner = company.getOwner().getId().equals(professional.getUserAccount().getId());
                
                // Obtener permisos de horarios
                Optional<ProfessionalSchedulePermission> permission = permissionRepository
                    .findByProfessionalAndCompany(professional.getId(), companyId);
                boolean allowsFullManagement = permission
                    .map(ProfessionalSchedulePermission::getAllowsFullManagement)
                    .orElse(false);
                
                // Contar horarios disponibles
                int availableSchedulesCount = scheduleRepository
                    .findByProfessionalAndCompanyAndIsActive(professional, company, true)
                    .size();
                
                // ✅ FIX V12+: Contar turnos próximos usando professional_id directo
                LocalDate now = LocalDate.now();
                LocalDate futureDate = now.plusDays(30);
                
                int upcomingAppointmentsCount = (int) appointmentRepository
                    .findByProfessionalAndCompanyAndDateBetween(professional, company, now, futureDate)
                    .stream()
                    .filter(apt -> apt.getStatus() != com.vinda.vinda.model.enums.AppointmentStatus.CANCELLED)
                    .count();
                
                return ProfessionalListItemDTO.builder()
                    .id(professional.getId())
                    .fullName(professional.getFullName())
                    .email(professional.getUserAccount().getEmail())
                    .phone(professional.getPhone())
                    .avatarUrl(professional.getAvatarUrl())
                    .isOwner(isOwner)
                    .allowsFullManagement(allowsFullManagement)
                    .availableSchedulesCount(availableSchedulesCount)
                    .upcomingAppointmentsCount(upcomingAppointmentsCount)
                    .build();
            })
            .collect(Collectors.toList());
    }

    // ===== MÉTODOS PRIVADOS =====

    private void updateScheduleDirectly(
            ProfessionalProfile professional,
            Company company,
            List<ScheduleBlockDTO> newSchedule) {

        // ✅ Validación multi-tenant: Verificar que el profesional esté asignado a la empresa
        assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company)
            .orElseThrow(() -> new EntityNotFoundException(
                String.format("ProfessionalCompanyAssignment: Professional %d is not assigned to company %d", 
                    professional.getId(), company.getId())));

        // Desactivar horarios actuales de la empresa
        List<ProfessionalSchedule> currentSchedules = scheduleRepository
            .findByProfessionalAndCompanyAndIsActive(professional, company, true);

        currentSchedules.forEach(schedule -> schedule.setIsActive(false));
        scheduleRepository.saveAll(currentSchedules);

        // Crear nuevos horarios
        List<ProfessionalSchedule> newSchedules = newSchedule.stream()
            .map(dto -> ProfessionalSchedule.builder()
                .professional(professional)
                .company(company)
                .weekday(dto.getWeekday())
                .startTime(dto.getStartTime())
                .endTime(dto.getEndTime())
                .isActive(true)
                .build())
            .collect(Collectors.toList());

        scheduleRepository.saveAll(newSchedules);
    }

    private ScheduleChangeRequest createChangeRequest(
            ProfessionalProfile professional,
            Company company,
            UserAccount requester,
            List<ScheduleBlockDTO> newSchedule) {

        try {
            String proposedScheduleJson = objectMapper.writeValueAsString(newSchedule);

            ScheduleChangeRequest request = ScheduleChangeRequest.builder()
                .professional(professional)
                .company(company)
                .requestedBy(requester)
                .changeType(ScheduleChangeType.MODIFY)
                .status(ScheduleChangeStatus.PENDING)
                .changeData(proposedScheduleJson)
                .createdAt(TimezoneUtils.nowDateTimeFallback())
                .expiresAt(TimezoneUtils.nowDateTimeFallback().plusDays(7))
                .build();

            return changeRequestRepository.save(request);
        } catch (Exception e) {
            log.error("Error creating change request", e);
            throw new RuntimeException("Error al crear solicitud de cambio", e);
        }
    }

    // ===== MÉTODOS PRIVADOS DE MAPEO =====
    
    private ScheduleBlockWithStatusDTO toScheduleBlockWithStatus(ProfessionalSchedule schedule) {
        return ScheduleBlockWithStatusDTO.builder()
            .id(schedule.getId())
            .weekday(schedule.getWeekday())
            .startTime(schedule.getStartTime())
            .endTime(schedule.getEndTime())
            .isActive(schedule.getIsActive())
            .companyId(schedule.getCompany() != null ? schedule.getCompany().getId() : null)
            .branchId(schedule.getBranch() != null ? schedule.getBranch().getId() : null)
            .roomId(schedule.getRoom() != null ? schedule.getRoom().getId() : null)
            .build();
    }

    // ❌ ELIMINADO: toAppointmentSummary (simplificado)
    // ❌ ELIMINADO: mapToAppointmentSummaryDTO (deprecado, usaba appointment_participants)
    // ❌ ELIMINADO: toAppointmentSummaryWithDetails (duplicado)

    private ScheduleChangeRequestDTO toScheduleChangeRequestDTO(ScheduleChangeRequest request) {
        try {
            String changeData = request.getChangeData();
            List<ScheduleBlockDTO> proposedSchedule = null;
            String requesterMessage = request.getRequesterMessage();
            
            // ✅ DETECTAR FORMATO: batch (Map) vs estándar (List)
            LocalDate validFrom = null;
            LocalDate validUntil = null;
            
            if (changeData != null && changeData.trim().startsWith("{") && changeData.contains("\"roomId\"")) {
                // Formato batch generation - parsear como Map
                Map<String, Object> config = objectMapper.readValue(
                    changeData,
                    new TypeReference<Map<String, Object>>() {}
                );
                
                // Extraer validFrom y validUntil
                if (config.containsKey("validFrom")) {
                    validFrom = LocalDate.parse((String) config.get("validFrom"));
                }
                if (config.containsKey("validUntil")) {
                    validUntil = LocalDate.parse((String) config.get("validUntil"));
                }
                
                // Construir mensaje descriptivo desde config
                if (requesterMessage == null || requesterMessage.isBlank()) {
                    String roomName = (String) config.getOrDefault("roomName", "sala");
                    @SuppressWarnings("unchecked")
                    List<String> daysOfWeek = (List<String>) config.getOrDefault("daysOfWeek", List.of());
                    String startTime = (String) config.getOrDefault("startTime", "");
                    String endTime = (String) config.getOrDefault("endTime", "");
                    
                    requesterMessage = String.format(
                        "Solicitud de asignación de horarios en sala '%s': %s de %s a %s",
                        roomName, daysOfWeek, startTime, endTime
                    );
                }
                
                // Para batch, proposedSchedule queda null (no es un formato de bloques)
                proposedSchedule = List.of(); // Lista vacía para batch
                
            } else {
                // Formato estándar - parsear como List<ScheduleBlockDTO>
                proposedSchedule = objectMapper.readValue(
                    changeData,
                    new TypeReference<List<ScheduleBlockDTO>>() {}
                );
                
                if (requesterMessage == null || requesterMessage.isBlank()) {
                    requesterMessage = "Actualización de horarios solicitada";
                }
            }

            return ScheduleChangeRequestDTO.builder()
                .id(request.getId())
                .professionalId(request.getProfessional().getId())
                .professionalName(request.getProfessional().getFullName())
                .companyId(request.getCompany().getId())
                .companyName(request.getCompany().getName())
                .requesterId(request.getRequestedBy() != null ? request.getRequestedBy().getId() : null)
                .requesterEmail(request.getRequestedBy() != null ? request.getRequestedBy().getEmail() : null)
                .changeType(request.getChangeType().name())
                .status(request.getStatus().name())
                .proposedSchedule(proposedSchedule != null ? proposedSchedule : List.of())
                .requesterMessage(requesterMessage)
                .responseMessage(request.getResponseMessage())
                .respondedAt(request.getRespondedAt())
                .expiresAt(request.getExpiresAt())
                .createdAt(request.getCreatedAt())
                .isExpired(request.isExpired())
                .canBeResponded(request.canBeResponded())
                .changeData(changeData) // ✅ Incluir changeData completo para frontend
                .validFrom(validFrom) // ✅ Fecha inicio de validez
                .validUntil(validUntil) // ✅ Fecha fin de validez
                .build();
        } catch (Exception e) {
            log.error("Error converting ScheduleChangeRequest to DTO", e);
            throw new RuntimeException("Error al convertir solicitud de cambio", e);
        }
    }

    @Override
    @Transactional
    public SchedulePatternResponseDTO generateScheduleFromPattern(
            ProfessionalProfile professional,
            Company company,
            UserAccount requester,
            SchedulePatternRequestDTO pattern) {

        log.info("Generating schedule from pattern for professional {} in company {}", 
                 professional.getId(), company.getId());

        // Validar que la configuración genere al menos un bloque
        List<ScheduleBlockDTO> generatedBlocks = generateBlocksFromPattern(pattern);
        
        if (generatedBlocks.isEmpty()) {
            throw new InvalidScheduleException(
                "La configuración no genera ningún bloque válido de horario");
        }

        log.debug("Generated {} blocks from pattern", generatedBlocks.size());

        // Calcular estadísticas
        Map<com.vinda.vinda.model.enums.Weekday, Integer> blocksByDay = generatedBlocks.stream()
            .collect(Collectors.groupingBy(
                ScheduleBlockDTO::getWeekday,
                Collectors.collectingAndThen(Collectors.counting(), Long::intValue)
            ));

        // Generar resumen
        String summary = buildPatternSummary(generatedBlocks.size(), blocksByDay, pattern);

        // Aplicar los bloques usando el método existente
        ScheduleUpdateResultDTO updateResult = updateProfessionalSchedule(
            professional, company, requester, generatedBlocks
        );

        return SchedulePatternResponseDTO.builder()
            .generatedBlocks(generatedBlocks)
            .totalBlocks(generatedBlocks.size())
            .blocksByDay(blocksByDay)
            .summary(summary)
            .appliedDirectly(updateResult.getUpdatedDirectly())
            .build();
    }

    /**
     * Genera bloques de horario desde un patrón recurrente.
     */
    private List<ScheduleBlockDTO> generateBlocksFromPattern(SchedulePatternRequestDTO pattern) {
        List<ScheduleBlockDTO> blocks = new ArrayList<>();

        for (DayScheduleConfigDTO dayConfig : pattern.getDayConfigs()) {
            // Validar que el turno quepa en el horario del día
            if (dayConfig.getDurationInMinutes() < pattern.getSlotDurationMinutes()) {
                throw new InvalidScheduleException(
                    String.format("El turno de %d minutos no cabe en el horario del día %s (%s - %s)",
                        pattern.getSlotDurationMinutes(),
                        dayConfig.getWeekday().getDisplayName(),
                        dayConfig.getStartTime(),
                        dayConfig.getEndTime())
                );
            }

            java.time.LocalTime currentTime = dayConfig.getStartTime();
            java.time.LocalTime endTime = dayConfig.getEndTime();

            while (canFitSlot(currentTime, endTime, pattern.getSlotDurationMinutes())) {
                // Verificar si cae en pausa de almuerzo
                if (isInLunchBreak(currentTime, pattern)) {
                    currentTime = pattern.getLunchBreakEnd();
                    continue;
                }

                // Calcular endTime del slot
                java.time.LocalTime slotEnd = currentTime.plusMinutes(pattern.getSlotDurationMinutes());

                // Verificar que el slot completo no sobrepase el endTime del día
                if (slotEnd.isAfter(endTime)) {
                    break;
                }

                // Verificar que el slot no cruce la pausa de almuerzo
                if (pattern.getLunchBreakStart() != null && 
                    slotEnd.isAfter(pattern.getLunchBreakStart()) && 
                    currentTime.isBefore(pattern.getLunchBreakStart())) {
                    // El slot cruzaría la pausa de almuerzo, no agregarlo
                    currentTime = pattern.getLunchBreakEnd();
                    continue;
                }

                // Crear bloque
                blocks.add(ScheduleBlockDTO.builder()
                    .weekday(dayConfig.getWeekday())
                    .startTime(currentTime)
                    .endTime(slotEnd)
                    .build());

                // Avanzar al siguiente slot
                currentTime = slotEnd.plusMinutes(pattern.getBreakBetweenSlotsMinutes());
            }
        }

        return blocks;
    }

    /**
     * Verifica si un slot de la duración especificada cabe desde currentTime hasta endTime.
     */
    private boolean canFitSlot(java.time.LocalTime currentTime, java.time.LocalTime endTime, int slotDurationMinutes) {
        return currentTime.plusMinutes(slotDurationMinutes).compareTo(endTime) <= 0;
    }

    /**
     * Verifica si un tiempo cae dentro de la pausa de almuerzo.
     */
    private boolean isInLunchBreak(java.time.LocalTime time, SchedulePatternRequestDTO pattern) {
        if (pattern.getLunchBreakStart() == null || pattern.getLunchBreakEnd() == null) {
            return false;
        }
        return !time.isBefore(pattern.getLunchBreakStart()) && time.isBefore(pattern.getLunchBreakEnd());
    }

    /**
     * Construye un resumen legible del patrón generado.
     */
    private String buildPatternSummary(int totalBlocks, Map<com.vinda.vinda.model.enums.Weekday, Integer> blocksByDay, SchedulePatternRequestDTO pattern) {
        List<String> days = blocksByDay.keySet().stream()
            .sorted(Comparator.comparingInt(com.vinda.vinda.model.enums.Weekday::getValue))
            .map(com.vinda.vinda.model.enums.Weekday::getDisplayName)
            .collect(Collectors.toList());
        
        String daysStr = String.join("-", days);
        
        return String.format("%d bloques generados para %s (turnos de %d min)", 
            totalBlocks, daysStr, pattern.getSlotDurationMinutes());
    }

    @Override
    @Transactional(readOnly = true)
    public CompleteProfessionalScheduleDTO getCompleteProfessionalSchedule(
            ProfessionalProfile professional,
            Company company,
            LocalDate startDate,
            LocalDate endDate) {
        
        log.debug("Getting complete schedule for professional {} in company {} from {} to {}", 
                  professional.getId(), company.getId(), startDate, endDate);
        
        // 1. Obtener horarios propios del profesional en esta empresa
        List<ProfessionalSchedule> professionalSchedules = scheduleRepository
            .findByProfessionalAndCompanyAndIsActive(professional, company, true);
        
        List<ProfessionalScheduleItemDTO> scheduleItems = professionalSchedules.stream()
            .map(this::toProfessionalScheduleItemDTO)
            .collect(Collectors.toList());
        
        log.debug("Found {} professional schedules", scheduleItems.size());
        
        // 2. ✅ FIX V1.1+: Obtener asignaciones de sala ACEPTADAS del profesional
        // ⚠️ NOTA: room_schedule_templates fue ELIMINADA en V1.1
        // Ahora los horarios de sala vienen desde ProfessionalSchedule con source='ROOM_ASSIGNMENT'
        
        List<com.vinda.vinda.model.entity.ProfessionalRoomAssignment> roomAssignments = roomAssignmentRepository
            .findAcceptedByProfessionalId(professional.getId())
            .stream()
            .filter(assignment -> assignment.getRoom().getBranch().getCompany().getId().equals(company.getId()))
            .collect(Collectors.toList());
        
        List<RoomScheduleAssignmentDTO> roomScheduleAssignments = new ArrayList<>();
        
        // ⚠️ CAMBIO: Ya NO obtenemos templates de room_schedule_templates (deprecada)
        // En su lugar, obtenemos ProfessionalSchedule con source='ROOM_ASSIGNMENT'
        for (com.vinda.vinda.model.entity.ProfessionalRoomAssignment assignment : roomAssignments) {
            Room room = assignment.getRoom();
            
            // Obtener horarios de tipo ROOM_ASSIGNMENT para esta sala
            List<ProfessionalSchedule> roomSchedules = scheduleRepository
                .findByProfessionalAndRoomAndIsActive(professional, room, Boolean.TRUE)
                .stream()
                .filter(schedule -> schedule.getSource() == com.vinda.vinda.model.enums.ScheduleSource.ROOM_ASSIGNMENT)
                .collect(Collectors.toList());
            
            // Obtener todos los profesionales asignados a esta sala
            List<com.vinda.vinda.model.entity.ProfessionalRoomAssignment> allRoomAssignments = roomAssignmentRepository
                .findByRoomAndIsActiveTrue(room);
            
            List<ProfessionalBasicInfoDTO> assignedProfessionals = allRoomAssignments.stream()
                .map(a -> ProfessionalBasicInfoDTO.builder()
                    .id(a.getProfessional().getId())
                    .fullName(a.getProfessional().getFullName())
                    .email(a.getProfessional().getUserAccount().getEmail())
                    .build())
                .collect(Collectors.toList());
            
            // Agrupar por día de la semana
            Map<Weekday, List<ProfessionalSchedule>> schedulesByDay = roomSchedules.stream()
                .collect(Collectors.groupingBy(ProfessionalSchedule::getWeekday));
            
            // Crear un DTO por día con horario consolidado
            for (Map.Entry<Weekday, List<ProfessionalSchedule>> entry : schedulesByDay.entrySet()) {
                Weekday weekday = entry.getKey();
                List<ProfessionalSchedule> daySchedules = entry.getValue();
                
                // Calcular rango completo (min startTime, max endTime)
                LocalTime minStart = daySchedules.stream()
                    .map(ProfessionalSchedule::getStartTime)
                    .min(LocalTime::compareTo)
                    .orElse(LocalTime.of(9, 0));
                
                LocalTime maxEnd = daySchedules.stream()
                    .map(ProfessionalSchedule::getEndTime)
                    .max(LocalTime::compareTo)
                    .orElse(LocalTime.of(18, 0));
                
                RoomScheduleAssignmentDTO dto = RoomScheduleAssignmentDTO.builder()
                    .assignmentId(assignment.getId())
                    .room(RoomBasicInfoDTO.builder()
                        .id(room.getId())
                        .name(room.getName())
                        .branchId(room.getBranch().getId())
                        .branchName(room.getBranch().getName())
                        .capacity(room.getCapacity())
                        .build())
                    .templateId(null)  // Ya no existe template
                    .daysOfWeek(List.of(weekday))
                    .startTime(minStart)
                    .endTime(maxEnd)
                    .capacity(room.getCapacity())
                    .assignedProfessionals(assignedProfessionals)
                    .build();
                
                roomScheduleAssignments.add(dto);
            }
        }
        
        log.debug("Found {} room schedule assignments", roomScheduleAssignments.size());
        
        // 3. ✅ V14: Obtener SOLO appointments reales de la BDD (no generar slots disponibles)
        // 
        // DECISIÓN ARQUITECTÓNICA: Este endpoint retorna únicamente appointments que existen en la base de datos.
        // NO genera slots disponibles basándose en ProfessionalSchedule (eso se hace en otros endpoints).
        // 
        // Razón: El owner/profesional necesita ver exactamente qué turnos están reservados/confirmados,
        // no una proyección teórica de disponibilidad. Los slots disponibles se calculan dinámicamente
        // en el frontend o en endpoints específicos de disponibilidad.
        //
        // Si en el futuro se necesita incluir slots disponibles, usar generateAllTimeSlotsForRange().
        List<Appointment> realAppointments = appointmentRepository
            .findByProfessionalAndCompanyAndDateBetween(
                professional, 
                company, 
                startDate, 
                endDate
            )
            .stream()
            // ✅ FILTRO ADICIONAL EN MEMORIA: Asegurar que solo consideramos appointments de salas activas
            .filter(a -> a.getRoom() != null && Boolean.TRUE.equals(a.getRoom().getIsActive()))
            // ✅ FILTRAR: No mostrar appointments PENDING_PROFESSIONAL_APPROVAL
            .filter(a -> a.getStatus() != com.vinda.vinda.model.enums.AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL)
            .collect(Collectors.toList());
        
        List<AppointmentSummaryDTO> appointmentDTOs = realAppointments.stream()
            .map(this::toAppointmentSummaryDTO)
            .collect(Collectors.toList());
        
        log.debug("Loaded {} real appointments from DB (no generated slots)", appointmentDTOs.size());
        
        // 4. Construir CompanyInfoDTO
        CompanyInfoDTO companyInfo = CompanyInfoDTO.builder()
            .id(company.getId())
            .name(company.getName())
            .color(generateCompanyColor(company.getId()))
            .build();
        
        // 5. Construir DTO completo
        return CompleteProfessionalScheduleDTO.builder()
            .professionalSchedules(scheduleItems)
            .roomScheduleAssignments(roomScheduleAssignments)
            .appointments(appointmentDTOs)
            .company(companyInfo)
            .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompleteProfessionalScheduleDTO> getAllSchedulesForProfessional(
            ProfessionalProfile professional,
            LocalDate startDate,
            LocalDate endDate) {
        
        log.debug("Getting all schedules for professional {} from {} to {}", 
                  professional.getId(), startDate, endDate);
        
        // 1. Obtener todas las empresas donde el profesional trabaja (solo activas)
        List<com.vinda.vinda.model.entity.ProfessionalCompanyAssignment> assignments = assignmentRepository
            .findByProfessionalAndIsActiveTrue(professional);
        
        List<Company> companies = assignments.stream()
            .map(com.vinda.vinda.model.entity.ProfessionalCompanyAssignment::getCompany)
            .distinct()
            .collect(Collectors.toList());
        
        log.debug("Professional works in {} companies", companies.size());
        
        // 2. Obtener horarios completos para cada empresa
        List<CompleteProfessionalScheduleDTO> allSchedules = companies.stream()
            .map(company -> getCompleteProfessionalSchedule(professional, company, startDate, endDate))
            .collect(Collectors.toList());
        
        log.debug("Retrieved complete schedules for {} companies", allSchedules.size());
        
        return allSchedules;
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<CompleteProfessionalScheduleDTO> getAllSchedulesForProfessional(
            ProfessionalProfile professional,
            LocalDate startDate,
            LocalDate endDate,
            Long companyId) {
        
        log.debug("Getting schedules for professional {} from {} to {} (filtered by companyId: {})", 
                  professional.getId(), startDate, endDate, companyId);
        
        // Buscar la empresa específica (lanza EntityNotFoundException si no existe)
        Company company = companyService.findById(companyId);
        
        // Verificar que el profesional trabaje en esta empresa
        boolean worksInCompany = assignmentRepository
            .findByProfessionalAndIsActiveTrue(professional)
            .stream()
            .anyMatch(assignment -> assignment.getCompany().getId().equals(companyId));
        
        if (!worksInCompany) {
            log.warn("Professional {} does not work in company {}", professional.getId(), companyId);
            return List.of(); // Retornar lista vacía si no trabaja en esa empresa
        }
        
        // Obtener horarios completos solo para esta empresa
        CompleteProfessionalScheduleDTO schedule = getCompleteProfessionalSchedule(
                professional, company, startDate, endDate);
        
        log.debug("Retrieved schedule for company {} ({})", company.getId(), company.getName());
        
        // Retornar lista con un solo elemento (la empresa filtrada)
        return List.of(schedule);
    }

    private ProfessionalScheduleItemDTO toProfessionalScheduleItemDTO(ProfessionalSchedule schedule) {
        RoomBasicInfoDTO roomInfo = null;
        if (schedule.getRoom() != null) {
            Room room = schedule.getRoom();
            roomInfo = RoomBasicInfoDTO.builder()
                .id(room.getId())
                .name(room.getName())
                .branchId(room.getBranch() != null ? room.getBranch().getId() : null)
                .branchName(room.getBranch() != null ? room.getBranch().getName() : null)
                .capacity(room.getCapacity())
                .build();
        }
        
        return ProfessionalScheduleItemDTO.builder()
            .id(schedule.getId())
            .weekday(schedule.getWeekday())
            .startTime(schedule.getStartTime())
            .endTime(schedule.getEndTime())
            .source(schedule.getSource().name())  // Convertir ENUM a String
            .roomAssignmentId(schedule.getRoomAssignmentId())
            .isEditable(schedule.getIsEditable())
            .room(roomInfo)
            .isActive(schedule.getIsActive())
            .build();
    }

    private AppointmentSummaryDTO toAppointmentSummaryDTO(Appointment appointment) {
        // ✅ FIX: Usar appointment.professional directamente (V12+)
        // El professional_id está directamente en appointments desde V12
        
        // Buscar clientes en AppointmentClient (V1.0) o usar client_id legacy
        List<String> clientNames = new ArrayList<>();
        Long firstClientId = null;
        
        // TODO V1.0: Obtener clientes desde appointment_clients cuando esté implementado
        // Por ahora usar el campo legacy client_id si existe
        if (appointment.getClient() != null) {
            clientNames.add(appointment.getClient().getFullName());
            firstClientId = appointment.getClient().getId();
        } else if (appointment.getClientName() != null && !appointment.getClientName().isEmpty()) {
            clientNames.add(appointment.getClientName());
        }
        
        return AppointmentSummaryDTO.builder()
            .id(appointment.getId())
            .professionalId(appointment.getProfessional() != null ? appointment.getProfessional().getId() : null)
            .professionalName(appointment.getProfessional() != null ? appointment.getProfessional().getFullName() : null)
            .clientId(firstClientId)
            .clientName(!clientNames.isEmpty() ? String.join(", ", clientNames) : null)
            .serviceName(appointment.getService() != null ? appointment.getService().getName() : null)
            .startAt(appointment.getStartAt())
            .endAt(appointment.getEndAt())
            // V14: Agregar campos separados para frontend
            .date(appointment.getDate())
            .startTime(appointment.getStartTime())
            .endTime(appointment.getEndTime())
            .status(appointment.getStatus())
            .roomId(appointment.getRoom() != null ? appointment.getRoom().getId() : null)
            .roomName(appointment.getRoom() != null ? appointment.getRoom().getName() : null)
            // V14: Agregar branch info
            .branchId(appointment.getBranch() != null ? appointment.getBranch().getId() : null)
            .branchName(appointment.getBranch() != null ? appointment.getBranch().getName() : null)
            .modality(appointment.getModality() != null ? appointment.getModality().name() : null)
            .notes(appointment.getCancellationReason())
            .build();
    }
    
    // ❌ ELIMINADO: método toAppointmentSummaryDTO(appointment, participants) obsoleto

    /**
     * Genera un color único y consistente para cada empresa basado en su ID.
     * Usa un hash para generar colores agradables y diferenciables.
     */
    private String generateCompanyColor(Long companyId) {
        // Paleta de colores profesionales para empresas
        String[] colors = {
            "#3b82f6", // Blue
            "#10b981", // Green
            "#f59e0b", // Amber
            "#ef4444", // Red
            "#8b5cf6", // Purple
            "#06b6d4", // Cyan
            "#ec4899", // Pink
            "#84cc16", // Lime
            "#f97316", // Orange
            "#6366f1"  // Indigo
        };
        
        int index = (int) (companyId % colors.length);
        return colors[index];
    }
    
    /**
     * Crea un DTO para un turno DISPONIBLE (no reservado).
     */
    private AppointmentSummaryDTO createAvailableTimeSlot(
            ProfessionalProfile professional,
            Company company,
            LocalDateTime startAt,
            LocalDateTime endAt,
            RoomBasicInfoDTO room,
            Integer capacity) {
        
        return AppointmentSummaryDTO.builder()
            .id(null)  // No tiene ID porque no es un appointment real
            .professionalId(professional.getId())
            .professionalName(professional.getFullName())
            .clientId(null)
            .clientName(null)  // Sin cliente = disponible
            .serviceName(null)
            .startAt(startAt)
            .endAt(endAt)
            // V14: Agregar campos separados para frontend
            .date(startAt.toLocalDate())
            .startTime(startAt.toLocalTime())
            .endTime(endAt.toLocalTime())
            .status(com.vinda.vinda.model.enums.AppointmentStatus.AVAILABLE)
            .roomId(room != null ? room.getId() : null)
            .roomName(room != null ? room.getName() : null)
            // V14: Agregar branch info (si existe en room)
            .branchId(null)  // TODO: obtener de room si es necesario
            .branchName(null)
            .modality(null)
            .notes("Disponible")
            .build();
    }
}
