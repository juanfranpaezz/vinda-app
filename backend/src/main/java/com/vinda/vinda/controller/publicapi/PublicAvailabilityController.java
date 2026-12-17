package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.schedule.AvailableSlotsResponseDTO;
import com.vinda.vinda.model.dto.availability.AvailabilitySlotDTO;
import com.vinda.vinda.model.dto.availability.AvailableAppointmentDTO;
import com.vinda.vinda.model.dto.availability.BookPublicSlotDTO;
import com.vinda.vinda.model.dto.availability.SearchResultCardDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.ClientProfileResolver;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import com.vinda.vinda.exception.EntityNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Controlador público para obtener disponibilidad de profesionales y reservar turnos.
 * No requiere autenticación para ver disponibilidad.
 * Requiere autenticación para reservar.
 * 
 * @author VINDA Team
 * @since V1.0 (availability) + V1.1 (booking, 2026-01-18)
 */
@Slf4j
@RestController
@RequestMapping("/api/professionals")
@RequiredArgsConstructor
@Tag(name = "Public Availability", description = "API pública para consultar disponibilidad y reservar turnos")
public class PublicAvailabilityController {

    private final AvailabilityService availabilityService;
    private final ProfessionalProfileService professionalProfileService;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final CompanyRepository companyRepository;
    private final BranchRepository branchRepository;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentService appointmentService;
    private final ClientProfileResolver clientProfileResolver;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;
    private final StrikePolicyRepository strikePolicyRepository;
    private final FamilyMemberService familyMemberService;

