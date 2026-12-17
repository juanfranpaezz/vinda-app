package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.appointment.AppointmentConflictDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsResponseDTO;
import com.vinda.vinda.model.dto.appointment.SingleAppointmentDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.service.AppointmentGenerationService;
import com.vinda.vinda.service.RoomService;
import com.vinda.vinda.utils.InputSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de generación masiva de appointments.
 *
 * NOTE (V1.0 → V2 roadmap): This service pre-generates appointments with status=AVAILABLE
 * in the database. That is a known anti-pattern (fills DB with rows that may never be used,
 * complicates schedule changes). The target architecture (V2) generates slots ON-THE-FLY
 * from professional_schedules and creates appointments only for non-AVAILABLE statuses.
 *
 * This class is the ACTIVE, sole implementation of AppointmentGenerationService and is
 * consumed by AppointmentGenerationController and OnboardingAIService. It is NOT deprecated —
 * the @Deprecated annotation was removed because it was misleading: Spring would emit a
 * compiler warning on every injection, and callers cannot switch to any alternative yet.
 * The V2 refactor is tracked as a future task (post-V1 launch).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentGenerationServiceImpl implements AppointmentGenerationService {

    private final AppointmentRepository appointmentRepository;
    private final ProfessionalScheduleRepository professionalScheduleRepository;
    private final RoomService roomService;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final com.vinda.vinda.repository.BatchRepository batchRepository;
    private final com.vinda.vinda.repository.ServiceRepository serviceRepository;
    private final com.vinda.vinda.service.ProfessionalServiceService professionalServiceService;
    private final com.vinda.vinda.repository.ProfessionalSchedulePermissionRepository schedulePermissionRepository;
    private final com.vinda.vinda.repository.ScheduleChangeRequestRepository scheduleChangeRequestRepository;
    private final com.vinda.vinda.service.RealTimeNotificationService notificationService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    private final com.vinda.vinda.utils.SecurityUtils securityUtils;
    private final com.vinda.vinda.service.UserAccountService userAccountService;
    private final com.vinda.vinda.service.HolidayService holidayService;
    private final com.vinda.vinda.service.ProfessionalAbsenceService professionalAbsenceService;
    private final com.vinda.vinda.repository.RoomRepository roomRepository;
    private final com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;

    @Override
    @Transactional
    public GenerateAppointmentsResponseDTO generateAppointments(Long roomId, GenerateAppointmentsDTO dto) {
        log.info("Generating appointments for room {} with config: {}", roomId, dto);

        // Validaciones básicas
        validateDTO(dto);

        // Pessimistic lock: serializa generación concurrente para la misma sala
        Room room = roomRepository.findByIdWithLock(roomId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Room", roomId));

        // REFACTOR B-BE-1 (2026-05-29): GUARD NO-OP modo dinámico.
        // Si TODOS los profesionales del DTO están en isDynamicSlots=true para la company de la sala,
        // no persistimos appointments AVAILABLE de filler. Los slots se calculan on-the-fly desde
        // ServiceScheduleRule (motor AvailabilityServiceImpl.buildAvailableRanges). Devolvemos 200 OK
        // con totalAppointmentsCreated=0 y un message claro para que el frontend trate la respuesta como
        // éxito idempotente (el dueño ya guardó las rules vía PUT /api/owner/dynamic-slots/.../schedule-rules
        // ANTES de este call en el flow actual de RoomScheduleModal.jsx).
        //
        // Caso mixto (un prof dinámico + otro clásico en el mismo DTO): por simplicidad V1.0-Laura
        // (1 prof por sala) el guard solo dispara con TODOS dinámicos. Si hay mix, caemos al flow clásico
        // y el caller verá una respuesta normal. Si en V1.1 aparece el caso real, refinamos a "filtrar
        // solo los clásicos" — para V1.0 lo dejamos así para reducir riesgo (CEO Q3=B Playwright tests
        // sólo cubren paths críticos Laura).
        //
        // Backward compat C4 (CRÍTICO): empresas SIN dynamic slots NO se ven afectadas — el guard solo
        // dispara cuando se cumple TODOS dinámicos. El flow legacy se preserva 100%.
        Company guardCompany = room.getBranch() != null ? room.getBranch().getCompany() : null;
        List<Long> guardProfIds = dto.getProfessionalIds() != null ? dto.getProfessionalIds() : new ArrayList<>();
        if (guardCompany != null && !guardProfIds.isEmpty()) {
            boolean allDynamic = true;
            for (Long pid : guardProfIds) {
                Optional<ProfessionalCompanyAssignment> assignOpt = professionalCompanyAssignmentRepository
                        .findByProfessionalIdAndCompanyIdAndIsActiveTrue(pid, guardCompany.getId());
                if (assignOpt.isEmpty() || !Boolean.TRUE.equals(assignOpt.get().getIsDynamicSlots())) {
                    allDynamic = false;
                    break;
                }
            }
            if (allDynamic) {
                log.info("[REFACTOR-B-BE-1] NO-OP: room {} all professionals {} are in dynamic mode — skipping AVAILABLE filler persistence. " +
                        "Slots are computed on-the-fly from ServiceScheduleRule.",
                        roomId, guardProfIds);
                return GenerateAppointmentsResponseDTO.builder()
                        .totalAppointmentsCreated(0)
                        .totalDays(0)
                        .slotsPerDay(0)
                        .professionalsCount(guardProfIds.size())
                        .batchId(null)
                        .message("Slots dinámicos activos — los horarios se calculan al momento de mostrarlos. No se persistieron turnos vacíos.")
                        .build();
            }
        }

        // ✅ Validar capacidad del turno vs capacidad física de la sala
        if (room.getCapacity() != null && dto.getCapacity() > room.getCapacity()) {
            log.warn("[WARN] Capacity warning: Appointment capacity ({}) exceeds room physical capacity ({})",
                     dto.getCapacity(), room.getCapacity());
        }
        
        // Determinar modo de operación de la empresa (#17 Cero Profesionales)
        com.vinda.vinda.model.entity.Company roomCompanyForMode =
                room.getBranch() != null ? room.getBranch().getCompany() : null;
        int minProfRequired = roomCompanyForMode != null && roomCompanyForMode.getMinProfessionalsRequired() != null
                ? roomCompanyForMode.getMinProfessionalsRequired() : 1;
        boolean isSpaceRentalMode = minProfRequired == 0;

        // WAVE-B4 fix CAT09-P-003 (audit 2026-04-25): batch load all professionals in 1 query
        // (was: N findById calls inside a loop, each cascading lazy loads on userAccount/company).
        List<ProfessionalProfile> professionals = new ArrayList<>();
        List<Long> profIds = dto.getProfessionalIds() != null ? dto.getProfessionalIds() : new ArrayList<>();
        if (!profIds.isEmpty()) {
            List<ProfessionalProfile> loaded = professionalProfileRepository.findAllById(profIds);
            // Preserve order + validate every requested id was found (matches old findById behavior).
            Map<Long, ProfessionalProfile> byId = loaded.stream()
                    .collect(Collectors.toMap(ProfessionalProfile::getId, p -> p));
            for (Long profId : profIds) {
                ProfessionalProfile prof = byId.get(profId);
                if (prof == null) {
                    throw new EntityNotFoundException("ProfessionalProfile", profId);
                }
                // Validate professional belongs to this company (mandatory tenant check, R-04)
                if (roomCompanyForMode != null) {
                    var assignment = professionalCompanyAssignmentRepository
                        .findByProfessionalAndCompanyAndIsActiveTrue(prof, roomCompanyForMode)
                        .orElseThrow(() -> new InvalidEntityException("AppointmentGeneration",
                            "El profesional no pertenece a esta empresa"));
                    // Bloquear generación de slots para profesionales "solo horarios"
                    if (Boolean.TRUE.equals(assignment.getScheduleOnly())) {
                        throw new InvalidEntityException("AppointmentGeneration",
                            prof.getFullName() + " está configurado como 'solo horarios' y no recibe reservas de clientes");
                    }
                }
                professionals.add(prof);
            }
        }

        // Para empresas de alquiler de espacios, profesionalIds puede estar vacío
        if (!isSpaceRentalMode && professionals.isEmpty()) {
            throw new InvalidEntityException("AppointmentGeneration",
                    "Debe especificar al menos un profesional para esta empresa");
        }
        
        // ✅ V17: Obtener service. Si no se especifica, usar "Consulta General" de la empresa.
        com.vinda.vinda.model.entity.Service service = null;
        if (dto.getServiceId() != null) {
            service = serviceRepository.findById(dto.getServiceId())
                .orElseThrow(() -> new EntityNotFoundException("Service", dto.getServiceId()));
            
            // Validar que los profesionales tienen el servicio asignado (solo si hay profesionales)
            for (ProfessionalProfile prof : professionals) {
                if (!professionalServiceService.isProfessionalQualifiedForService(prof, service)) {
                    throw new InvalidEntityException("ProfessionalService", 
                        String.format("El profesional %s no tiene el servicio %s asignado", 
                            prof.getFullName(), service.getName()));
                }
            }
        } else {
            // Fallback: buscar "Consulta General" de la empresa como servicio por defecto
            com.vinda.vinda.model.entity.Company roomCompany =
                    room.getBranch() != null ? room.getBranch().getCompany() : null;
            if (roomCompany != null) {
                service = serviceRepository
                        .findFirstByCompanyAndNameAndIsActiveTrue(roomCompany, "Consulta General")
                        .orElse(null);
                if (service != null) {
                    log.info("No serviceId specified — usando 'Consulta General' (id={}) de empresa {}",
                             service.getId(), roomCompany.getId());
                } else {
                    log.warn("No serviceId y 'Consulta General' no encontrado para empresa {} — turno sin servicio",
                             roomCompany.getId());
                }
            }
        }
        
        // ==================== DETECTAR CONFLICTOS DE PROFESIONALES EN OTRAS SALAS ====================
        // ✅ Solo detectar si NO se especificaron decisiones previas (primera llamada)
        if (dto.getProfessionalDecisions() == null || dto.getProfessionalDecisions().isEmpty()) {
            List<com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO> professionalConflicts = 
                detectProfessionalConflicts(room, professionals, dto);
            
            if (!professionalConflicts.isEmpty()) {
                log.warn("Professional conflicts detected for {} professionals", professionalConflicts.size());
                return GenerateAppointmentsResponseDTO.builder()
                    .totalAppointmentsCreated(0)
                    .totalDays(0)
                    .slotsPerDay(0)
                    .professionalsCount(professionals.size())
                    .batchId(null)
                    .message("Algunos profesionales tienen conflictos con horarios en otras salas")
                    .hasProfessionalConflicts(true)
                    .professionalConflicts(professionalConflicts)
                    .build();
            }
        }
        // ✅ Si llegamos aquí con professionalDecisions, significa que el usuario ya resolvió los conflictos
        // Ahora aplicamos las decisiones antes de continuar
        else {
            log.info("Applying professional decisions...");
            applyProfessionalDecisions(room, professionals, dto);
        }
        
        // ==================== DETECTAR Y RESOLVER CONFLICTOS ====================
        List<AppointmentConflictDTO> conflicts = detectConflicts(room, professionals, dto);
        
        boolean hasBlockingConflicts = conflicts.stream().anyMatch(c -> !c.isResolvable());
        int appointmentsToDelete = (int) conflicts.stream().filter(AppointmentConflictDTO::isResolvable).count();
        
        if (hasBlockingConflicts) {
            // HAY CONFLICTOS BLOQUEANTES → DEVOLVER RESPUESTA CON CONFLICTOS (NO LANZAR EXCEPCIÓN)
            log.error("Blocking conflicts detected: {} with confirmed bookings", conflicts.size());
            return GenerateAppointmentsResponseDTO.builder()
                .totalAppointmentsCreated(0)
                .totalDays(0)
                .slotsPerDay(0)
                .professionalsCount(professionals.size())
                .batchId(null)
                .message("No se pueden crear los turnos: hay reservas confirmadas en esos horarios")
                .conflicts(conflicts)
                .hasBlockingConflicts(true)
                .appointmentsToDelete(appointmentsToDelete)
                .build();
        }
        
        // Si hay conflictos resolvibles Y el flag forceOverwrite está activado → ELIMINAR
        if (!conflicts.isEmpty() && Boolean.TRUE.equals(dto.getForceOverwrite())) {
            List<Long> idsToDelete = conflicts.stream()
                .filter(AppointmentConflictDTO::isResolvable)
                .map(AppointmentConflictDTO::getExistingAppointmentId)
                .distinct()
                .collect(Collectors.toList());
            
            log.warn("[WARN] Deleting {} conflicting AVAILABLE appointments (forceOverwrite=true)", idsToDelete.size());
            appointmentRepository.deleteAllById(idsToDelete);
            log.info("[OK] Deleted {} appointments", idsToDelete.size());
        } else if (!conflicts.isEmpty()) {
            // Hay conflictos pero NO se autorizó eliminarlos → DEVOLVER RESPUESTA CON CONFLICTOS
            log.warn("Resolvable conflicts detected without forceOverwrite: {}", conflicts.size());
            return GenerateAppointmentsResponseDTO.builder()
                .totalAppointmentsCreated(0)
                .totalDays(0)
                .slotsPerDay(0)
                .professionalsCount(professionals.size())
                .batchId(null)
                .message("Hay turnos existentes en esos horarios. Confirme para eliminarlos y crear los nuevos.")
                .conflicts(conflicts)
                .hasBlockingConflicts(false)
                .appointmentsToDelete(appointmentsToDelete)
                .build();
        }
        
        // ==================== VALIDACIÓN DE DISPONIBILIDAD ====================
        // ✅ Si forceOverwrite=true O hay professionalDecisions, ya se resolvieron los conflictos → SKIP validación
        boolean hasProfessionalDecisions = dto.getProfessionalDecisions() != null && !dto.getProfessionalDecisions().isEmpty();
        if (!Boolean.TRUE.equals(dto.getForceOverwrite()) && !hasProfessionalDecisions) {
        log.info("Validating availability for room {} and {} professionals", roomId, professionals.size());
        
        // 1. Validar disponibilidad de la SALA
        List<String> roomConflicts = validateRoomAvailability(room, dto);
        if (!roomConflicts.isEmpty()) {
            String errorMsg = "La sala NO está disponible en los siguientes horarios:\n" + 
                            String.join("\n", roomConflicts);
            log.warn("Room availability validation failed: {}", errorMsg);
            throw new InvalidEntityException("RoomAvailability", errorMsg);
        }
        
        // 2. Validar disponibilidad de cada PROFESIONAL
        for (ProfessionalProfile professional : professionals) {
            List<String> profConflicts = validateProfessionalAvailability(professional, dto);
            if (!profConflicts.isEmpty()) {
                String errorMsg = String.format(
                    "El profesional '%s' NO está disponible en los siguientes horarios:\n%s",
                    professional.getFullName(),
                    String.join("\n", profConflicts)
                );
                log.warn("Professional availability validation failed: {}", errorMsg);
                throw new InvalidEntityException("ProfessionalAvailability", errorMsg);
            }
        }
        
        log.info("[OK] Availability validation passed for room and all professionals");
        } else if (Boolean.TRUE.equals(dto.getForceOverwrite())) {
            log.info("[INFO] Skipping availability validation (forceOverwrite=true)");
        } else if (hasProfessionalDecisions) {
            log.info("[INFO] Skipping availability validation (professionalDecisions provided - conflicts already resolved by user)");
        }
        
        // ===== CREAR BATCH CON CONFIG_JSON (V15) =====
        com.vinda.vinda.model.entity.Batch batch = createBatchWithConfig(room, professionals, dto);
        
        // ===== CHECKEAR PERMISOS DE PROFESIONALES =====
        Company company = room.getBranch() != null && room.getBranch().getCompany() != null 
                ? room.getBranch().getCompany() 
                : null;
        
        // ✅ Obtener usuario actual (quien está generando los appointments)
        Long currentUserId = null;
        try {
            currentUserId = securityUtils.getCurrentUserId();
            log.info("Current user generating appointments: {}", currentUserId);
        } catch (Exception e) {
            log.warn("Could not get current user ID: {}", e.getMessage());
        }
        
        // Map: professionalId → allowsFullManagement (incluye self-assignment)
        Map<Long, Boolean> professionalPermissions = new HashMap<>();
        
        for (ProfessionalProfile professional : professionals) {
            // ✅ Verificar si es self-assignment
            boolean isSelfAssignment = currentUserId != null && 
                professional.getUserAccount() != null &&
                professional.getUserAccount().getId().equals(currentUserId);
            
            if (isSelfAssignment) {
                // Si es self-assignment, permitir gestión directa (sin verificar allowsFullManagement)
                professionalPermissions.put(professional.getId(), true);
                log.info("Professional {} ({}): SELF-ASSIGNMENT - allowing direct management", 
                    professional.getId(), professional.getFullName());
            } else {
                // Si NO es self-assignment, verificar permisos normales
                Optional<ProfessionalSchedulePermission> permissionOpt = schedulePermissionRepository
                    .findByProfessionalAndCompany(professional.getId(), company.getId());
                
                boolean allowsFullManagement = permissionOpt
                    .map(ProfessionalSchedulePermission::getAllowsFullManagement)
                    .orElse(false);
                
                professionalPermissions.put(professional.getId(), allowsFullManagement);
                log.info("Professional {} ({}): allowsFullManagement={} (assigned by user {})", 
                    professional.getId(), professional.getFullName(), allowsFullManagement, currentUserId);
            }
        }
        
        // Generar appointments
        List<Appointment> appointments = new ArrayList<>();
        LocalDate currentDate = dto.getValidFrom();
        int totalDays = 0;
        int slotsPerDay = calculateSlotsPerDay(
            dto.getStartTime(), 
            dto.getEndTime(), 
            dto.getSlotDurationMinutes(),
            dto.getHasBreaks(),
            dto.getBreakDurationMinutes()
        );
        
        while (!currentDate.isAfter(dto.getValidUntil())) {
            Weekday weekday = Weekday.fromDayNumber(currentDate.getDayOfWeek().getValue());
            
            // Saltar feriados según configuración de la empresa (excluye días bloqueados)
            if (dto.getDaysOfWeek().contains(weekday) && holidayService.isHolidayForCompany(currentDate, company)) {
                log.debug("[Generation] Saltando feriado {} para empresa {}", currentDate, company != null ? company.getId() : "null");
                currentDate = currentDate.plusDays(1);
                continue;
            }

            // Solo generar para días configurados
            if (dto.getDaysOfWeek().contains(weekday)) {
                totalDays++;
                LocalTime currentTime = dto.getStartTime();
                
                // Generar slots para este día
                while (currentTime.plusMinutes(dto.getSlotDurationMinutes()).isBefore(dto.getEndTime()) ||
                       currentTime.plusMinutes(dto.getSlotDurationMinutes()).equals(dto.getEndTime())) {
                    
                    LocalTime slotStart = currentTime;
                    LocalTime slotEnd = currentTime.plusMinutes(dto.getSlotDurationMinutes());
                    
                    if (isSpaceRentalMode && professionals.isEmpty()) {
                        // Modo alquiler de espacios (#17): crear un slot por franja horaria sin profesional
                        Appointment appointment = Appointment.builder()
                            .company(company)
                            .branch(room.getBranch())
                            .room(room)
                            .professional(null) // Sin profesional
                            .date(currentDate)
                            .startTime(slotStart)
                            .endTime(slotEnd)
                            .status(AppointmentStatus.AVAILABLE)
                            .modality(AppointmentModality.IN_PERSON)
                            .maxCapacity(dto.getCapacity())
                            .currentParticipants(0)
                            .createdByRole(com.vinda.vinda.model.enums.AppointmentActor.OWNER) // refactor 2026-04-27 Fase 7
                            .batch(batch)
                            .service(service)
                            .client(null)
                            .clientName(null)
                            .build();
                        appointments.add(appointment);
                    } else {
                        // Modo estándar: crear un appointment por cada profesional
                        for (ProfessionalProfile professional : professionals) {
                            // Saltar si el profesional tiene ausencia en este día/hora (#23 — soporta parciales)
                            if (professionalAbsenceService.isAbsentAt(professional, currentDate, slotStart)) {
                                log.debug("[Generation] Saltando ausencia de profesional {} el {} a las {}",
                                        professional.getId(), currentDate, slotStart);
                                continue;
                            }

                            // ✅ DETERMINAR STATUS SEGÚN PERMISOS
                            boolean allowsFullManagement = professionalPermissions.getOrDefault(professional.getId(), false);
                            AppointmentStatus appointmentStatus = allowsFullManagement 
                                ? AppointmentStatus.AVAILABLE 
                                : AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL;
                            
                            Appointment appointment = Appointment.builder()
                                .company(company)
                                .branch(room.getBranch())
                                .room(room)
                                .professional(professional)
                                .date(currentDate)
                                .startTime(slotStart)
                                .endTime(slotEnd)
                                .status(appointmentStatus)
                                .modality(AppointmentModality.IN_PERSON)
                                .maxCapacity(dto.getCapacity())
                                .currentParticipants(0)
                                .createdByRole(com.vinda.vinda.model.enums.AppointmentActor.OWNER) // refactor 2026-04-27 Fase 7
                                .batch(batch)
                                .service(service)
                                .client(null)
                                .clientName(null)
                                .build();
                            
                            appointments.add(appointment);
                        }
                    }
                    
                    // ✅ Incrementar tiempo considerando descansos
                    currentTime = currentTime.plusMinutes(dto.getSlotDurationMinutes());
                    
                    // Si hay descansos configurados, agregarlos
                    if (Boolean.TRUE.equals(dto.getHasBreaks()) && dto.getBreakDurationMinutes() != null && dto.getBreakDurationMinutes() > 0) {
                        // Verificar si hay espacio para otro turno después del descanso
                        LocalTime nextPossibleSlot = currentTime.plusMinutes(dto.getBreakDurationMinutes());
                        if (nextPossibleSlot.plusMinutes(dto.getSlotDurationMinutes()).isBefore(dto.getEndTime()) ||
                            nextPossibleSlot.plusMinutes(dto.getSlotDurationMinutes()).equals(dto.getEndTime())) {
                            currentTime = nextPossibleSlot;
                        } else {
                            // No hay espacio para más turnos después del descanso
                            break;
                        }
                    }
                }  // Cierre del while interno (slots)
            }  // Cierre del if (días configurados)
            
            currentDate = currentDate.plusDays(1);
        }  // Cierre del while externo (fechas)
        
        // Filtrar duplicados activos antes de persistir
        List<Appointment> uniqueAppointments = filterDuplicateActiveSlots(appointments);

        log.warn("[WARN] Saving {} AVAILABLE appointments ({} duplicates filtered)",
                uniqueAppointments.size(), appointments.size() - uniqueAppointments.size());
        appointmentRepository.saveAll(uniqueAppointments);
        log.info("Successfully created {} appointments", appointments.size());
        
        // ✅ CORRECTO: Crear professional_schedules (fuente de verdad para disponibilidad)
        createProfessionalSchedules(room, professionals, dto, currentUserId);
        
        String message = String.format(
            "Se crearon %d turnos disponibles: %d días × %d slots/día × %d profesionales",
            appointments.size(),
            totalDays,
            slotsPerDay,
            professionals.size()
        );
        
        return GenerateAppointmentsResponseDTO.builder()
            .totalAppointmentsCreated(appointments.size())
            .totalDays(totalDays)
            .slotsPerDay(slotsPerDay)
            .professionalsCount(professionals.size())
            .batchId(dto.getBatchId())
            .message(message)
            .build();
    }
    
    /**
     * Crea un Batch con config_json para edición posterior.
     * 
     * V15 Feature (2026-01-17): Guardar configuración de generación.
     * 
     * @param room Sala donde se crean los appointments
     * @param professionals Profesionales asignados
     * @param dto Configuración de generación
     * @return Batch creado y persistido
     */
    private com.vinda.vinda.model.entity.Batch createBatchWithConfig(
            Room room,
            List<ProfessionalProfile> professionals,
            GenerateAppointmentsDTO dto) {
        
        log.info("Creating batch with config for room {}", room.getId());
        
        // Generar batchId si no viene en el DTO
        String batchId = dto.getBatchId() != null 
                ? dto.getBatchId() 
                : com.vinda.vinda.model.entity.Batch.generateBatchId();
        
        // Construir configJson manualmente (simple JSON string)
        String configJson = buildConfigJson(dto);
        
        Company company = room.getBranch() != null ? room.getBranch().getCompany() : null;
        
        com.vinda.vinda.model.entity.Batch batch = com.vinda.vinda.model.entity.Batch.builder()
                .id(batchId)
                .name(dto.getBatchName() != null ? dto.getBatchName() : "Horarios sala " + room.getName())
                .batchType(com.vinda.vinda.model.enums.BatchType.APPOINTMENTS)
                .company(company)
                .room(room)
                .professional(professionals.isEmpty() ? null : professionals.get(0)) // Primer profesional
                .configJson(configJson) // ✅ V15: Guardar config
                .isActive(true)
                .build();
        
        batch = batchRepository.save(batch);
        log.info("Batch created with id: {} and configJson", batch.getId());
        
        return batch;
    }
    
    /**
     * Construye el JSON de configuración manualmente (sin librerías JSON).
     * Formato simple para evitar dependencias.
     */
    private String buildConfigJson(GenerateAppointmentsDTO dto) {
        StringBuilder json = new StringBuilder("{");
        
        // daysOfWeek
        json.append("\"daysOfWeek\":[");
        for (int i = 0; i < dto.getDaysOfWeek().size(); i++) {
            json.append("\"").append(dto.getDaysOfWeek().get(i)).append("\"");
            if (i < dto.getDaysOfWeek().size() - 1) json.append(",");
        }
        json.append("],");
        
        // startTime, endTime
        json.append("\"startTime\":\"").append(dto.getStartTime()).append("\",");
        json.append("\"endTime\":\"").append(dto.getEndTime()).append("\",");
        
        // slotDurationMinutes
        json.append("\"slotDurationMinutes\":").append(dto.getSlotDurationMinutes()).append(",");
        
        // hasBreaks, breakDurationMinutes
        json.append("\"hasBreaks\":").append(dto.getHasBreaks() != null ? dto.getHasBreaks() : false).append(",");
        json.append("\"breakDurationMinutes\":").append(dto.getBreakDurationMinutes() != null ? dto.getBreakDurationMinutes() : 0).append(",");
        
        // validFrom, validUntil
        json.append("\"validFrom\":\"").append(dto.getValidFrom()).append("\",");
        json.append("\"validUntil\":\"").append(dto.getValidUntil()).append("\",");
        
        // capacity
        json.append("\"capacity\":").append(dto.getCapacity()).append(",");
        
        // professionalIds
        json.append("\"professionalIds\":[");
        for (int i = 0; i < dto.getProfessionalIds().size(); i++) {
            json.append(dto.getProfessionalIds().get(i));
            if (i < dto.getProfessionalIds().size() - 1) json.append(",");
        }
        json.append("],");
        
        // serviceId (V17 - opcional)
        if (dto.getServiceId() != null) {
            json.append("\"serviceId\":").append(dto.getServiceId());
        } else {
            json.append("\"serviceId\":null");
        }
        
        json.append("}");
        
        return json.toString();
    }
    
    /**
     * Crea los professional_schedules correspondientes a los appointments generados.
     * Esto permite que el calendario muestre los horarios recurrentes del profesional.
     * 
     * IMPORTANTE: Crea un professional_schedule POR CADA SLOT, no por rango completo.
     * Esto permite que el calendario muestre los slots individuales correctamente.
     * 
     * ✅ IMPLEMENTACIÓN DE PERMISOS (allowsFullManagement):
     * - Si allowsFullManagement=true: Crea schedules directamente + notifica SCHEDULE_UPDATED_DIRECTLY
     * - Si allowsFullManagement=false: Crea ScheduleChangeRequest + notifica SCHEDULE_CHANGE_REQUEST
     * 
     * @param room Sala donde se generaron los appointments
     * @param professionals Lista de profesionales asignados
     * @param dto Configuración de los horarios
     */
    private void createProfessionalSchedules(Room room, List<ProfessionalProfile> professionals, GenerateAppointmentsDTO dto, Long currentUserId) {
        log.info("Creating professional_schedules for {} professionals (with permission checks)", professionals.size());
        
        Company company = room.getBranch() != null ? room.getBranch().getCompany() : null;
        if (company == null) {
            log.error("Cannot create schedules: room {} has no company", room.getId());
            return;
        }
        
        // Procesar cada profesional individualmente (con check de permisos)
        for (ProfessionalProfile professional : professionals) {
            
            // ✅ FIX: Si el usuario actual es el mismo profesional, crear directamente (sin verificación)
            boolean isSelfAssignment = currentUserId != null && 
                professional.getUserAccount() != null &&
                professional.getUserAccount().getId().equals(currentUserId);
            
            if (isSelfAssignment) {
                log.info("[OK] Self-assignment detected: User {} is assigning schedules to themselves (Professional {})",
                    currentUserId, professional.getId());
                
                // Crear schedules directamente (el profesional se los asigna a sí mismo)
                Set<ProfessionalSchedule> schedulesToCreate = buildSchedulesForProfessional(
                    professional, room, company, dto);
                
                if (!schedulesToCreate.isEmpty()) {
                    professionalScheduleRepository.saveAll(schedulesToCreate);
                    log.info("[OK] Created {} professional_schedules DIRECTLY (self-assignment) for professional {}",
                        schedulesToCreate.size(), professional.getId());
                    
                    // No enviar notificación (el profesional ya sabe que se asignó horarios)
                    continue; // Pasar al siguiente profesional
                } else {
                    log.info("No new schedules for professional {} (all already exist)", professional.getId());
                    continue;
                }
            }
            
            // ✅ CRÍTICO: Verificar permisos del profesional en esta empresa (solo si NO es self-assignment)
            Optional<ProfessionalSchedulePermission> permissionOpt = schedulePermissionRepository
                .findByProfessionalAndCompany(professional.getId(), company.getId());
            
            boolean allowsFullManagement = permissionOpt
                .map(ProfessionalSchedulePermission::getAllowsFullManagement)
                .orElse(false);
            
            log.info("Professional {} ({}): allowsFullManagement={} (assigned by user {})", 
                professional.getId(), professional.getFullName(), allowsFullManagement, currentUserId);
            
            if (allowsFullManagement) {
                // Crear schedules directamente
                Set<ProfessionalSchedule> schedulesToCreate = buildSchedulesForProfessional(
                    professional, room, company, dto);
                
                if (!schedulesToCreate.isEmpty()) {
                    professionalScheduleRepository.saveAll(schedulesToCreate);
                    log.info("[OK] Created {} professional_schedules DIRECTLY for professional {}",
                        schedulesToCreate.size(), professional.getId());
                    
                    // Notificar al profesional
                    try {
                        Map<String, Object> notificationData = new HashMap<>();
                        notificationData.put("companyName", company.getName());
                        notificationData.put("roomName", room.getName());
                        notificationData.put("changesCount", schedulesToCreate.size());
                        notificationData.put("message", String.format(
                            "Se asignaron %d nuevos horarios en la sala '%s'",
                            schedulesToCreate.size(), room.getName()));
                        
                        notificationService.createAndSendNotification(
                            professional.getUserAccount(),
                            NotificationType.SCHEDULE_UPDATED_DIRECTLY,
                            notificationData
                        );
                        log.info("Notification sent to professional {}", professional.getId());
                    } catch (Exception e) {
                        log.error("Failed to send notification to professional {}: {}", 
                            professional.getId(), e.getMessage(), e);
                    }
                } else {
                    log.info("No new schedules for professional {} (all already exist)", professional.getId());
                }
                
            } else {
                // Crear solicitud de cambio (requiere aprobación del profesional)
                log.info("[INFO] Professional {} requires approval - creating ScheduleChangeRequest",
                    professional.getId());
                
                try {
                    ScheduleChangeRequest request = createScheduleChangeRequestForBatchGeneration(
                        professional, company, room, dto);
                    
                    // Notificar al profesional
                    Map<String, Object> notificationData = new HashMap<>();
                    notificationData.put("requestId", request.getId());
                    notificationData.put("companyName", company.getName());
                    notificationData.put("roomName", room.getName());
                    notificationData.put("message", String.format(
                        "Se solicita tu aprobación para asignar horarios en la sala '%s'",
                        room.getName()));
                    
                    notificationService.createAndSendNotification(
                        professional.getUserAccount(),
                        NotificationType.SCHEDULE_CHANGE_REQUEST,
                        notificationData
                    );
                    
                    log.info("[OK] ScheduleChangeRequest {} created for professional {} - requires approval",
                        request.getId(), professional.getId());
                        
                } catch (Exception e) {
                    log.error("Failed to create ScheduleChangeRequest for professional {}: {}", 
                        professional.getId(), e.getMessage(), e);
                }
            }
        }
    }
    
    /**
     * Construye los schedules para un profesional específico (sin guardarlos).
     */
    private Set<ProfessionalSchedule> buildSchedulesForProfessional(
            ProfessionalProfile professional,
            Room room,
            Company company,
            GenerateAppointmentsDTO dto) {
        
        Set<ProfessionalSchedule> schedulesToCreate = new HashSet<>();
        
        for (Weekday weekday : dto.getDaysOfWeek()) {
            LocalTime currentTime = dto.getStartTime();
            
            while (currentTime.plusMinutes(dto.getSlotDurationMinutes()).isBefore(dto.getEndTime()) ||
                   currentTime.plusMinutes(dto.getSlotDurationMinutes()).equals(dto.getEndTime())) {
                
                LocalTime slotStart = currentTime;
                LocalTime slotEnd = currentTime.plusMinutes(dto.getSlotDurationMinutes());
                
                // Verificar si ya existe este horario específico
                boolean exists = professionalScheduleRepository.existsByProfessionalAndCompanyAndWeekdayAndRoomAndStartTimeAndEndTime(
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
                
                // Incrementar tiempo considerando descansos
                currentTime = currentTime.plusMinutes(dto.getSlotDurationMinutes());
                
                if (Boolean.TRUE.equals(dto.getHasBreaks()) && dto.getBreakDurationMinutes() != null && dto.getBreakDurationMinutes() > 0) {
                    LocalTime nextPossibleSlot = currentTime.plusMinutes(dto.getBreakDurationMinutes());
                    if (nextPossibleSlot.plusMinutes(dto.getSlotDurationMinutes()).isBefore(dto.getEndTime()) ||
                        nextPossibleSlot.plusMinutes(dto.getSlotDurationMinutes()).equals(dto.getEndTime())) {
                        currentTime = nextPossibleSlot;
                    } else {
                        break;
                    }
                }
            }
        }
        
        return schedulesToCreate;
    }
    
    /**
     * Crea una ScheduleChangeRequest para generación masiva de appointments.
     * El profesional deberá aprobarla para que se creen los schedules.
     */
    private ScheduleChangeRequest createScheduleChangeRequestForBatchGeneration(
            ProfessionalProfile professional,
            Company company,
            Room room,
            GenerateAppointmentsDTO dto) {
        
        try {
            // Construir los schedules propuestos (sin guardar)
            Set<ProfessionalSchedule> proposedSchedules = buildSchedulesForProfessional(
                professional, room, company, dto);
            
            // Convertir a JSON para almacenar en changeData
            // Simplificado: solo almacenamos la configuración original
            Map<String, Object> changeDataMap = new HashMap<>();
            changeDataMap.put("roomId", room.getId());
            changeDataMap.put("roomName", room.getName());
            changeDataMap.put("daysOfWeek", dto.getDaysOfWeek());
            changeDataMap.put("startTime", dto.getStartTime().toString());
            changeDataMap.put("endTime", dto.getEndTime().toString());
            changeDataMap.put("slotDurationMinutes", dto.getSlotDurationMinutes());
            changeDataMap.put("schedulesCount", proposedSchedules.size());
            changeDataMap.put("validFrom", dto.getValidFrom().toString());
            changeDataMap.put("validUntil", dto.getValidUntil().toString());
            
            String changeDataJson = objectMapper.writeValueAsString(changeDataMap);
            
            // ✅ Obtener UserAccount del owner actual desde SecurityContext
            UserAccount requester = null;
            try {
                Long currentUserId = securityUtils.getCurrentUserId();
                requester = userAccountService.findById(currentUserId);
                log.info("ScheduleChangeRequest requester: {}", PiiMaskUtil.maskEmail(requester.getEmail()));
            } catch (Exception e) {
                log.warn("Could not get current user for ScheduleChangeRequest, using null: {}", e.getMessage());
            }
            
            ScheduleChangeRequest request = ScheduleChangeRequest.builder()
                .professional(professional)
                .company(company)
                .requestedBy(requester) // ✅ Owner que genera los appointments
                .changeType(ScheduleChangeType.ADD)
                .status(ScheduleChangeStatus.PENDING)
                .changeData(changeDataJson)
                .requesterMessage(String.format(
                    "Solicitud de asignación de horarios en sala '%s': %s de %s a %s",
                    room.getName(),
                    dto.getDaysOfWeek(),
                    dto.getStartTime(),
                    dto.getEndTime()
                ))
                // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
                .expiresAt(TimezoneUtils.nowDateTimeFallback().plusDays(7))
                .build();

            return scheduleChangeRequestRepository.save(request);
            
        } catch (Exception e) {
            log.error("Error creating ScheduleChangeRequest for professional {}", professional.getId(), e);
            throw new RuntimeException("Error al crear solicitud de cambio de horarios", e);
        }
    }

    @Override
    @Transactional
    public int deleteAppointmentsByBatch(Long roomId, String batchId) {
        log.info("Deleting appointments by batch {} for room {}", batchId, roomId);
        
        Room room = roomService.findById(roomId);
        
        // Solo eliminar appointments disponibles (no confirmados)
        // Obtener appointments del batch (la query NO filtra por room.isActive para permitir eliminación)
        List<Appointment> appointments = appointmentRepository.findByRoomAndBatchIdAndStatus(
            room, batchId, AppointmentStatus.AVAILABLE);
        
        if (appointments.isEmpty()) {
            log.info("No appointments found for batch {} in room {}", batchId, roomId);
            return 0;
        }
        
        // Eliminar appointments (hard delete para batch)
        appointmentRepository.deleteAll(appointments);
        log.info("Deleted {} appointments from batch {}", appointments.size(), batchId);
        
        log.info("Deleted {} appointments from batch {}", appointments.size(), batchId);
        return appointments.size();
    }

    /**
     * Detecta conflictos entre los appointments que se van a crear y los existentes.
     * 
     * Conflicto = superposición de horario (misma sala + profesional + fecha/hora).
     * 
     * Tipos de conflicto:
     * - RESOLVIBLE: Appointment existente está AVAILABLE (sin reservas) → se puede eliminar
     * - BLOQUEANTE: Appointment existente está CONFIRMED/CHECKED_IN → NO se puede eliminar
     * 
     * @param room Sala donde se generarán appointments
     * @param professionals Profesionales asignados
     * @param dto Configuración de horarios
     * @return Lista de conflictos detectados
     */
    private List<AppointmentConflictDTO> detectConflicts(
            Room room, 
            List<ProfessionalProfile> professionals, 
            GenerateAppointmentsDTO dto) {
        
        log.info("Detecting conflicts for room {} with {} professionals", room.getId(), professionals.size());
        
        List<AppointmentConflictDTO> conflicts = new ArrayList<>();
        
        // Obtener todos los appointments existentes en el rango de fechas
        List<Appointment> existingAppointments = appointmentRepository.findByRoomIdAndDateRange(
            room.getId(),
            dto.getValidFrom(),
            dto.getValidUntil()
        );
        
        // ✅ FILTRO ADICIONAL EN MEMORIA: Asegurar que solo consideramos appointments de salas activas
        existingAppointments = existingAppointments.stream()
            .filter(apt -> apt.getRoom() != null && Boolean.TRUE.equals(apt.getRoom().getIsActive()))
            .toList();
        
        log.info("Found {} existing active appointments in active rooms (after filtering)", existingAppointments.size());
        
        // Para cada slot que se va a generar, verificar si hay conflicto
        LocalDate currentDate = dto.getValidFrom();
        
        while (!currentDate.isAfter(dto.getValidUntil())) {
            Weekday weekday = Weekday.fromDayNumber(currentDate.getDayOfWeek().getValue());
            
            // Solo verificar para días configurados
            if (dto.getDaysOfWeek().contains(weekday)) {
                LocalTime currentTime = dto.getStartTime();
                
                // Generar slots para este día
                while (currentTime.plusMinutes(dto.getSlotDurationMinutes()).isBefore(dto.getEndTime()) ||
                       currentTime.plusMinutes(dto.getSlotDurationMinutes()).equals(dto.getEndTime())) {
                    
                    LocalTime slotStart = currentTime;
                    LocalTime slotEnd = currentTime.plusMinutes(dto.getSlotDurationMinutes());
                    final LocalDate finalDate = currentDate;
                    
                    // Para cada profesional, verificar conflictos
                    for (ProfessionalProfile professional : professionals) {

                        // Buscar appointments existentes que se solapen
                        // FIX 2026-05-29 (CEO LITERAL "se tiene que cargar TODOS, no solo los primeros"):
                        // En modo dinámico cada servicio tiene su propio set de slots AVAILABLE pre-cargados
                        // (ej: servicio A=45min y servicio B=60min coexisten en mismo room+9:00). El cliente
                        // que reserve uno invalida los del otro vía validateNoOverlapWithBuffer al momento de
                        // la reserva (AppointmentServiceImpl:1359). En generación bulk, un appointment
                        // AVAILABLE de OTRO servicio NO debe contar como conflict — son slots fantasma de
                        // disponibilidad por servicio, no reservas reales. Solo cuenta como conflict si:
                        //   (a) es el mismo servicio (re-generación), o
                        //   (b) no tiene serviceId (appointment legacy / modo clásico), o
                        //   (c) el DTO entrante no especifica serviceId (modo clásico — mantener semántica).
                        List<Appointment> conflictingAppointments = existingAppointments.stream()
                            .filter(apt -> apt.getDate().equals(finalDate))
                            .filter(apt -> apt.getProfessional() != null &&
                                          apt.getProfessional().getId().equals(professional.getId()))
                            .filter(apt -> isCrossServiceConflict(apt, dto.getServiceId()))
                            .filter(apt -> timesOverlap(slotStart, slotEnd, apt.getStartTime(), apt.getEndTime()))
                            .collect(Collectors.toList());
                        
                        // Crear DTO de conflicto para cada appointment que se solapa
                        for (Appointment conflictingApt : conflictingAppointments) {
                            boolean isResolvable = conflictingApt.getStatus() == AppointmentStatus.AVAILABLE;
                            String blockingReason = null;
                            
                            if (!isResolvable) {
                                blockingReason = String.format(
                                    "Turno con estado '%s'%s",
                                    conflictingApt.getStatus(),
                                    conflictingApt.getClientName() != null 
                                        ? " reservado por " + conflictingApt.getClientName() 
                                        : ""
                                );
                            }
                            
                            AppointmentConflictDTO conflict = AppointmentConflictDTO.builder()
                                .existingAppointmentId(conflictingApt.getId())
                                .date(conflictingApt.getDate())
                                .startTime(conflictingApt.getStartTime())
                                .endTime(conflictingApt.getEndTime())
                                .status(conflictingApt.getStatus().toString())
                                .professionalName(professional.getFullName())
                                .resolvable(isResolvable)
                                .blockingReason(blockingReason)
                                .build();
                            
                            conflicts.add(conflict);
                        }
                    }
                    
                    // Incrementar tiempo considerando descansos
                    currentTime = currentTime.plusMinutes(dto.getSlotDurationMinutes());
                    
                    if (Boolean.TRUE.equals(dto.getHasBreaks()) && dto.getBreakDurationMinutes() != null && dto.getBreakDurationMinutes() > 0) {
                        LocalTime nextPossibleSlot = currentTime.plusMinutes(dto.getBreakDurationMinutes());
                        if (nextPossibleSlot.plusMinutes(dto.getSlotDurationMinutes()).isBefore(dto.getEndTime()) ||
                            nextPossibleSlot.plusMinutes(dto.getSlotDurationMinutes()).equals(dto.getEndTime())) {
                            currentTime = nextPossibleSlot;
                        } else {
                            break;
                        }
                    }
                }
            }
            
            currentDate = currentDate.plusDays(1);
        }
        
        log.info("Detected {} total conflicts ({} resolvable, {} blocking)",
            conflicts.size(),
            conflicts.stream().filter(AppointmentConflictDTO::isResolvable).count(),
            conflicts.stream().filter(c -> !c.isResolvable()).count()
        );
        
        return conflicts;
    }
    
    /**
     * Verifica si dos rangos de tiempo se solapan.
     */
    private boolean timesOverlap(LocalTime start1, LocalTime end1, LocalTime start2, LocalTime end2) {
        return start1.isBefore(end2) && end1.isAfter(start2);
    }

    /**
     * Decide si un appointment existente debe contar como conflict respecto del servicio que se
     * está generando ahora.
     *
     * FIX 2026-05-29 (CEO LITERAL "se tiene que cargar TODOS, no solo los primeros"):
     * Multi-servicio en mismo room+slot. Modelo conceptual: cada servicio tiene su propio set de
     * appointments AVAILABLE pre-cargados como "shadow availability". Al momento de reservar un slot,
     * AppointmentServiceImpl.createDynamicAppointment → validateNoOverlapWithBuffer invalida los slots
     * superpuestos del mismo profesional (cross-servicio incluido). En generación bulk NO se debe
     * rechazar un servicio por overlap con appointments AVAILABLE de OTRO servicio.
     *
     * Reglas (orden importa, primer match gana):
     *   1. DTO sin serviceId (modo clásico) → conflict siempre (semántica histórica preservada).
     *   2. appointment legacy sin service_id (DB pre-V17) → conflict (no podemos distinguir).
     *   3. appointment con MISMO serviceId que el DTO → conflict (re-generación idempotente requiere fix).
     *   4. appointment con OTRO serviceId → NO conflict (slot fantasma de otro servicio, se permite coexistir).
     *
     * @param existingApt appointment ya persistido en DB
     * @param dtoServiceId serviceId del DTO entrante (puede ser null en modo clásico)
     * @return true si debe contar como conflict (apt entra al stream de conflicts)
     */
    private boolean isCrossServiceConflict(Appointment existingApt, Long dtoServiceId) {
        if (dtoServiceId == null) {
            return true; // Modo clásico: conflict siempre.
        }
        if (existingApt.getService() == null) {
            return true; // Legacy appointment sin service_id: tratar como conflict para safety.
        }
        // Mismo servicio = conflict (re-generación). Otro servicio = NO conflict.
        return existingApt.getService().getId().equals(dtoServiceId);
    }

    @Override
    @Transactional(readOnly = true)
    public GenerateAppointmentsResponseDTO previewGeneration(Long roomId, GenerateAppointmentsDTO dto) {
        log.info("Previewing appointment generation for room {}", roomId);
        
        validateDTO(dto);
        roomService.findById(roomId); // Validar que existe
        
        int totalDays = 0;
        LocalDate currentDate = dto.getValidFrom();
        
        while (!currentDate.isAfter(dto.getValidUntil())) {
            Weekday weekday = Weekday.fromDayNumber(currentDate.getDayOfWeek().getValue());
            if (dto.getDaysOfWeek().contains(weekday)) {
                totalDays++;
            }
            currentDate = currentDate.plusDays(1);
        }
        
        int slotsPerDay = calculateSlotsPerDay(
            dto.getStartTime(), 
            dto.getEndTime(), 
            dto.getSlotDurationMinutes(),
            dto.getHasBreaks(),
            dto.getBreakDurationMinutes()
        );
        int total = totalDays * slotsPerDay * dto.getProfessionalIds().size();
        
        // ==================== DETECTAR CONFLICTOS ====================
        Room room = roomService.findById(roomId);
        
        // Validar profesionales existen
        List<ProfessionalProfile> professionals = new ArrayList<>();
        for (Long profId : dto.getProfessionalIds()) {
            ProfessionalProfile prof = professionalProfileRepository.findById(profId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", profId));
            professionals.add(prof);
        }
        
        List<AppointmentConflictDTO> conflicts = detectConflicts(room, professionals, dto);
        
        boolean hasBlockingConflicts = conflicts.stream().anyMatch(c -> !c.isResolvable());
        int appointmentsToDelete = (int) conflicts.stream().filter(AppointmentConflictDTO::isResolvable).count();
        
        String message;
        if (hasBlockingConflicts) {
            message = String.format(
                "⚠️ No se puede continuar: hay %d turnos con reservas confirmadas en los horarios solicitados",
                conflicts.stream().filter(c -> !c.isResolvable()).count()
            );
        } else if (!conflicts.isEmpty()) {
            message = String.format(
                "Se crearían %d turnos nuevos. Se eliminarían %d turnos DISPONIBLES existentes por conflicto.",
                total, appointmentsToDelete
            );
        } else {
            message = String.format(
                "Se crearán aproximadamente %d turnos: %d días × %d slots/día × %d profesionales",
            total, totalDays, slotsPerDay, dto.getProfessionalIds().size()
        );
        }
        
        return GenerateAppointmentsResponseDTO.builder()
            .totalAppointmentsCreated(total)
            .totalDays(totalDays)
            .slotsPerDay(slotsPerDay)
            .professionalsCount(dto.getProfessionalIds().size())
            .message(message)
            .conflicts(conflicts)
            .hasBlockingConflicts(hasBlockingConflicts)
            .appointmentsToDelete(appointmentsToDelete)
            .build();
    }

    // ==================== Helpers ====================

    private void validateDTO(GenerateAppointmentsDTO dto) {
        if (dto.getStartTime().isAfter(dto.getEndTime())) {
            throw new InvalidEntityException("GenerateAppointments",
                "La hora de inicio debe ser anterior a la hora de fin");
        }
        
        // Validación: fecha de inicio no puede ser anterior a hoy (timezone-aware)
        if (dto.getValidFrom().isBefore(com.vinda.vinda.utils.TimezoneUtils.nowDateFallback())) {
            throw new InvalidEntityException("GenerateAppointments",
                "La fecha de inicio no puede ser anterior a hoy");
        }
        
        if (dto.getValidFrom().isAfter(dto.getValidUntil()) || dto.getValidFrom().isEqual(dto.getValidUntil())) {
            throw new InvalidEntityException("GenerateAppointments",
                "La fecha de finalización debe ser posterior al día de inicio");
        }
        
        if (dto.getDaysOfWeek() == null || dto.getDaysOfWeek().isEmpty()) {
            throw new InvalidEntityException("GenerateAppointments",
                "Debe especificar al menos un día de la semana");
        }
    }

    /**
     * Calcula cuántos slots caben en un día considerando descansos.
     * 
     * @param start Hora de inicio
     * @param end Hora de fin
     * @param slotDuration Duración del slot en minutos
     * @param hasBreaks Si incluye descansos
     * @param breakDuration Duración del descanso en minutos
     * @return Cantidad de slots por día
     */
    private int calculateSlotsPerDay(LocalTime start, LocalTime end, int slotDuration, 
                                      Boolean hasBreaks, Integer breakDuration) {
        long minutesAvailable = java.time.temporal.ChronoUnit.MINUTES.between(start, end);
        
        if (Boolean.TRUE.equals(hasBreaks) && breakDuration != null && breakDuration > 0) {
            // Con descansos: cada ciclo es slotDuration + breakDuration
            int cycleDuration = slotDuration + breakDuration;
            int fullCycles = (int) (minutesAvailable / cycleDuration);
            
            // Verificar si cabe un último turno sin descanso
            long remainingMinutes = minutesAvailable - (fullCycles * cycleDuration);
            if (remainingMinutes >= slotDuration) {
                return fullCycles + 1;
            }
            return fullCycles;
        } else {
            // Sin descansos: cálculo simple
            return (int) (minutesAvailable / slotDuration);
        }
    }
    
    /**
     * Valida que la SALA esté disponible en el rango de fechas/horarios solicitado.
     * Retorna lista de conflictos encontrados.
     */
    private List<String> validateRoomAvailability(Room room, GenerateAppointmentsDTO dto) {
        List<String> conflicts = new ArrayList<>();
        LocalDate currentDate = dto.getValidFrom();
        
        while (!currentDate.isAfter(dto.getValidUntil())) {
            Weekday weekday = Weekday.fromDayNumber(currentDate.getDayOfWeek().getValue());
            
            // Solo validar días configurados
            if (dto.getDaysOfWeek().contains(weekday)) {
                // Buscar appointments que solapen con este rango
                List<Appointment> overlapping = appointmentRepository.findByRoomAndStartAtBetween(
                    room, currentDate, currentDate);
                
                // ✅ FILTRO ADICIONAL EN MEMORIA: Asegurar que solo consideramos appointments de salas activas
                overlapping = overlapping.stream()
                    .filter(apt -> apt.getRoom() != null && Boolean.TRUE.equals(apt.getRoom().getIsActive()))
                    .toList();
                
                if (!overlapping.isEmpty()) {
                    // ✅ FIX BUG CAPACIDAD: Contar solo appointments que realmente ocupan la sala
                    // AVAILABLE sin clientes: NO cuentan (se sobrescriben)
                    //
                    // FIX 2026-05-29 (CEO LITERAL "se tiene que cargar TODOS"):
                    // Cross-servicio NO bloquea la sala — ver isCrossServiceConflict() para racional.
                    // Un appointment de OTRO servicio en el mismo room+horario es slot fantasma de
                    // disponibilidad por servicio, no reserva real que ocupe físicamente la sala.
                    long actualConflicts = overlapping.stream()
                        .filter(apt -> isCrossServiceConflict(apt, dto.getServiceId()))
                        .filter(apt -> apt.getStatus() != AppointmentStatus.CANCELLED &&
                                       apt.getStatus() != AppointmentStatus.NO_SHOW &&
                                       // AVAILABLE sin clientes no cuenta como conflicto
                                       !(apt.getStatus() == AppointmentStatus.AVAILABLE &&
                                         (apt.getCurrentParticipants() == null || apt.getCurrentParticipants() == 0)))
                        .count();

                    if (actualConflicts > 0) {
                        conflicts.add(String.format(
                            "- %s %s: %d turnos ya existentes entre %s y %s",
                            weekday.name(),
                            currentDate,
                            actualConflicts,
                            dto.getStartTime(),
                            dto.getEndTime()
                        ));
                    }
                }
            }

            currentDate = currentDate.plusDays(1);
        }

        return conflicts;
    }

    /**
     * Valida que el PROFESIONAL esté disponible en el rango de fechas/horarios solicitado.
     * Retorna lista de conflictos encontrados.
     */
    private List<String> validateProfessionalAvailability(ProfessionalProfile professional, GenerateAppointmentsDTO dto) {
        List<String> conflicts = new ArrayList<>();
        LocalDate currentDate = dto.getValidFrom();
        
        while (!currentDate.isAfter(dto.getValidUntil())) {
            Weekday weekday = Weekday.fromDayNumber(currentDate.getDayOfWeek().getValue());
            
            // Solo validar días configurados
            if (dto.getDaysOfWeek().contains(weekday)) {
                // Buscar appointments del profesional que solapen
                List<Appointment> overlapping = appointmentRepository
                    .findByProfessionalAndStartAtBetween(professional, currentDate, currentDate);
                
                // ✅ FILTRO ADICIONAL EN MEMORIA: Asegurar que solo consideramos appointments de salas activas
                overlapping = overlapping.stream()
                    .filter(apt -> apt.getRoom() != null && Boolean.TRUE.equals(apt.getRoom().getIsActive()))
                    .toList();
                
                if (!overlapping.isEmpty()) {
                    // ✅ FIX BUG CAPACIDAD: Filtrar solo appointments que realmente bloquean el horario
                    // - AVAILABLE sin clientes: NO bloquean (se pueden sobrescribir)
                    // - CANCELLED/NO_SHOW: NO bloquean
                    // - CONFIRMED con capacidad disponible: NO bloquean completamente
                    //
                    // FIX 2026-05-29 (CEO LITERAL "se tiene que cargar TODOS"):
                    // Cross-servicio NO bloquea al profesional EN GENERACIÓN BULK. Al momento de la
                    // reserva real (createDynamicAppointment), validateNoOverlapWithBuffer SÍ valida
                    // overlap cross-servicio por profesional — eso queda intacto en
                    // AppointmentServiceImpl. Acá solo se trata de pre-cargar slots fantasma de
                    // disponibilidad por servicio sin rechazar el segundo servicio.
                    long blockingConflicts = overlapping.stream()
                        .filter(apt -> isCrossServiceConflict(apt, dto.getServiceId()))
                        .filter(apt -> {
                            // Ignorar cancelados y no-shows
                            if (apt.getStatus() == AppointmentStatus.CANCELLED ||
                                apt.getStatus() == AppointmentStatus.NO_SHOW) {
                                return false;
                            }
                            
                            // AVAILABLE sin clientes: NO bloquea (se sobrescribe)
                            if (apt.getStatus() == AppointmentStatus.AVAILABLE && 
                                (apt.getCurrentParticipants() == null || apt.getCurrentParticipants() == 0)) {
                                return false;
                            }
                            
                            // CONFIRMED con capacidad disponible: NO bloquea completamente
                            // (se podría agregar más clientes al mismo turno)
                            if (apt.getStatus() == AppointmentStatus.CONFIRMED && 
                                apt.getMaxCapacity() != null && 
                                apt.getCurrentParticipants() != null &&
                                apt.getCurrentParticipants() < apt.getMaxCapacity()) {
                                return false; // Aún tiene espacio, no bloquea
                            }
                            
                            // Todos los demás casos: SÍ bloquean
                            return true;
                        })
                        .count();
                    
                    if (blockingConflicts > 0) {
                        conflicts.add(String.format(
                            "- %s %s: %d turnos ya asignados entre %s y %s",
                            weekday.name(),
                            currentDate,
                            blockingConflicts,
                            dto.getStartTime(),
                            dto.getEndTime()
                        ));
                    }
                }
            }
            
            currentDate = currentDate.plusDays(1);
        }
        
        return conflicts;
    }
    
    @Override
    @Transactional
    public GenerateAppointmentsResponseDTO createSingleAppointment(Long roomId, SingleAppointmentDTO dto) {
        log.info("Creating single appointment for room {} on date {}", roomId, dto.getDate());

        // Pessimistic lock: serializa generación concurrente para la misma sala
        Room room = roomRepository.findByIdWithLock(roomId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Room", roomId));
        
        // ✅ Validar capacidad del turno vs capacidad física de la sala
        if (room.getCapacity() != null && dto.getCapacity() > room.getCapacity()) {
            log.warn("[WARN] Capacity warning: Appointment capacity ({}) exceeds room physical capacity ({})",
                     dto.getCapacity(), room.getCapacity());
        }
        
        // WAVE-B4 fix CAT09-P-003 (audit 2026-04-25): batch load (was N findById in loop).
        List<ProfessionalProfile> professionals = new ArrayList<>();
        List<Long> profIds = dto.getProfessionalIds();
        if (profIds != null && !profIds.isEmpty()) {
            List<ProfessionalProfile> loaded = professionalProfileRepository.findAllById(profIds);
            Map<Long, ProfessionalProfile> byId = loaded.stream()
                    .collect(Collectors.toMap(ProfessionalProfile::getId, p -> p));
            for (Long profId : profIds) {
                ProfessionalProfile prof = byId.get(profId);
                if (prof == null) {
                    throw new EntityNotFoundException("ProfessionalProfile", profId);
                }
                professionals.add(prof);
            }
        }

        // Validar hora de fin > hora de inicio
        if (!dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new InvalidEntityException("Time", "La hora de fin debe ser posterior a la hora de inicio");
        }
        
        // Validar fecha no sea pasada (timezone del branch de la sala)
        java.time.LocalDate branchToday = com.vinda.vinda.utils.TimezoneUtils.nowDate(room.getBranch());
        if (dto.getDate().isBefore(branchToday)) {
            throw new InvalidEntityException("Date", "No se pueden crear turnos en fechas pasadas");
        }
        
        // ✅ V17: Obtener service. Si no se especifica, usar "Consulta General" de la empresa.
        com.vinda.vinda.model.entity.Service service = null;
        if (dto.getServiceId() != null) {
            service = serviceRepository.findById(dto.getServiceId())
                .orElseThrow(() -> new EntityNotFoundException("Service", dto.getServiceId()));
            
            // Validar que los profesionales tienen el servicio asignado
            for (ProfessionalProfile prof : professionals) {
                if (!professionalServiceService.isProfessionalQualifiedForService(prof, service)) {
                    throw new InvalidEntityException("ProfessionalService", 
                        String.format("El profesional %s no tiene el servicio %s asignado", 
                            prof.getFullName(), service.getName()));
                }
            }
        } else {
            // Fallback: buscar "Consulta General" de la empresa como servicio por defecto
            com.vinda.vinda.model.entity.Company roomCompany =
                    room.getBranch() != null ? room.getBranch().getCompany() : null;
            if (roomCompany != null) {
                service = serviceRepository
                        .findFirstByCompanyAndNameAndIsActiveTrue(roomCompany, "Consulta General")
                        .orElse(null);
                if (service != null) {
                    log.info("No serviceId specified — usando 'Consulta General' (id={}) de empresa {}",
                             service.getId(), roomCompany.getId());
                } else {
                    log.warn("No serviceId y 'Consulta General' no encontrado para empresa {} — turno sin servicio",
                             roomCompany.getId());
                }
            }
        }
        
        // ==================== DETECTAR CONFLICTOS DE PROFESIONALES EN OTRAS SALAS ====================
        if (dto.getProfessionalDecisions() == null || dto.getProfessionalDecisions().isEmpty()) {
            List<com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO> professionalConflicts = 
                detectProfessionalConflictsForSingle(room, professionals, dto);
            
            if (!professionalConflicts.isEmpty()) {
                log.warn("Professional conflicts detected for {} professionals (single appointment)", 
                        professionalConflicts.size());
                return GenerateAppointmentsResponseDTO.builder()
                    .totalAppointmentsCreated(0)
                    .totalDays(0)
                    .slotsPerDay(0)
                    .professionalsCount(professionals.size())
                    .batchId(null)
                    .message("Algunos profesionales tienen conflictos con horarios en otras salas")
                    .hasProfessionalConflicts(true)
                    .professionalConflicts(professionalConflicts)
                    .build();
            }
        } else {
            log.info("Applying professional decisions for single appointment...");
            applyProfessionalDecisionsForSingle(room, professionals, dto);
        }
        
        // ==================== DETECTAR Y RESOLVER CONFLICTOS ====================
        List<AppointmentConflictDTO> conflicts = detectConflictsForSingle(room, professionals, dto);
        
        boolean hasBlockingConflicts = conflicts.stream().anyMatch(c -> !c.isResolvable());
        int appointmentsToDelete = (int) conflicts.stream().filter(AppointmentConflictDTO::isResolvable).count();
        
        if (hasBlockingConflicts) {
            // HAY CONFLICTOS BLOQUEANTES → DEVOLVER RESPUESTA CON CONFLICTOS
            log.error("Blocking conflicts detected: {} with confirmed bookings", conflicts.size());
            return GenerateAppointmentsResponseDTO.builder()
                .totalAppointmentsCreated(0)
                .totalDays(0)
                .slotsPerDay(0)
                .professionalsCount(professionals.size())
                .batchId(null)
                .message("No se puede crear el turno: hay reservas confirmadas en ese horario")
                .conflicts(conflicts)
                .hasBlockingConflicts(true)
                .appointmentsToDelete(appointmentsToDelete)
                .build();
        }
        
        // Si hay conflictos resolvibles Y el flag forceOverwrite está activado → ELIMINAR
        if (!conflicts.isEmpty() && Boolean.TRUE.equals(dto.getForceOverwrite())) {
            List<Long> idsToDelete = conflicts.stream()
                .filter(AppointmentConflictDTO::isResolvable)
                .map(AppointmentConflictDTO::getExistingAppointmentId)
                .distinct()
                .collect(Collectors.toList());
            
            log.warn("[WARN] Deleting {} conflicting AVAILABLE appointments (forceOverwrite=true)", idsToDelete.size());
            appointmentRepository.deleteAllById(idsToDelete);
            log.info("[OK] Deleted {} appointments", idsToDelete.size());
        } else if (!conflicts.isEmpty()) {
            // Hay conflictos pero NO se autorizó eliminarlos → DEVOLVER RESPUESTA CON CONFLICTOS
            log.warn("Resolvable conflicts detected without forceOverwrite: {}", conflicts.size());
            return GenerateAppointmentsResponseDTO.builder()
                .totalAppointmentsCreated(0)
                .totalDays(0)
                .slotsPerDay(0)
                .professionalsCount(professionals.size())
                .batchId(null)
                .message("Hay un turno existente en ese horario. Confirme para eliminarlo y crear el nuevo.")
                .conflicts(conflicts)
                .hasBlockingConflicts(false)
                .appointmentsToDelete(appointmentsToDelete)
                .build();
        }
        
        // Obtener company del room
        Company company = room.getBranch() != null && room.getBranch().getCompany() != null 
                ? room.getBranch().getCompany() 
                : null;
        
        // Crear appointments (uno por cada profesional)
        List<Appointment> appointments = new ArrayList<>();
        
        for (ProfessionalProfile professional : professionals) {
            Appointment appointment = Appointment.builder()
                .company(company)
                .branch(room.getBranch())
                .room(room)
                .professional(professional)
                .date(dto.getDate())
                .startTime(dto.getStartTime())
                .endTime(dto.getEndTime())
                .status(AppointmentStatus.AVAILABLE)
                .modality(AppointmentModality.IN_PERSON)
                .maxCapacity(dto.getCapacity())
                .currentParticipants(0)
                .createdByRole(com.vinda.vinda.model.enums.AppointmentActor.OWNER) // refactor 2026-04-27 Fase 7
                .service(service) // ✅ V17: Servicio requerido
                .client(null)
                .clientName(null)
                .build();
            
            appointments.add(appointment);
        }
        
        // Filtrar duplicados activos antes de persistir
        List<Appointment> uniqueAppointments = filterDuplicateActiveSlots(appointments);
        List<Appointment> saved = appointmentRepository.saveAll(uniqueAppointments);

        log.info("[OK] Created {} single appointments for room {} on {} ({} duplicates filtered)",
                 saved.size(), roomId, dto.getDate(), appointments.size() - uniqueAppointments.size());
        
        return GenerateAppointmentsResponseDTO.builder()
            .totalAppointmentsCreated(saved.size())
            .message(String.format("Se creó %d turno(s) para el %s de %s a %s", 
                                   saved.size(), 
                                   dto.getDate(),
                                   dto.getStartTime(),
                                   dto.getEndTime()))
            .build();
    }
    
    /**
     * Detecta conflictos para un single appointment.
     */
    private List<AppointmentConflictDTO> detectConflictsForSingle(
            Room room, 
            List<ProfessionalProfile> professionals, 
            SingleAppointmentDTO dto) {
        
        log.info("Detecting conflicts for single appointment on {} at {}-{}", 
                 dto.getDate(), dto.getStartTime(), dto.getEndTime());
        
        List<AppointmentConflictDTO> conflicts = new ArrayList<>();
        
        // Obtener appointments existentes para esta fecha
        List<Appointment> existingAppointments = appointmentRepository.findByRoomIdAndDateRange(
            room.getId(),
            dto.getDate(),
            dto.getDate() // Misma fecha inicio/fin
        );
        
        // ✅ FILTRO ADICIONAL EN MEMORIA: Asegurar que solo consideramos appointments de salas activas
        existingAppointments = existingAppointments.stream()
            .filter(apt -> apt.getRoom() != null && Boolean.TRUE.equals(apt.getRoom().getIsActive()))
            .toList();
        
        log.info("Found {} existing active appointments in active rooms (after filtering)", existingAppointments.size());
        
        // Para cada profesional, verificar si hay conflicto
        // FIX 2026-05-29 (C-phase): aplicar isCrossServiceConflict también en path single-appointment
        // para consistencia con generateAppointments. Si single appointment se crea para servicio B y
        // ya hay un slot AVAILABLE de servicio A en mismo room+horario, NO debe contar como conflict.
        for (ProfessionalProfile professional : professionals) {
            List<Appointment> conflictingAppointments = existingAppointments.stream()
                .filter(apt -> apt.getProfessional() != null &&
                              apt.getProfessional().getId().equals(professional.getId()))
                .filter(apt -> isCrossServiceConflict(apt, dto.getServiceId()))
                .filter(apt -> timesOverlap(dto.getStartTime(), dto.getEndTime(),
                                           apt.getStartTime(), apt.getEndTime()))
                .collect(Collectors.toList());

            for (Appointment conflictingApt : conflictingAppointments) {
                boolean isResolvable = conflictingApt.getStatus() == AppointmentStatus.AVAILABLE;
                String blockingReason = null;
                
                if (!isResolvable) {
                    blockingReason = String.format(
                        "Turno con estado '%s'%s",
                        conflictingApt.getStatus(),
                        conflictingApt.getClientName() != null 
                            ? " reservado por " + conflictingApt.getClientName() 
                            : ""
                    );
                }
                
                AppointmentConflictDTO conflict = AppointmentConflictDTO.builder()
                    .existingAppointmentId(conflictingApt.getId())
                    .date(conflictingApt.getDate())
                    .startTime(conflictingApt.getStartTime())
                    .endTime(conflictingApt.getEndTime())
                    .status(conflictingApt.getStatus().toString())
                    .professionalName(professional.getFullName())
                    .resolvable(isResolvable)
                    .blockingReason(blockingReason)
                    .build();
                
                conflicts.add(conflict);
            }
        }
        
        log.info("Detected {} conflicts for single appointment ({} resolvable, {} blocking)",
            conflicts.size(),
            conflicts.stream().filter(AppointmentConflictDTO::isResolvable).count(),
            conflicts.stream().filter(c -> !c.isResolvable()).count()
        );
        
        return conflicts;
    }

    @Override
    @Transactional(readOnly = true)
    public com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO previewBulkEdit(
            Long roomId,
            com.vinda.vinda.model.dto.appointment.BulkEditRequestDTO request) {

        if (request.getFilters() == null || request.getUpdates() == null) {
            throw new IllegalArgumentException("filters and updates are required for bulk edit");
        }
        log.info("Preview bulk edit for room {} with action: {}", roomId, request.getUpdates().getAction());

        Room room = roomService.findById(roomId);
        List<Appointment> matchingAppointments = findMatchingAppointments(room, request.getFilters());

        return buildPreview(matchingAppointments, request.getUpdates(), room);
    }

    @Override
    @Transactional
    public com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO applyBulkEdit(
            Long roomId, 
            com.vinda.vinda.model.dto.appointment.BulkEditRequestDTO request) {
        
        log.info("Apply bulk edit for room {} with action: {}", roomId, request.getUpdates().getAction());
        
        Room room = roomService.findById(roomId);
        List<Appointment> matchingAppointments = findMatchingAppointments(room, request.getFilters());
        
        String action = request.getUpdates().getAction() != null ? request.getUpdates().getAction() : "UPDATE";
        
        switch (action) {
            case "DELETE":
                return applyDelete(matchingAppointments, room);
            case "REASSIGN_PROFESSIONALS":
                return applyReassignProfessionals(matchingAppointments, request.getUpdates(), room);
            case "CHANGE_CAPACITY":
                return applyChangeCapacity(matchingAppointments, request.getUpdates(), room);
            case "MOVE_TO_ROOM":
                return applyMoveToRoom(matchingAppointments, request.getUpdates(), room);
            default: // UPDATE
                return applyUpdate(matchingAppointments, request.getUpdates(), room);
        }
    }

    /**
     * Encuentra appointments que coinciden con los filtros.
     */
    private List<Appointment> findMatchingAppointments(
            Room room, 
            com.vinda.vinda.model.dto.appointment.BulkEditFilterDTO filters) {
        
        // Obtener appointments base de la sala
        java.time.LocalDate fallbackToday = com.vinda.vinda.utils.TimezoneUtils.nowDateFallback();
        LocalDate startDate = filters.getStartDate() != null ? filters.getStartDate() : fallbackToday;
        LocalDate endDate = filters.getEndDate() != null ? filters.getEndDate() : fallbackToday.plusDays(30);
        
        List<Appointment> appointments = appointmentRepository.findByRoomIdAndDateRange(
                room.getId(), startDate, endDate);
        
        // ✅ FILTRO ADICIONAL EN MEMORIA: Asegurar que solo consideramos appointments de salas activas
        appointments = appointments.stream()
            .filter(apt -> apt.getRoom() != null && Boolean.TRUE.equals(apt.getRoom().getIsActive()))
            .toList();
        
        // Aplicar filtros adicionales
        return appointments.stream()
                .filter(apt -> {
                    // Filtro de hora
                    if (filters.getStartTime() != null && apt.getStartTime().isBefore(filters.getStartTime())) {
                        return false;
                    }
                    if (filters.getEndTime() != null && apt.getEndTime().isAfter(filters.getEndTime())) {
                        return false;
                    }
                    
                    // Filtro de días de semana
                    if (filters.getDaysOfWeek() != null && !filters.getDaysOfWeek().isEmpty()) {
                        Weekday aptWeekday = Weekday.fromDayNumber(apt.getDate().getDayOfWeek().getValue());
                        if (!filters.getDaysOfWeek().contains(aptWeekday.name())) {
                            return false;
                        }
                    }
                    
                    // Filtro de profesionales
                    if (filters.getProfessionalIds() != null && !filters.getProfessionalIds().isEmpty()) {
                        if (apt.getProfessional() == null || 
                            !filters.getProfessionalIds().contains(apt.getProfessional().getId())) {
                            return false;
                        }
                    }
                    
                    // Filtro de solo disponibles
                    if (Boolean.TRUE.equals(filters.getOnlyAvailable())) {
                        if (apt.getStatus() != AppointmentStatus.AVAILABLE) {
                            return false;
                        }
                    }
                    
                    return true;
                })
                .collect(Collectors.toList());
    }

    /**
     * Construye el preview de la operación.
     */
    private com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO buildPreview(
            List<Appointment> appointments,
            com.vinda.vinda.model.dto.appointment.BulkEditUpdateDTO updates,
            Room room) {
        
        int total = appointments.size();
        long booked = appointments.stream()
                .filter(apt -> apt.getStatus() != AppointmentStatus.AVAILABLE)
                .count();
        long available = total - booked;
        
        List<String> warnings = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        boolean canProceed = true;
        String message = "";
        
        String action = updates.getAction() != null ? updates.getAction() : "UPDATE";
        
        switch (action) {
            case "DELETE":
                if (booked > 0) {
                    warnings.add(String.format("%d turnos reservados no se eliminarán", booked));
                }
                message = String.format("Se eliminarán %d turnos disponibles", available);
                break;
            case "REASSIGN_PROFESSIONALS":
                if (updates.getProfessionalIds() == null || updates.getProfessionalIds().isEmpty()) {
                    errors.add("Debe seleccionar al menos un profesional");
                    canProceed = false;
                }
                message = String.format("Se reasignarán %d turnos a %d profesionales", 
                        total, updates.getProfessionalIds() != null ? updates.getProfessionalIds().size() : 0);
                break;
            case "CHANGE_CAPACITY":
                if (updates.getNewCapacity() == null || updates.getNewCapacity() < 1) {
                    errors.add("La capacidad debe ser mayor a 0");
                    canProceed = false;
                } else if (room.getCapacity() != null && updates.getNewCapacity() > room.getCapacity()) {
                    warnings.add(String.format("La nueva capacidad (%d) supera la capacidad física de la sala (%d)", 
                            updates.getNewCapacity(), room.getCapacity()));
                }
                message = String.format("Se cambiará la capacidad en %d turnos a %d personas", 
                        total, updates.getNewCapacity());
                break;
            case "MOVE_TO_ROOM":
                if (updates.getTargetRoomId() == null) {
                    errors.add("Debe seleccionar una sala destino");
                    canProceed = false;
                } else {
                    try {
                        Room targetRoom = roomService.findById(updates.getTargetRoomId());
                        if (!targetRoom.getBranch().getCompany().getId().equals(room.getBranch().getCompany().getId())) {
                            errors.add("La sala destino debe pertenecer a la misma empresa");
                            canProceed = false;
                        }
                        message = String.format("Se transportarán %d turnos a la sala %s", 
                                total, targetRoom.getName());
                    } catch (EntityNotFoundException e) {
                        errors.add("La sala destino no existe");
                        canProceed = false;
                    }
                }
                break;
            default: // UPDATE
                message = String.format("Se modificarán %d turnos", total);
        }
        
        if (!errors.isEmpty()) {
            canProceed = false;
        }
        
        return com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO.builder()
                .appointmentsToModify(total)
                .appointmentsBooked((int) booked)
                .appointmentsUnchanged(0)
                .warnings(warnings)
                .errors(errors)
                .canProceed(canProceed)
                .message(message)
                .build();
    }

    /**
     * Aplica eliminación de turnos.
     */
    private com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO applyDelete(
            List<Appointment> appointments, Room room) {
        
        List<Appointment> toDelete = appointments.stream()
                .filter(apt -> apt.getStatus() == AppointmentStatus.AVAILABLE)
                .collect(Collectors.toList());
        
        appointmentRepository.deleteAll(toDelete);
        
        log.info("Deleted {} appointments from room {}", toDelete.size(), room.getId());
        
        return com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO.builder()
                .appointmentsToModify(toDelete.size())
                .appointmentsBooked(appointments.size() - toDelete.size())
                .appointmentsUnchanged(0)
                .canProceed(true)
                .message(String.format("Se eliminaron %d turnos disponibles", toDelete.size()))
                .build();
    }

    /**
     * Aplica reasignación de profesionales.
     */
    private com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO applyReassignProfessionals(
            List<Appointment> appointments,
            com.vinda.vinda.model.dto.appointment.BulkEditUpdateDTO updates,
            Room room) {
        
        if (updates.getProfessionalIds() == null || updates.getProfessionalIds().isEmpty()) {
            throw new InvalidEntityException("BulkEditUpdateDTO", "professionalIds is required for REASSIGN_PROFESSIONALS");
        }

        // WAVE-B4 fix CAT09-P-003 (audit 2026-04-25): batch load (was N findById in stream map).
        List<Long> reqProfIds = updates.getProfessionalIds();
        Map<Long, ProfessionalProfile> profMap = professionalProfileRepository.findAllById(reqProfIds).stream()
                .collect(Collectors.toMap(ProfessionalProfile::getId, p -> p));
        List<ProfessionalProfile> newProfessionals = reqProfIds.stream()
                .map(profId -> {
                    ProfessionalProfile p = profMap.get(profId);
                    if (p == null) throw new EntityNotFoundException("ProfessionalProfile", profId);
                    return p;
                })
                .collect(Collectors.toList());
        
        int modified = 0;
        for (Appointment apt : appointments) {
            // Asignar a todos los profesionales nuevos (distribuir turnos)
            // Por simplicidad, asignamos al primero. En el futuro se puede distribuir mejor.
            if (!newProfessionals.isEmpty()) {
                apt.setProfessional(newProfessionals.get(modified % newProfessionals.size()));
                modified++;
            }
        }
        
        appointmentRepository.saveAll(appointments);
        
        log.info("Reassigned {} appointments to {} professionals in room {}", 
                modified, newProfessionals.size(), room.getId());
        
        return com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO.builder()
                .appointmentsToModify(modified)
                .appointmentsBooked(0)
                .appointmentsUnchanged(0)
                .canProceed(true)
                .message(String.format("Se reasignaron %d turnos a %d profesionales", modified, newProfessionals.size()))
                .build();
    }

    /**
     * Aplica cambio de capacidad.
     */
    private com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO applyChangeCapacity(
            List<Appointment> appointments,
            com.vinda.vinda.model.dto.appointment.BulkEditUpdateDTO updates,
            Room room) {
        
        if (updates.getNewCapacity() == null || updates.getNewCapacity() < 1) {
            throw new InvalidEntityException("BulkEditUpdateDTO", "newCapacity must be >= 1");
        }
        
        for (Appointment apt : appointments) {
            apt.setMaxCapacity(updates.getNewCapacity());
        }
        
        appointmentRepository.saveAll(appointments);
        
        log.info("Changed capacity to {} for {} appointments in room {}", 
                updates.getNewCapacity(), appointments.size(), room.getId());
        
        return com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO.builder()
                .appointmentsToModify(appointments.size())
                .appointmentsBooked(0)
                .appointmentsUnchanged(0)
                .canProceed(true)
                .message(String.format("Se cambió la capacidad a %d en %d turnos", 
                        updates.getNewCapacity(), appointments.size()))
                .build();
    }

    /**
     * Aplica transporte a otra sala.
     */
    private com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO applyMoveToRoom(
            List<Appointment> appointments,
            com.vinda.vinda.model.dto.appointment.BulkEditUpdateDTO updates,
            Room sourceRoom) {
        
        if (updates.getTargetRoomId() == null) {
            throw new InvalidEntityException("BulkEditUpdateDTO", "targetRoomId is required for MOVE_TO_ROOM");
        }
        
        Room targetRoom = roomService.findById(updates.getTargetRoomId());
        
        // Validar misma empresa
        if (!targetRoom.getBranch().getCompany().getId().equals(sourceRoom.getBranch().getCompany().getId())) {
            throw new InvalidEntityException("BulkEditUpdateDTO", 
                    "Target room must belong to the same company");
        }
        
        // Validar capacidad si aplica
        if (targetRoom.getCapacity() != null) {
            long exceedingCapacity = appointments.stream()
                    .filter(apt -> apt.getMaxCapacity() != null && apt.getMaxCapacity() > targetRoom.getCapacity())
                    .count();
            if (exceedingCapacity > 0) {
                log.warn("{} appointments exceed target room capacity", exceedingCapacity);
            }
        }
        
        // Actualizar appointments
        for (Appointment apt : appointments) {
            apt.setRoom(targetRoom);
            apt.setBranch(targetRoom.getBranch());
            // Mantener company_id (misma empresa)
        }
        
        appointmentRepository.saveAll(appointments);
        
        log.info("Moved {} appointments from room {} to room {}", 
                appointments.size(), sourceRoom.getId(), targetRoom.getId());
        
        return com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO.builder()
                .appointmentsToModify(appointments.size())
                .appointmentsBooked(0)
                .appointmentsUnchanged(0)
                .canProceed(true)
                .message(String.format("Se transportaron %d turnos a la sala %s", 
                        appointments.size(), targetRoom.getName()))
                .build();
    }

    /**
     * Aplica actualización de propiedades.
     */
    private com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO applyUpdate(
            List<Appointment> appointments,
            com.vinda.vinda.model.dto.appointment.BulkEditUpdateDTO updates,
            Room room) {
        
        int modified = 0;
        for (Appointment apt : appointments) {
            boolean changed = false;
            
            if (updates.getStartTime() != null) {
                apt.setStartTime(updates.getStartTime());
                changed = true;
            }
            
            if (updates.getEndTime() != null) {
                apt.setEndTime(updates.getEndTime());
                changed = true;
            }
            
            if (updates.getSlotDurationMinutes() != null) {
                // Recalcular endTime basado en startTime + duración
                if (apt.getStartTime() != null) {
                    apt.setEndTime(apt.getStartTime().plusMinutes(updates.getSlotDurationMinutes()));
                }
                changed = true;
            }
            
            if (updates.getNotes() != null) {
                apt.setNotes(InputSanitizer.sanitizeOrNull(updates.getNotes()));
                changed = true;
            }
            
            if (changed) {
                modified++;
            }
        }
        
        appointmentRepository.saveAll(appointments);
        
        log.info("Updated {} appointments in room {}", modified, room.getId());
        
        return com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO.builder()
                .appointmentsToModify(modified)
                .appointmentsBooked(0)
                .appointmentsUnchanged(appointments.size() - modified)
                .canProceed(true)
                .message(String.format("Se modificaron %d turnos", modified))
                .build();
    }
    
    // ==================== DETECCIÓN DE CONFLICTOS DE PROFESIONALES ====================
    
    /**
     * Detecta conflictos de profesionales con horarios en otras salas de la misma empresa.
     * 
     * @param room Sala actual donde se quieren asignar horarios
     * @param professionals Profesionales a asignar
     * @param dto Datos de los horarios a crear
     * @return Lista de conflictos por profesional
     */
    private List<com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO> detectProfessionalConflicts(
            Room room,
            List<ProfessionalProfile> professionals,
            GenerateAppointmentsDTO dto) {
        
        log.info("Detecting professional conflicts for {} professionals", professionals.size());
        
        List<com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO> professionalConflicts = new ArrayList<>();
        Company company = room.getBranch().getCompany();
        
        for (ProfessionalProfile professional : professionals) {
            log.info("Checking conflicts for professional: {}", professional.getFullName());
            
            // Obtener turnos del profesional en otras salas de la misma empresa en el rango de fechas
            List<Appointment> existingAppointments = appointmentRepository
                .findByProfessionalInOtherRoomsAndDateRange(
                    professional.getId(),
                    company.getId(),
                    room.getId(),
                    dto.getValidFrom(),
                    dto.getValidUntil()
                );
            
            log.info("Found {} existing appointments for professional {} in other rooms", 
                    existingAppointments.size(), professional.getFullName());
            
            // Generar lista de horarios propuestos para este profesional
            List<com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO> proposedAppointments = 
                generateProposedAppointments(dto, room);
            
            // Detectar conflictos entre horarios existentes y propuestos
            List<com.vinda.vinda.model.dto.appointment.ConflictDetailDTO> conflicts = new ArrayList<>();
            
            for (com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO proposed : proposedAppointments) {
                LocalDate proposedDate = LocalDate.parse(proposed.getDate());
                LocalTime proposedStart = LocalTime.parse(proposed.getStart());
                LocalTime proposedEnd = LocalTime.parse(proposed.getEnd());
                
                // Buscar appointments existentes que se solapen
                for (Appointment existing : existingAppointments) {
                    if (existing.getDate().equals(proposedDate) &&
                        timesOverlap(proposedStart, proposedEnd, existing.getStartTime(), existing.getEndTime())) {
                        
                        // Verificar si tiene reservas
                        boolean hasBookings = existing.getStatus() != AppointmentStatus.AVAILABLE;
                        int bookingsCount = hasBookings ? 1 : 0; // Simplificado
                        
                        com.vinda.vinda.model.dto.appointment.ConflictDetailDTO conflict = 
                            com.vinda.vinda.model.dto.appointment.ConflictDetailDTO.builder()
                            .conflictId(java.util.UUID.randomUUID().toString())
                            .date(existing.getDate().toString())
                            .startTime(existing.getStartTime().toString())
                            .endTime(existing.getEndTime().toString())
                            .conflictingRoomId(existing.getRoom().getId())
                            .conflictingRoomName(existing.getRoom().getName())
                            .appointmentId(existing.getId())
                            .hasBookings(hasBookings)
                            .resolvable(!hasBookings)
                            .bookingsCount(bookingsCount)
                            .proposedStartTime(proposed.getStart())
                            .proposedEndTime(proposed.getEnd())
                            .build();
                        
                        conflicts.add(conflict);
                    }
                }
            }
            
            // Si hay conflictos para este profesional, agregar a la lista
            if (!conflicts.isEmpty()) {
                int resolvable = (int) conflicts.stream().filter(com.vinda.vinda.model.dto.appointment.ConflictDetailDTO::isResolvable).count();
                int blocking = (int) conflicts.stream().filter(c -> !c.isResolvable()).count();
                
                // Convertir appointments existentes a DTOs para el calendario
                List<com.vinda.vinda.model.dto.appointment.ExistingAppointmentDTO> existingDTOs = 
                    existingAppointments.stream().map(apt -> 
                        com.vinda.vinda.model.dto.appointment.ExistingAppointmentDTO.builder()
                        .id(apt.getId())
                        .date(apt.getDate().toString())
                        .start(apt.getStartTime().toString())
                        .end(apt.getEndTime().toString())
                        .roomName(apt.getRoom().getName())
                        .hasBookings(apt.getStatus() != AppointmentStatus.AVAILABLE)
                        .color(apt.getStatus() != AppointmentStatus.AVAILABLE ? "#ef4444" : "#9ca3af")
                        .build()
                    ).collect(Collectors.toList());
                
                // Verificar si el profesional es el único en turnos con reservas
                com.vinda.vinda.model.dto.appointment.MinimumProfessionalWarningDTO minimumWarning = 
                    checkMinimumProfessionalRequirement(professional, conflicts);
                
                com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO professionalConflict = 
                    com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO.builder()
                    .professionalId(professional.getId())
                    .professionalName(professional.getFullName())
                    .totalConflicts(conflicts.size())
                    .resolvableConflicts(resolvable)
                    .blockingConflicts(blocking)
                    .conflicts(conflicts)
                    .existingAppointments(existingDTOs)
                    .proposedAppointments(proposedAppointments)
                    .minimumProfessionalWarning(minimumWarning)
                    .build();
                
                professionalConflicts.add(professionalConflict);
                
                log.info("Professional {} has {} conflicts ({} resolvable, {} blocking)",
                        professional.getFullName(), conflicts.size(), resolvable, blocking);
            }
        }
        
        log.info("Total professionals with conflicts: {}", professionalConflicts.size());
        return professionalConflicts;
    }
    
    /**
     * Verifica si reasignar este profesional dejaría turnos sin profesionales.
     * Esto ocurre cuando el profesional es el único asignado a turnos que ya tienen reservas.
     * 
     * @param professional Profesional a verificar
     * @param conflicts Lista de conflictos detectados
     * @return DTO con advertencia si hay turnos afectados, null si no hay problema
     */
    private com.vinda.vinda.model.dto.appointment.MinimumProfessionalWarningDTO checkMinimumProfessionalRequirement(
            ProfessionalProfile professional,
            List<com.vinda.vinda.model.dto.appointment.ConflictDetailDTO> conflicts) {
        
        // Obtener todos los appointments con reservas que se quieren eliminar
        List<Long> bookedAppointmentIds = conflicts.stream()
            .filter(c -> c.isHasBookings())
            .map(c -> c.getAppointmentId())
            .distinct()
            .collect(Collectors.toList());
        
        if (bookedAppointmentIds.isEmpty()) {
            return null; // No hay appointments con reservas, no hay problema
        }
        
        // Para cada appointment con reservas, verificar si el profesional es el único
        List<com.vinda.vinda.model.dto.appointment.MinimumProfessionalWarningDTO.AffectedAppointmentDTO> affectedAppointments = 
            new ArrayList<>();
        
        for (Long appointmentId : bookedAppointmentIds) {
            Appointment appointment = appointmentRepository.findById(appointmentId).orElse(null);
            if (appointment == null) continue;
            
            // Contar cuántos profesionales tiene este appointment
            // Por ahora asumimos que cada appointment tiene solo un profesional
            // En el futuro, esto deberá consultar una tabla de relación appointment-professionals
            int professionalCount = (appointment.getProfessional() != null) ? 1 : 0;
            
            // Si solo hay 1 profesional y es el que estamos reasignando
            if (professionalCount == 1 && 
                appointment.getProfessional() != null && 
                appointment.getProfessional().getId().equals(professional.getId())) {
                
                // Contar reservas (simplificado, asume status != AVAILABLE significa reservado)
                int bookingsCount = (appointment.getStatus() != AppointmentStatus.AVAILABLE) ? 1 : 0;
                
                com.vinda.vinda.model.dto.appointment.MinimumProfessionalWarningDTO.AffectedAppointmentDTO affectedDto = 
                    com.vinda.vinda.model.dto.appointment.MinimumProfessionalWarningDTO.AffectedAppointmentDTO.builder()
                    .appointmentId(appointment.getId())
                    .date(appointment.getDate().toString())
                    .startTime(appointment.getStartTime().toString())
                    .endTime(appointment.getEndTime().toString())
                    .roomName(appointment.getRoom().getName())
                    .bookingsCount(bookingsCount)
                    .build();
                
                affectedAppointments.add(affectedDto);
            }
        }
        
        // Si hay appointments afectados, retornar advertencia
        if (!affectedAppointments.isEmpty()) {
            log.warn("Professional {} is the only one assigned to {} appointments with bookings. " +
                    "Reassigning will leave these appointments without professionals.",
                    professional.getFullName(), affectedAppointments.size());
            
            return com.vinda.vinda.model.dto.appointment.MinimumProfessionalWarningDTO.builder()
                .professionalId(professional.getId())
                .professionalName(professional.getFullName())
                .affectedAppointmentsCount(affectedAppointments.size())
                .affectedAppointments(affectedAppointments)
                .build();
        }
        
        return null; // No hay problema
    }
    
    /**
     * Genera lista de horarios propuestos basados en el DTO.
     */
    private List<com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO> generateProposedAppointments(
            GenerateAppointmentsDTO dto, Room room) {
        
        List<com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO> proposed = new ArrayList<>();
        LocalDate currentDate = dto.getValidFrom();
        
        while (!currentDate.isAfter(dto.getValidUntil())) {
            Weekday weekday = Weekday.fromDayNumber(currentDate.getDayOfWeek().getValue());
            
            if (dto.getDaysOfWeek().contains(weekday)) {
                LocalTime currentTime = dto.getStartTime();
                
                while (currentTime.plusMinutes(dto.getSlotDurationMinutes()).isBefore(dto.getEndTime()) ||
                       currentTime.plusMinutes(dto.getSlotDurationMinutes()).equals(dto.getEndTime())) {
                    
                    LocalTime slotStart = currentTime;
                    LocalTime slotEnd = currentTime.plusMinutes(dto.getSlotDurationMinutes());
                    
                    com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO proposedApt = 
                        com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO.builder()
                        .date(currentDate.toString())
                        .start(slotStart.toString())
                        .end(slotEnd.toString())
                        .roomName(room.getName())
                        .color("#10b981")
                        .blocked(false)
                        .build();
                    
                    proposed.add(proposedApt);
                    
                    // Avanzar al siguiente slot (considerando descansos)
                    if (dto.getHasBreaks() && dto.getBreakDurationMinutes() > 0) {
                        currentTime = slotEnd.plusMinutes(dto.getBreakDurationMinutes());
                    } else {
                        currentTime = slotEnd;
                    }
                }
            }
            
            currentDate = currentDate.plusDays(1);
        }
        
        return proposed;
    }
    
    /**
     * Aplica las decisiones del usuario sobre conflictos de profesionales.
     * 
     * @param room Sala actual
     * @param professionals Profesionales originales
     * @param dto DTO con las decisiones
     */
    private void applyProfessionalDecisions(
            Room room,
            List<ProfessionalProfile> professionals,
            GenerateAppointmentsDTO dto) {
        
        if (dto.getProfessionalDecisions() == null || dto.getProfessionalDecisions().isEmpty()) {
            log.info("No professional decisions to apply");
            return;
        }
        
        log.info("Applying decisions for {} professionals", dto.getProfessionalDecisions().size());
        log.info("Professional decisions received: {}", dto.getProfessionalDecisions().keySet());
        
        for (java.util.Map.Entry<Long, com.vinda.vinda.model.dto.appointment.ProfessionalDecisionDTO> entry : 
             dto.getProfessionalDecisions().entrySet()) {
            
            Long professionalId = entry.getKey();
            com.vinda.vinda.model.dto.appointment.ProfessionalDecisionDTO decision = entry.getValue();
            
            log.info("Processing decision for professional {}: action={}", professionalId, decision.getAction());
            
            if ("reasignar".equals(decision.getAction()) || "reasignar_y_eliminar_turnos".equals(decision.getAction())) {
                // Validar y eliminar duplicados en appointmentsToDelete
                if (decision.getAppointmentsToDelete() != null && !decision.getAppointmentsToDelete().isEmpty()) {
                    // Eliminar duplicados
                    List<Long> uniqueIds = decision.getAppointmentsToDelete().stream()
                            .distinct()
                            .collect(Collectors.toList());
                    
                    int duplicatesCount = decision.getAppointmentsToDelete().size() - uniqueIds.size();
                    if (duplicatesCount > 0) {
                        log.warn("[WARN] Found {} duplicate IDs in appointmentsToDelete for professional {}. Original size: {}, unique size: {}",
                                duplicatesCount, professionalId, decision.getAppointmentsToDelete().size(), uniqueIds.size());
                    }
                    
                    log.info("Deleting {} unique appointments for professional {} (action: {})", 
                            uniqueIds.size(), professionalId, decision.getAction());
                    
                    try {
                        appointmentRepository.deleteAllById(uniqueIds);
                        log.info("[OK] Successfully deleted {} appointments", uniqueIds.size());
                    } catch (Exception e) {
                        log.error("[ERROR] Failed to delete appointments for professional {}: {}", professionalId, e.getMessage());
                        throw new RuntimeException("Error al eliminar turnos del profesional " + professionalId, e);
                    }
                }
                
                // Si es "reasignar_y_eliminar_turnos", también eliminar los turnos que quedarían sin profesionales
                // (esto ya se hizo al incluirlos en appointmentsToDelete en el frontend)
                
                // Los nuevos appointments se crearán en el flujo normal
                // pero solo los especificados en appointmentsToCreate
                
            } else if ("no_asignar".equals(decision.getAction())) {
                // Remover este profesional de la lista
                professionals.removeIf(p -> p.getId().equals(professionalId));
                log.info("Professional {} will NOT be assigned to this room", professionalId);
            }
        }
        
        log.info("Professional decisions applied. Remaining professionals: {}", professionals.size());
    }
    
    /**
     * Detecta conflictos de profesionales para un horario único (SingleAppointmentDTO).
     */
    private List<com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO> detectProfessionalConflictsForSingle(
            Room room,
            List<ProfessionalProfile> professionals,
            SingleAppointmentDTO dto) {
        
        log.info("Detecting professional conflicts for single appointment");
        
        List<com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO> professionalConflicts = new ArrayList<>();
        Company company = room.getBranch().getCompany();
        
        for (ProfessionalProfile professional : professionals) {
            log.info("Checking conflicts for professional: {}", professional.getFullName());
            
            // Obtener turnos del profesional en otras salas de la misma empresa en esa fecha
            List<Appointment> existingAppointments = appointmentRepository
                .findByProfessionalInOtherRoomsOnDate(
                    professional.getId(),
                    company.getId(),
                    room.getId(),
                    dto.getDate()
                );
            
            log.info("Found {} existing appointments for professional {} on date {}", 
                    existingAppointments.size(), professional.getFullName(), dto.getDate());
            
            // Crear horario propuesto
            com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO proposed = 
                com.vinda.vinda.model.dto.appointment.ProposedAppointmentDTO.builder()
                .date(dto.getDate().toString())
                .start(dto.getStartTime().toString())
                .end(dto.getEndTime().toString())
                .roomName(room.getName())
                .color("#10b981")
                .blocked(false)
                .build();
            
            // Detectar conflictos
            List<com.vinda.vinda.model.dto.appointment.ConflictDetailDTO> conflicts = new ArrayList<>();
            
            for (Appointment existing : existingAppointments) {
                if (timesOverlap(dto.getStartTime(), dto.getEndTime(), 
                                 existing.getStartTime(), existing.getEndTime())) {
                    
                    boolean hasBookings = existing.getStatus() != AppointmentStatus.AVAILABLE;
                    int bookingsCount = hasBookings ? 1 : 0;
                    
                    com.vinda.vinda.model.dto.appointment.ConflictDetailDTO conflict = 
                        com.vinda.vinda.model.dto.appointment.ConflictDetailDTO.builder()
                        .conflictId(java.util.UUID.randomUUID().toString())
                        .date(existing.getDate().toString())
                        .startTime(existing.getStartTime().toString())
                        .endTime(existing.getEndTime().toString())
                        .conflictingRoomId(existing.getRoom().getId())
                        .conflictingRoomName(existing.getRoom().getName())
                        .appointmentId(existing.getId())
                        .hasBookings(hasBookings)
                        .resolvable(!hasBookings)
                        .bookingsCount(bookingsCount)
                        .proposedStartTime(dto.getStartTime().toString())
                        .proposedEndTime(dto.getEndTime().toString())
                        .build();
                    
                    conflicts.add(conflict);
                }
            }
            
            if (!conflicts.isEmpty()) {
                int resolvable = (int) conflicts.stream().filter(com.vinda.vinda.model.dto.appointment.ConflictDetailDTO::isResolvable).count();
                int blocking = (int) conflicts.stream().filter(c -> !c.isResolvable()).count();
                
                // Convertir appointments existentes a DTOs
                List<com.vinda.vinda.model.dto.appointment.ExistingAppointmentDTO> existingDTOs = 
                    existingAppointments.stream().map(apt -> 
                        com.vinda.vinda.model.dto.appointment.ExistingAppointmentDTO.builder()
                        .id(apt.getId())
                        .date(apt.getDate().toString())
                        .start(apt.getStartTime().toString())
                        .end(apt.getEndTime().toString())
                        .roomName(apt.getRoom().getName())
                        .hasBookings(apt.getStatus() != AppointmentStatus.AVAILABLE)
                        .color(apt.getStatus() != AppointmentStatus.AVAILABLE ? "#ef4444" : "#9ca3af")
                        .build()
                    ).collect(Collectors.toList());
                
                // Verificar si el profesional es el único en turnos con reservas
                com.vinda.vinda.model.dto.appointment.MinimumProfessionalWarningDTO minimumWarning = 
                    checkMinimumProfessionalRequirement(professional, conflicts);
                
                com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO professionalConflict = 
                    com.vinda.vinda.model.dto.appointment.ProfessionalConflictDTO.builder()
                    .professionalId(professional.getId())
                    .professionalName(professional.getFullName())
                    .totalConflicts(conflicts.size())
                    .resolvableConflicts(resolvable)
                    .blockingConflicts(blocking)
                    .conflicts(conflicts)
                    .existingAppointments(existingDTOs)
                    .proposedAppointments(List.of(proposed))
                    .minimumProfessionalWarning(minimumWarning)
                    .build();
                
                professionalConflicts.add(professionalConflict);
                
                log.info("Professional {} has {} conflicts ({} resolvable, {} blocking)",
                        professional.getFullName(), conflicts.size(), resolvable, blocking);
            }
        }
        
        log.info("Total professionals with conflicts for single appointment: {}", professionalConflicts.size());
        return professionalConflicts;
    }
    
    /**
     * Aplica decisiones de profesionales para horario único.
     */
    private void applyProfessionalDecisionsForSingle(
            Room room,
            List<ProfessionalProfile> professionals,
            SingleAppointmentDTO dto) {
        
        if (dto.getProfessionalDecisions() == null || dto.getProfessionalDecisions().isEmpty()) {
            log.info("No professional decisions to apply for single appointment");
            return;
        }
        
        log.info("Applying decisions for {} professionals (single appointment)", dto.getProfessionalDecisions().size());
        
        for (java.util.Map.Entry<Long, com.vinda.vinda.model.dto.appointment.ProfessionalDecisionDTO> entry : 
             dto.getProfessionalDecisions().entrySet()) {
            
            Long professionalId = entry.getKey();
            com.vinda.vinda.model.dto.appointment.ProfessionalDecisionDTO decision = entry.getValue();
            
            if ("reasignar".equals(decision.getAction()) || "reasignar_y_eliminar_turnos".equals(decision.getAction())) {
                if (decision.getAppointmentsToDelete() != null && !decision.getAppointmentsToDelete().isEmpty()) {
                    log.info("Deleting {} appointments for professional {}", 
                            decision.getAppointmentsToDelete().size(), professionalId);
                    appointmentRepository.deleteAllById(decision.getAppointmentsToDelete());
                }
            } else if ("no_asignar".equals(decision.getAction())) {
                professionals.removeIf(p -> p.getId().equals(professionalId));
                log.info("Professional {} will NOT be assigned to this single appointment", professionalId);
            }
        }
        
        log.info("Professional decisions applied for single appointment. Remaining professionals: {}", professionals.size());
    }

    /**
     * Filtra appointments que ya existen como slots activos en la BD.
     * Previene la creación de duplicados cuando la detección de conflictos
     * no alcanzó a cubrir un caso edge o hay concurrencia.
     */
    private List<Appointment> filterDuplicateActiveSlots(List<Appointment> candidates) {
        List<Appointment> unique = new java.util.ArrayList<>();
        for (Appointment apt : candidates) {
            if (apt.getProfessional() == null || apt.getRoom() == null) {
                unique.add(apt);
                continue;
            }
            long existing = appointmentRepository.countActiveSlot(
                    apt.getRoom().getId(),
                    apt.getProfessional().getId(),
                    apt.getDate(),
                    apt.getStartTime());
            if (existing == 0) {
                unique.add(apt);
            } else {
                log.warn("[Generation] Duplicate active slot filtered: prof={}, room={}, date={}, time={}",
                        apt.getProfessional().getId(), apt.getRoom().getId(), apt.getDate(), apt.getStartTime());
            }
        }
        return unique;
    }
}



