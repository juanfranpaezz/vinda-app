package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.availability.AvailableProfessionalDTO;
import com.vinda.vinda.model.dto.availability.RoomAvailabilityResponseDTO;
import com.vinda.vinda.model.dto.availability.RoomSlotDTO;
import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.service.RoomAvailabilityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de disponibilidad de salas.
 *
 * REFACTOR B-BE-1 (2026-05-29 — riesgo crítico B5 del plan):
 * Esta clase ahora distingue modo DINÁMICO vs CLÁSICO por profesional asignado a la sala.
 *
 * - Modo DINÁMICO (TODOS los profesionales de la sala con isDynamicSlots=true):
 *   delega a AvailabilityService.getDynamicSlotsWithBuffer para calcular slots on-the-fly
 *   desde ServiceScheduleRule + Appointments confirmados, sin requerir Appointments AVAILABLE
 *   pre-generados como filler. Esta es la nueva semántica V1.0-Laura.
 *
 * - Modo CLÁSICO (NINGÚN profesional dinámico, o caso mixto fallback):
 *   mantiene el flow legacy que lee Appointments con status=AVAILABLE. Backward compat 100%
 *   para empresas que NO migraron a dynamic slots.
 *
 * Caso edge (mixto: algunos profs dinámicos + algunos clásicos en la misma sala):
 *   V1.0-Laura fallback al flow clásico (con log warning). En V1.0 Laura tiene 1 sala con
 *   1 profesional, por lo que el caso mixto no aplica. V1.1 podría refinar a merging real.
 *
 * @author VINDA Team
 * @since 2026-02-09
 * @lastModified 2026-05-29 (REFACTOR B-BE-1)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoomAvailabilityServiceImpl implements RoomAvailabilityService {

    private final RoomRepository roomRepository;
    private final AppointmentRepository appointmentRepository;
    private final ScheduleSetRepository scheduleSetRepository;
    private final StrikePolicyRepository strikePolicyRepository;
    // REFACTOR B-BE-1 (2026-05-29): inyectados para detectar modo dinámico + delegar al motor on-the-fly.
    private final ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    private final DynamicSlotsService dynamicSlotsService;
    private final AvailabilityService availabilityService;
    private final ProfessionalServiceRepository professionalServiceRepository;

    @Override
    @Transactional(readOnly = true)
    public RoomAvailabilityResponseDTO getRoomAvailability(
            Long companyId,
            Long branchId,
            Long roomId,
            LocalDate date,
            Integer slotMinutes) {

        log.info("Calculating room availability: room={}, date={}, slotMinutes={}",
                roomId, date, slotMinutes);

        // Validar que la sala existe y pertenece a la sucursal/empresa correcta
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new EntityNotFoundException("Room", roomId));

        // Resolver branch y company una sola vez (evita múltiples lazy loads)
        Branch branch = room.getBranch();
        Company roomCompany = branch.getCompany();

        if (!branch.getId().equals(branchId)) {
            throw new IllegalArgumentException("Room does not belong to branch " + branchId);
        }

        if (!roomCompany.getId().equals(companyId)) {
            throw new IllegalArgumentException("Room does not belong to company " + companyId);
        }

        // Determinar si la empresa requiere profesional en los turnos
        int minProfRequired = roomCompany.getMinProfessionalsRequired() != null
                ? roomCompany.getMinProfessionalsRequired()
                : 1;
        boolean requiresProfessional = minProfRequired > 0;

        log.info("Company minProfessionalsRequired={}, requiresProfessional={}", minProfRequired, requiresProfessional);

        // REFACTOR B-BE-1 (2026-05-29): detección modo dinámico vs clásico para esta sala.
        // Si TODOS los profesionales activos asignados a la sala están en isDynamicSlots=true
        // para esta company → modo dinámico → cálculo on-the-fly.
        // Si NINGUNO o caso mixto → flow clásico legacy (preserva backward compat).
        if (requiresProfessional) {
            List<ProfessionalProfile> assignedProfs = getActiveAssignedProfessionals(room);
            ModeClassification mode = classifyDynamicMode(assignedProfs, roomCompany.getId());
            log.info("[REFACTOR-B-BE-1] Room {} mode classification: {} ({} professionals total, {} dynamic)",
                    roomId, mode.label, assignedProfs.size(), mode.dynamicCount);

            if (mode == ModeClassification.ALL_DYNAMIC) {
                return computeOnTheFlyAvailability(
                        room, branch, roomCompany, assignedProfs, date, slotMinutes);
            }
            if (mode == ModeClassification.MIXED) {
                log.warn("[REFACTOR-B-BE-1] Room {} has MIXED dynamic/classic professionals — falling back to classic flow. " +
                        "V1.1 deuda: refinar a merging.", roomId);
            }
        }

        // ===== FLOW CLÁSICO (legacy backward compat) =====
        // Obtener todos los appointments AVAILABLE de esta sala en esta fecha
        // ✅ FIX ERROR #7: También incluir CONFIRMED con capacidad disponible (turnos grupales)
        LocalDate nextDay = date.plusDays(1);
        List<Appointment> availableAppointments = appointmentRepository
                .findByRoomIdAndDateRange(roomId, date, nextDay)
                .stream()
                .filter(apt -> apt.getStatus() == AppointmentStatus.AVAILABLE ||
                              (apt.getStatus() == AppointmentStatus.CONFIRMED && apt.hasAvailableCapacity()))
                // Si la empresa requiere profesional: solo turnos con profesional asignado
                // Si NO requiere profesional (alquiler de espacios): incluir turnos sin profesional
                .filter(apt -> requiresProfessional ? apt.getProfessional() != null : apt.getProfessional() == null)
                .filter(apt -> !Boolean.TRUE.equals(apt.getNeedsReassignment())) // Excluir huérfanos
                .collect(Collectors.toList());

        log.info("Found {} available appointments for room {} on {}",
                availableAppointments.size(), roomId, date);

        // Agrupar appointments por slot de tiempo (startTime + endTime)
        Map<String, List<Appointment>> appointmentsBySlot = new HashMap<>();

        for (Appointment apt : availableAppointments) {
            String slotKey = apt.getStartTime() + "_" + apt.getEndTime();
            appointmentsBySlot.computeIfAbsent(slotKey, k -> new ArrayList<>()).add(apt);
        }

        // Convertir a DTOs
        List<RoomSlotDTO> slots = new ArrayList<>();

        for (Map.Entry<String, List<Appointment>> entry : appointmentsBySlot.entrySet()) {
            List<Appointment> slotAppointments = entry.getValue();

            // Tomar el primer appointment como referencia para startTime/endTime y service
            Appointment firstApt = slotAppointments.get(0);
            LocalDateTime startAt = LocalDateTime.of(date, firstApt.getStartTime());
            LocalDateTime endAt = LocalDateTime.of(date, firstApt.getEndTime());

            // Extraer serviceId y serviceName
            Long serviceId = firstApt.getService() != null ? firstApt.getService().getId() : null;
            String serviceName = firstApt.getService() != null ? firstApt.getService().getName() : null;

            // Extraer profesionales únicos con modos de reserva permitidos (ScheduleSet válido ese día)
            List<AvailableProfessionalDTO> professionals = requiresProfessional
                    ? slotAppointments.stream()
                            .filter(apt -> apt.getProfessional() != null)
                            .map(Appointment::getProfessional)
                            .distinct()
                            .map(prof -> buildAvailableProfessionalDTO(prof, date))
                            .collect(Collectors.toList())
                    : Collections.emptyList(); // Sin profesionales para empresas de alquiler

            slots.add(RoomSlotDTO.builder()
                    .startAt(startAt)
                    .endAt(endAt)
                    .serviceId(serviceId)
                    .serviceName(serviceName)
                    .availableProfessionals(professionals)
                    .build());
        }

        // Ordenar slots por hora de inicio
        slots.sort(Comparator.comparing(RoomSlotDTO::getStartAt));

        // Config turno de última hora (para aviso/sobreprecio en frontend)
        Integer minHours = strikePolicyRepository.findByCompany(roomCompany)
                .map(com.vinda.vinda.model.entity.StrikePolicy::getMinHoursBeforeCancel)
                .orElse(null);

        return RoomAvailabilityResponseDTO.builder()
                .date(date)
                .slotMinutes(slotMinutes)
                .slots(slots)
                .allowEmergencyBooking(roomCompany.getAllowEmergencyBooking())
                .emergencySurcharge(roomCompany.getEmergencySurcharge())
                .emergencyAutoApprove(roomCompany.getEmergencyAutoApprove())
                .minHoursBeforeCancel(minHours)
                // Multi-TZ V1.0: emit branch's IANA timezone so frontend can dual-render
                // ("15:00 BA = 13:00 NY") when client browser TZ differs.
                .branchTimezone(branch.getTimezone())
                .build();
    }

    // ==================== REFACTOR B-BE-1: helpers modo dinámico ====================

    /**
     * REFACTOR B-BE-1: clasifica si la sala debe usar el flow dinámico (on-the-fly) o el clásico.
     *
     * - ALL_DYNAMIC: hay ≥1 profesional asignado Y TODOS están en isDynamicSlots=true.
     * - ALL_CLASSIC: hay ≥1 profesional asignado Y NINGUNO está en dinámico (caso típico legacy).
     * - MIXED:       hay ≥1 dinámico + ≥1 clásico → V1.0 fallback al clásico.
     * - NO_PROFS:    no hay profesionales asignados activos → comportamiento clásico (puede ser
     *                space-rental u onboarding incompleto).
     */
    private ModeClassification classifyDynamicMode(List<ProfessionalProfile> profs, Long companyId) {
        if (profs.isEmpty()) {
            return ModeClassification.NO_PROFS;
        }
        int dynamicCount = 0;
        for (ProfessionalProfile prof : profs) {
            if (dynamicSlotsService.isDynamicSlotsEnabled(prof.getId(), companyId)) {
                dynamicCount++;
            }
        }
        ModeClassification mode;
        if (dynamicCount == profs.size()) {
            mode = ModeClassification.ALL_DYNAMIC;
        } else if (dynamicCount == 0) {
            mode = ModeClassification.ALL_CLASSIC;
        } else {
            mode = ModeClassification.MIXED;
        }
        mode.dynamicCount = dynamicCount;
        return mode;
    }

    /**
     * REFACTOR B-BE-1: obtiene los profesionales únicos con asignación activa a la sala.
     * Usa ProfessionalRoomAssignment (no ProfessionalSchedule) porque queremos saber quién
     * "trabaja en esta sala", no qué horarios tiene declarados.
     */
    private List<ProfessionalProfile> getActiveAssignedProfessionals(Room room) {
        return professionalRoomAssignmentRepository.findByRoomAndIsActiveTrue(room).stream()
                .map(ProfessionalRoomAssignment::getProfessional)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * REFACTOR B-BE-1: calcula la disponibilidad de la sala on-the-fly, sin requerir Appointments
     * AVAILABLE pre-persistidos.
     *
     * Algoritmo:
     * 1. Para cada profesional asignado a la sala:
     *    a. Obtener servicios que ofrece (ProfessionalService activos).
     *    b. Para cada servicio: invocar AvailabilityService.getDynamicSlotsWithBuffer →
     *       devuelve la lista de slots disponibles considerando rules + appointments
     *       confirmados + ausencias + GCal.
     * 2. Agrupar slots por (startTime, endTime) y unir los profesionales que comparten ese slot.
     * 3. Mapear a RoomSlotDTO (mismo shape que el flow clásico para preservar contract con frontend).
     *
     * El motor `getDynamicSlotsWithBuffer` ya:
     *  - aplica Paso 1.5 (intersección con ServiceScheduleRule del servicio + día).
     *  - resta Appointments CONFIRMED/PENDING_APPROVAL del profesional + fecha.
     *  - aplica buffer del assignment.
     *  - resta ausencias y GCal.
     *  - usa la duración efectiva per-rule (Q5=A override).
     */
    private RoomAvailabilityResponseDTO computeOnTheFlyAvailability(
            Room room,
            Branch branch,
            Company company,
            List<ProfessionalProfile> assignedProfs,
            LocalDate date,
            Integer slotMinutes) {

        log.info("[REFACTOR-B-BE-1] Computing on-the-fly availability for room {} on {} ({} professionals)",
                room.getId(), date, assignedProfs.size());

        // Estructura: key=(serviceId,startTime,endTime) → list de profesionales en ese slot
        // Usar string keys evita override de equals/hashCode en records temporales.
        Map<String, List<ProfessionalProfile>> profsBySlotKey = new LinkedHashMap<>();
        // Cache lateral: key=(serviceId,startTime) → metadata del slot (serviceName, datetime)
        // Se popula en el primer encuentro de cada slot único.
        Map<String, RoomSlotDTO.RoomSlotDTOBuilder> slotMetaByKey = new LinkedHashMap<>();

        for (ProfessionalProfile prof : assignedProfs) {
            int bufferMinutes = dynamicSlotsService.getBufferMinutes(prof.getId(), company.getId());

            // Servicios activos del profesional. Si tiene N servicios, cada uno se evalúa por separado
            // contra sus propias ServiceScheduleRules. Esto refleja exactamente el caso Laura (3 servicios
            // con configs distintas por día).
            List<ProfessionalService> activeServices =
                    professionalServiceRepository.findByProfessionalAndIsActive(prof, true);

            for (ProfessionalService ps : activeServices) {
                if (ps.getService() == null) continue;
                com.vinda.vinda.model.entity.Service service = ps.getService();

                // Multi-tenant guard (R-04): no calcular slots para servicios de otra empresa
                // (no debería ocurrir si las asignaciones están bien, pero defense in depth).
                if (service.getCompany() == null || !service.getCompany().getId().equals(company.getId())) {
                    continue;
                }

                List<AvailableSlotDTO> serviceSlots = availabilityService
                        .getDynamicSlotsWithBuffer(prof, date, service, bufferMinutes);

                for (AvailableSlotDTO slot : serviceSlots) {
                    String slotKey = service.getId() + "_" + slot.getStartTime() + "_" + slot.getEndTime();
                    profsBySlotKey.computeIfAbsent(slotKey, k -> new ArrayList<>()).add(prof);

                    // Popular metadata la primera vez que vemos este slot
                    slotMetaByKey.computeIfAbsent(slotKey, k ->
                            RoomSlotDTO.builder()
                                    .startAt(LocalDateTime.of(date, slot.getStartTime()))
                                    .endAt(LocalDateTime.of(date, slot.getEndTime()))
                                    .serviceId(service.getId())
                                    .serviceName(service.getName())
                    );
                }
            }
        }

        // Convertir las entries del map a RoomSlotDTO
        List<RoomSlotDTO> slots = new ArrayList<>();
        for (Map.Entry<String, List<ProfessionalProfile>> entry : profsBySlotKey.entrySet()) {
            List<ProfessionalProfile> profsForSlot = entry.getValue().stream()
                    .distinct() // por si el mismo prof aparece dos veces vía servicios distintos en mismo slot
                    .collect(Collectors.toList());

            List<AvailableProfessionalDTO> profDTOs = profsForSlot.stream()
                    .map(p -> buildAvailableProfessionalDTO(p, date))
                    .collect(Collectors.toList());

            RoomSlotDTO.RoomSlotDTOBuilder builder = slotMetaByKey.get(entry.getKey());
            slots.add(builder.availableProfessionals(profDTOs).build());
        }

        // Ordenar slots por hora de inicio (mismo orden que flow clásico)
        slots.sort(Comparator.comparing(RoomSlotDTO::getStartAt));

        // Config turno de última hora (idéntico a flow clásico — no es exclusivo del modo)
        Integer minHours = strikePolicyRepository.findByCompany(company)
                .map(com.vinda.vinda.model.entity.StrikePolicy::getMinHoursBeforeCancel)
                .orElse(null);

        log.info("[REFACTOR-B-BE-1] Computed {} on-the-fly slots for room {} on {}",
                slots.size(), room.getId(), date);

        return RoomAvailabilityResponseDTO.builder()
                .date(date)
                .slotMinutes(slotMinutes)
                .slots(slots)
                .allowEmergencyBooking(company.getAllowEmergencyBooking())
                .emergencySurcharge(company.getEmergencySurcharge())
                .emergencyAutoApprove(company.getEmergencyAutoApprove())
                .minHoursBeforeCancel(minHours)
                .branchTimezone(branch.getTimezone())
                .build();
    }

    /**
     * REFACTOR B-BE-1: clasificación del modo de la sala para decidir el flow.
     * Enum con field mutable porque queremos retornar también el conteo dinámico para logging,
     * sin envolver en otro DTO.
     */
    private enum ModeClassification {
        ALL_DYNAMIC("ALL_DYNAMIC"),
        ALL_CLASSIC("ALL_CLASSIC"),
        MIXED("MIXED"),
        NO_PROFS("NO_PROFS");

        final String label;
        int dynamicCount;

        ModeClassification(String label) {
            this.label = label;
        }
    }

    private AvailableProfessionalDTO buildAvailableProfessionalDTO(ProfessionalProfile prof, LocalDate date) {
        Boolean allowNormal = true;
        Boolean allowMembership = false;
        Boolean allowFixedClass = false;
        Long scheduleSetId = null;
        java.math.BigDecimal fixedClassMonthlyPrice = null;
        String fixedClassCurrency = null;
        List<ScheduleSet> sets = scheduleSetRepository.findByProfessionalIdAndIsActive(prof.getId(), true);
        for (ScheduleSet ss : sets) {
            if (ss.isValidOn(date)) {
                allowNormal = Boolean.TRUE.equals(ss.getAllowNormalBooking());
                allowMembership = Boolean.TRUE.equals(ss.getAllowMembership());
                allowFixedClass = Boolean.TRUE.equals(ss.getAllowFixedClass());
                if (Boolean.TRUE.equals(allowFixedClass)) {
                    scheduleSetId = ss.getId();
                    fixedClassMonthlyPrice = ss.getFixedClassMonthlyPrice();
                    fixedClassCurrency = ss.getFixedClassCurrency() != null ? ss.getFixedClassCurrency() : "ARS";
                }
                break;
            }
        }
        return AvailableProfessionalDTO.builder()
                .id(prof.getId())
                .fullName(prof.getFullName())
                .bio(prof.getBio())
                .profilePictureUrl(null)
                .allowNormalBooking(allowNormal)
                .allowMembership(allowMembership)
                .allowFixedClass(allowFixedClass)
                .scheduleSetId(scheduleSetId)
                .fixedClassMonthlyPrice(fixedClassMonthlyPrice)
                .fixedClassCurrency(fixedClassCurrency)
                .build();
    }
}