    /**
     * Obtiene tarjetas iniciales para "Nuevo Turno" (empresas, profesionales, sucursales).
     * Devuelve una mezcla de las primeras 20 entidades activas.
     * Endpoint público, no requiere autenticación.
     * 
     * @param limit Cantidad total de tarjetas a devolver (default: 20, max: 50)
     * @return Lista mezclada de empresas, profesionales y sucursales
     */
    @GetMapping("/search/initial-cards")
    @Operation(summary = "Obtener tarjetas iniciales para búsqueda",
               description = "Devuelve empresas, profesionales y sucursales activas. "
                           + "Los profesionales INDEPENDENT (único owner, 1 sucursal, 1 sala) llevan "
                           + "presentationMode=INDEPENDENT y sus compañías/sucursales se omiten para evitar duplicados.")
    public ResponseEntity<List<SearchResultCardDTO>> getInitialSearchCards(
            @RequestParam(required = false, defaultValue = "20") Integer limit) {
        log.info("Getting {} initial search cards", limit);

        if (limit > 50) limit = 50;
        int perType = limit / 3;

        List<SearchResultCardDTO> cards = new java.util.ArrayList<>();

        // Conjunto de companyIds que pertenecen a profesionales INDEPENDENT o clínicas CLINIC.
        // Los INDEPENDENT eliminan su COMPANY y sus BRANCH de la lista.
        // Los CLINIC eliminan solo su COMPANY (el BRANCH queda como tarjeta canónica de la clínica).
        java.util.Set<Long> independentCompanyIds = new java.util.HashSet<>();
        java.util.Set<Long> clinicCompanyIds      = new java.util.HashSet<>();

        // ── 1. Profesionales activos ──────────────────────────────────────────
        try {
            List<ProfessionalProfile> professionals = professionalProfileRepository
                    .findAllWithActiveAccount(PageRequest.of(0, perType));

            for (ProfessionalProfile prof : professionals) {
                try {
                    SearchResultCardDTO.SearchResultCardDTOBuilder builder = SearchResultCardDTO.builder()
                            .type("PROFESSIONAL")
                            .id(prof.getId())
                            .name(prof.getFullName())
                            .description(prof.getBio() != null && !prof.getBio().isEmpty()
                                    ? prof.getBio() : "Profesional de la salud");

                    // Detectar modo INDEPENDENT (prioridad) o CLINIC_PROFESSIONAL
                    IndependentCardInfo indInfo = detectIndependentForCard(prof);
                    if (indInfo != null) {
                        builder.presentationMode("INDEPENDENT")
                               .companyId(indInfo.companyId())
                               .companyName(indInfo.companyName())
                               .branchId(indInfo.branchId())
                               .roomId(indInfo.roomId())
                               .branchAddress(indInfo.branchAddress())
                               .category(indInfo.category());
                        independentCompanyIds.add(indInfo.companyId());
                    } else {
                        ClinicProfessionalCardInfo clinicInfo = detectClinicProfessionalForCard(prof);
                        if (clinicInfo != null) {
                            builder.presentationMode("CLINIC_PROFESSIONAL")
                                   .companyId(clinicInfo.companyId())
                                   .companyName(clinicInfo.companyName())
                                   .branchId(clinicInfo.branchId())
                                   .branchAddress(clinicInfo.branchAddress())
                                   .category(clinicInfo.category());
                            clinicCompanyIds.add(clinicInfo.companyId());
                    } else {
                        ItinerantCardInfo itinerantInfo = detectItinerantForCard(prof);
                        if (itinerantInfo != null) {
                            builder.presentationMode("ITINERANT");
                        } else {
                            builder.presentationMode("DEFAULT");
                        }
                    }
                    }

                    cards.add(builder.build());
                } catch (Exception e) {
                    log.warn("Error processing professional {}: {}", prof.getId(), e.getMessage());
                }
            }
            log.info("Found {} active professionals ({} INDEPENDENT, {} CLINIC)", professionals.size(),
                    independentCompanyIds.size(), clinicCompanyIds.size());
        } catch (Exception e) {
            log.error("Error loading professionals: {}", e.getMessage(), e);
        }

        // companyIds a suprimir de COMPANY cards = INDEPENDENT + CLINIC
        java.util.Set<Long> suppressCompanyIds = new java.util.HashSet<>();
        suppressCompanyIds.addAll(independentCompanyIds);
        suppressCompanyIds.addAll(clinicCompanyIds);

        // ── 2. Empresas activas (omitir INDEPENDENT y CLINIC → tienen tarjeta propia) ──
        try {
            List<Company> companies = companyRepository.findByIsActiveTrue().stream()
                    .filter(c -> !suppressCompanyIds.contains(c.getId()))
                    .filter(c -> Boolean.TRUE.equals(c.getVisibleInPublicSearch()))
                    .filter(c -> c.getName() != null && c.getName().trim().length() >= 3)
                    .limit(perType)
                    .toList();

            for (Company company : companies) {
                // Issue CEO 2026-05-29: salas virtuales (isVirtual=true) son habitaciones internas
                // del modelo Laura, no sucursales de negocio. Excluirlas del conteo evita inflar el
                // badge FRANCHISE en empresas que tienen 1 sede presencial + N salas virtuales.
                List<Branch> companyBranches = branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(company);
                boolean isFranchise = companyBranches.size() >= 2;
                cards.add(SearchResultCardDTO.builder()
                        .type("COMPANY")
                        .id(company.getId())
                        .name(company.getName())
                        .description(company.getLegalName() != null ? company.getLegalName() : "Empresa")
                        .category(company.getCategory())
                        .presentationMode(isFranchise ? "FRANCHISE" : "DEFAULT")
                        .build());
            }
            log.info("Found {} active companies (after filtering)", companies.size());
        } catch (Exception e) {
            log.error("Error loading companies: {}", e.getMessage(), e);
        }

        // ── 3. Sucursales activas ─────────────────────────────────────────────
        // Las de INDEPENDENT se omiten (están representadas por el profesional).
        // Las de CLINIC se incluyen con presentationMode=CLINIC como tarjeta canónica.
        try {
            List<Branch> branches = branchRepository.findByIsActiveTrue().stream()
                    // Issue CEO 2026-05-29 (CEO literal: "que no aparezcan en https://vinda.app/search"):
                    // las salas virtuales (Branch.isVirtual=true) son habitaciones internas del modelo
                    // Laura — Zoom/Meet rooms internas — no sedes de negocio. Aparecían como cards BRANCH
                    // (ej: "Sala Fran", "Sala Juan") en /search. Filtrar acá es el fix CEO-facing crítico
                    // de este endpoint (alimenta UnifiedSearchPage vía publicAvailabilityAPI.js).
                    .filter(b -> !Boolean.TRUE.equals(b.getIsVirtual()))
                    .filter(b -> {
                        try {
                            return b.getCompany() != null
                                    && b.getCompany().getIsActive()
                                    && Boolean.TRUE.equals(b.getCompany().getVisibleInPublicSearch())
                                    && !independentCompanyIds.contains(b.getCompany().getId());
                        } catch (Exception e) { return false; }
                    })
                    .limit(perType)
                    .toList();

            for (Branch branch : branches) {
                try {
                    Long companyId = branch.getCompany().getId();
                    String branchMode;
                    String branchDescription;
                    if (clinicCompanyIds.contains(companyId)) {
                        branchMode = "CLINIC";
                        branchDescription = "Clínica · " + branch.getCompany().getName();
                    } else {
                        // Contar sucursales PRESENCIALES de la empresa para detectar FRANCHISE_BRANCH.
                        // Issue CEO 2026-05-29: si una empresa tiene 1 sede presencial + 2 salas virtuales,
                        // NO es franquicia (las virtuales son habitaciones internas, no sedes).
                        int branchCount = branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(branch.getCompany()).size();
                        if (branchCount >= 2) {
                            branchMode = "FRANCHISE_BRANCH";
                            branchDescription = "Sede · " + branch.getCompany().getName();
                        } else {
                            branchMode = "DEFAULT";
                            branchDescription = "Sucursal de " + branch.getCompany().getName();
                        }
                    }
                    cards.add(SearchResultCardDTO.builder()
                            .type("BRANCH")
                            .id(branch.getId())
                            .name(branch.getName())
                            .address(branch.getAddress())
                            .description(branchDescription)
                            .companyName(branch.getCompany().getName())
                            .companyId(companyId)
                            .category(branch.getCompany().getCategory())
                            .presentationMode(branchMode)
                            .build());
                } catch (Exception e) {
                    log.warn("Error processing branch {}: {}", branch.getId(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("Error loading branches: {}", e.getMessage(), e);
        }

        java.util.Collections.shuffle(cards);
        List<SearchResultCardDTO> result = cards.stream().limit(limit).toList();

        log.info("Returning {} initial cards ({} companies, {} professionals, {} branches)",
                result.size(),
                result.stream().filter(c -> "COMPANY".equals(c.getType())).count(),
                result.stream().filter(c -> "PROFESSIONAL".equals(c.getType())).count(),
                result.stream().filter(c -> "BRANCH".equals(c.getType())).count());

        return ResponseEntity.ok(result);
    }

    /** Datos para detección INDEPENDENT en tarjetas iniciales. */
    private record IndependentCardInfo(Long companyId, String companyName,
                                       Long branchId, Long roomId, String branchAddress,
                                       String category) {}

    /** Datos para detección CLINIC_PROFESSIONAL en tarjetas iniciales. */
    private record ClinicProfessionalCardInfo(Long companyId, String companyName,
                                              Long branchId, String branchAddress,
                                              String category) {}

    /** Marker para detección ITINERANT en tarjetas iniciales (2+ empresas). */
    private record ItinerantCardInfo(int locationCount, String companyNames) {}

    /**
     * Detecta si un profesional es CLINIC_PROFESSIONAL: 1 empresa, 1 sucursal, 2+ profesionales.
     * No requiere que sea owner ni restricción de salas.
     */
    private ClinicProfessionalCardInfo detectClinicProfessionalForCard(ProfessionalProfile prof) {
        try {
            var companyAssignments =
                    professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
            if (companyAssignments.size() != 1) return null;

            Company company = companyAssignments.get(0).getCompany();

            List<Branch> branches = branchRepository.findByCompanyAndIsActiveTrue(company);
            if (branches.size() != 1) return null;
            Branch branch = branches.get(0);

            int profCount = professionalCompanyAssignmentRepository
                    .countByCompanyIdAndIsActive(company.getId(), true);
            if (profCount < 2) return null;

            return new ClinicProfessionalCardInfo(
                    company.getId(), company.getName(),
                    branch.getId(),
                    branch.getAddress() != null ? branch.getAddress() : "",
                    company.getCategory());
        } catch (Exception e) {
            log.warn("Error detecting CLINIC_PROFESSIONAL card for professional {}: {}", prof.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * Detecta si un profesional es ITINERANT: trabaja en 2+ empresas activas.
     * Prioridad menor que INDEPENDENT y CLINIC_PROFESSIONAL.
     */
    private ItinerantCardInfo detectItinerantForCard(ProfessionalProfile prof) {
        try {
            var assignments =
                    professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
            if (assignments.size() < 2) return null;
            String names = assignments.stream()
                    .map(a -> a.getCompany().getName())
                    .collect(java.util.stream.Collectors.joining(", "));
            return new ItinerantCardInfo(assignments.size(), names);
        } catch (Exception e) {
            log.warn("Error detecting ITINERANT card for professional {}: {}", prof.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * Detecta si un profesional es INDEPENDENT y devuelve los datos necesarios para la tarjeta.
     * Misma lógica que UnifiedSearchServiceImpl.detectIndependent(), replicada aquí para no
     * acoplar el controlador con el servicio de búsqueda.
     *
     * Condiciones:  1 empresa activa, profesional = owner, 1 sucursal activa,
     *               1 profesional en la empresa, 1 sala activa asignada.
     *
     * @return datos para la tarjeta INDEPENDENT, o null si no aplica.
     */
    private IndependentCardInfo detectIndependentForCard(ProfessionalProfile prof) {
        try {
            var companyAssignments =
                    professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
            if (companyAssignments.size() != 1) return null;

            Company company = companyAssignments.get(0).getCompany();

            if (prof.getUserAccount() == null || company.getOwner() == null ||
                    !prof.getUserAccount().getId().equals(company.getOwner().getId())) return null;

            List<Branch> branches = branchRepository.findByCompanyAndIsActiveTrue(company);
            if (branches.size() != 1) return null;
            Branch branch = branches.get(0);

            int profCount = professionalCompanyAssignmentRepository
                    .countByCompanyIdAndIsActive(company.getId(), true);
            if (profCount != 1) return null;

            var roomAssignments =
                    professionalRoomAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
            if (roomAssignments.size() != 1) return null;

            Room room = roomAssignments.get(0).getRoom();

            return new IndependentCardInfo(
                    company.getId(), company.getName(),
                    branch.getId(), room.getId(),
                    branch.getAddress() != null ? branch.getAddress() : "",
                    company.getCategory());
        } catch (Exception e) {
            log.warn("Error detecting INDEPENDENT card for professional {}: {}", prof.getId(), e.getMessage());
            return null;
        }
    }

    // NOTE (FIX H-3, 2026-03-31): Dead-code block removed. The original getInitialSearchCards_REAL()
    // used professionalProfileRepository.findAll() without any tenant or activity filter, violating
    // the multi-tenant principle (R-04) and leaking professionals across all tenants.
    // The active method above already uses findAllWithActiveAccount(PageRequest) which is correctly scoped.

    /**
     * Obtiene los horarios disponibles de un profesional específico.
     * Endpoint público, no requiere autenticación.
     */
    @GetMapping("/{professionalId}/availability/slots")
    public ResponseEntity<AvailableSlotsResponseDTO> getAvailableSlots(
            @PathVariable Long professionalId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false, defaultValue = "45") Integer slotMinutes) {
        log.info("Getting available slots for professional {} on date {}", professionalId, date);
        
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);

        java.util.List<com.vinda.vinda.model.dto.schedule.AvailableSlotDTO> slots =
                availabilityService.getAvailableSlots(professional, date, slotMinutes);

        // Multi-TZ V1.0: include professional's timezone so the frontend can render dual
        // when the browser TZ differs. ProfessionalProfile.timezone is the canonical source
        // for "where this professional works"; for INDEPENDENT pros it matches Branch.timezone.
        // Fallback: TimezoneUtils.FALLBACK_ZONE id when null/blank to keep client behavior consistent.
        String tz = (professional.getTimezone() != null && !professional.getTimezone().isBlank())
                ? professional.getTimezone()
                : com.vinda.vinda.utils.TimezoneUtils.FALLBACK_ZONE.getId();

        AvailableSlotsResponseDTO response = AvailableSlotsResponseDTO.builder()
                .date(date)
                .slots(slots)
                .slotMinutes(slotMinutes)
                .timezone(tz)
                .build();
        
        return ResponseEntity.ok(response);
    }

    /**
     * Obtiene appointments AVAILABLE (creados y disponibles para reservar) de un profesional.
     * Endpoint público, no requiere autenticación.
     * 
     * ✅ V20: CORREGIDO para incluir turnos CONFIRMED con capacidad disponible (turnos grupales).
     * 
     * @param professionalId ID del profesional
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @param branchId (Opcional) Filtrar por sucursal
     * @return Lista de appointments disponibles con detalles de ubicación
     */
    @GetMapping("/{professionalId}/appointments/available")
    @Operation(summary = "Obtener appointments disponibles del profesional",
               description = "Lista los appointments en estado AVAILABLE (ya creados) para reservar en un rango de fechas")
    public ResponseEntity<List<AvailableAppointmentDTO>> getAvailableAppointments(
            @PathVariable Long professionalId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long branchId) {
        log.info("Getting available appointments for professional {} from {} to {} in branch {}", 
                professionalId, startDate, endDate, branchId);

        ProfessionalProfile professional = professionalProfileService.findById(professionalId);

        // ✅ FIX V20: Usar queries que incluyen CONFIRMED con capacidad
        List<Appointment> availableAppointments;
        if (branchId != null) {
            availableAppointments = appointmentRepository.findAvailableByProfessionalBranchAndDateRange(
                    professionalId, branchId, startDate, endDate);
        } else {
            availableAppointments = appointmentRepository.findAvailableByProfessionalAndDateRange(
                    professionalId, startDate, endDate);
        }

        // Cache de políticas de strikes por companyId para evitar queries repetidas
        java.util.Map<Long, java.util.Optional<StrikePolicy>> policyCache = new java.util.HashMap<>();

        List<AvailableAppointmentDTO> slots = availableAppointments.stream()
                .map(apt -> {
                    // Obtener configuración de emergencia de la empresa (con caché)
                    Boolean allowEmergency = null;
                    java.math.BigDecimal emergencySurcharge = null;
                    Boolean emergencyAutoApprove = null;
                    Integer minHoursBeforeCancel = null;

                    com.vinda.vinda.model.entity.Company aptCompany = apt.getCompany();
                    if (aptCompany != null) {
                        allowEmergency = aptCompany.getAllowEmergencyBooking();
                        emergencySurcharge = aptCompany.getEmergencySurcharge();
                        emergencyAutoApprove = aptCompany.getEmergencyAutoApprove();

                        // Cargar minHoursBeforeCancel desde StrikePolicy (con caché)
                        java.util.Optional<StrikePolicy> policyOpt = policyCache.computeIfAbsent(
                                aptCompany.getId(),
                                id -> strikePolicyRepository.findByCompany(aptCompany)
                        );
                        minHoursBeforeCancel = policyOpt.map(StrikePolicy::getMinHoursBeforeCancel).orElse(null);
                    }

                    return AvailableAppointmentDTO.builder()
                            .appointmentId(apt.getId())
                            .professionalId(apt.getProfessional().getId())
                            .professionalName(apt.getProfessional().getFullName())
                            .branchId(apt.getBranch().getId())
                            .branchName(apt.getBranch().getName())
                            .branchAddress(apt.getBranch().getAddress())
                            // Multi-TZ V1.0: emit Branch.timezone so frontend renders dual when
                            // client browser TZ differs (Laura's USA/EU patients see "15:00 BA = 13:00 NY").
                            .branchTimezone(apt.getBranch().getTimezone())
                            .roomId(apt.getRoom().getId())
                            .roomName(apt.getRoom().getName())
                            .startAt(apt.getStartAt())
                            .endAt(apt.getEndAt())
                            .availableCapacity(apt.getMaxCapacity() - apt.getCurrentParticipants())
                            .maxCapacity(apt.getMaxCapacity())
                            .modality(apt.getModality().name())
                            .durationMinutes(apt.getDurationMinutes())
                            .serviceId(apt.getService() != null ? apt.getService().getId() : null)
                            .serviceName(apt.getService() != null ? apt.getService().getName() : null)
                            // Configuración de emergencia
                            .allowEmergencyBooking(allowEmergency)
                            .emergencySurcharge(emergencySurcharge)
                            .emergencyAutoApprove(emergencyAutoApprove)
                            .minHoursBeforeCancel(minHoursBeforeCancel)
                            .build();
                })
                .collect(Collectors.toList());

        log.info("Found {} available appointments for professional {}", slots.size(), professionalId);
        return ResponseEntity.ok(slots);
    }

    /**
     * Reserva un appointment disponible.
     * Requiere autenticación (CLIENT o PROFESSIONAL reservando para sí mismo).
     * 
     * @param dto Datos de la reserva (appointmentId)
     * @return Appointment reservado
     */
    @PostMapping("/appointments/book")
    @Operation(summary = "Reservar un appointment disponible",
               description = "El cliente autenticado reserva un appointment AVAILABLE (cambia a CONFIRMED). "
                           + "Si se envía bookedForFamilyMemberId, la reserva es para ese familiar dependiente.")
    public ResponseEntity<AppointmentResponseDTO> bookAppointment(
            @Valid @RequestBody BookPublicSlotDTO dto,
            org.springframework.security.core.Authentication authentication) {
        log.info("Booking appointment {} (bookedForFamilyMemberId={})",
                dto.getAppointmentId(), dto.getBookedForFamilyMemberId());

        // Obtener ClientProfile del usuario autenticado
        ClientProfile client = getCurrentClient();

        // Resolver UserAccount actual para registrar quién hizo la reserva
        UserAccount bookedByUser = null;
        FamilyMember bookedForFamilyMember = null;

        if (dto.getBookedForFamilyMemberId() != null) {
            // Reserva para un familiar: validar que el usuario sea tutor
            Long userId = securityUtils.getCurrentUserId();
            bookedByUser = userAccountService.findById(userId);
            bookedForFamilyMember = familyMemberService.findById(dto.getBookedForFamilyMemberId());

            if (!familyMemberService.isDependent(bookedByUser, bookedForFamilyMember)) {
                return ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN).build();
            }
        }

        AppointmentResponseDTO response = appointmentService.joinAppointment(
                dto.getAppointmentId(),
                client,
                bookedByUser,
                bookedForFamilyMember
        );

        log.info("Appointment {} booked by client {}, for family member {}",
                dto.getAppointmentId(), client.getId(), dto.getBookedForFamilyMemberId());

        // FIX PENTEST-OFF-04 (Agent C2 2026-05-22): endpoint público CLIENT-facing — null-out
        // prefilledWhatsAppUrl (URL prefab que codifica teléfono del cliente, solo owner/supervisor).
        return ResponseEntity.ok(response.stripPrivilegedFieldsForClient());
    }

    /**
     * Obtiene el ClientProfile del usuario autenticado.
     * Crea uno si el usuario es profesional y no tiene ClientProfile.
     */
    private ClientProfile getCurrentClient() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new EntityNotFoundException(
                    "No authenticated user found");
        }
        
        com.vinda.vinda.model.entity.UserAccount userAccount = userAccountService.findById(userId);
        return clientProfileResolver.resolveClientProfile(userAccount);
    }
}

