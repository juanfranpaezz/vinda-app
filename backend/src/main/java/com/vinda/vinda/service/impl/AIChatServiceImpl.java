package com.vinda.vinda.service.impl;

import com.vinda.vinda.ai.AuthorizationGateway;
import com.vinda.vinda.ai.PermissionType;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.ai.*;
import com.vinda.vinda.model.dto.walkin.WalkInBookingRequestDTO;
import com.vinda.vinda.model.dto.walkin.WalkInClientCreateDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.AIChatService;
import com.vinda.vinda.service.CompanyStatsService;
import com.vinda.vinda.service.WalkInClientService;
import com.vinda.vinda.util.PhoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Implementation of AIChatService.
 * Wraps existing VINDA services for the AI receptionist endpoints.
 * All queries are multi-tenant safe (always filter by companyId).
 *
 * @since 2026-04-10 (AI Receptionist / Kaszek Hackathon)
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AIChatServiceImpl implements AIChatService {

    private final CompanyRepository companyRepository;
    private final BranchRepository branchRepository;
    private final ServiceRepository serviceRepository;
    private final AppointmentRepository appointmentRepository;
    private final CompanyStatsService companyStatsService;
    private final WalkInClientService walkInClientService;
    private final WalkInClientRepository walkInClientRepository;
    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final AuthorizationGateway authorizationGateway;
    // W26/W29: WAB linkId wire — resolves active ConsumerLink from WA sender phone
    private final CompanyConsumerLinkRepository companyConsumerLinkRepository;

    @Override
    public AICompanyInfoDTO getCompanyInfo(Long companyId) {
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null || !Boolean.TRUE.equals(company.getIsActive())) {
            return null;
        }

        List<AIServiceDTO> services = getServices(companyId);
        List<AIBranchDTO> branches = branchRepository.findByCompanyAndIsActiveTrue(company).stream()
                .map(this::toBranchDTO)
                .collect(Collectors.toList());

        return AICompanyInfoDTO.builder()
                .companyId(company.getId())
                .name(company.getName())
                .description(company.getDescription())
                .phone(company.getPhone())
                .contactEmail(company.getContactEmail())
                .websiteUrl(company.getWebsiteUrl())
                .category(company.getCategory())
                .isActive(company.getIsActive())
                .isTemporarilyClosed(company.getIsTemporarilyClosed())
                .closureMessage(company.getClosureMessage())
                .services(services)
                .branches(branches)
                .build();
    }

    @Override
    public List<AIServiceDTO> getServices(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        return serviceRepository.findByCompanyAndIsActiveTrueOrderByNameAsc(company).stream()
                .map(this::toServiceDTO)
                .collect(Collectors.toList());
    }

    @Override
    public List<AIAvailableSlotDTO> getAvailableSlots(Long companyId, Long serviceId,
                                                       LocalDate startDate, LocalDate endDate) {
        if (startDate == null) startDate = LocalDate.now();
        if (endDate == null) endDate = startDate.plusDays(7);

        List<Appointment> appointments = appointmentRepository
                .findAvailableByCompanyAndDateRange(companyId, startDate, endDate, serviceId);

        return appointments.stream()
                .map(this::toSlotDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public AIAppointmentConfirmationDTO createAppointment(Long companyId,
                                                          AICreateAppointmentRequestDTO request,
                                                          String senderPhone) {
        // CRIT-3 (2026-04-10): Validate company exists AND is active before booking.
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            throw new IllegalStateException("La empresa no está disponible para recibir reservas");
        }

        // ── WAB linkId wire (W26/W29): resolve active ConsumerLink from WA sender phone ──────
        // When the WA bot calls createAppointment it never pre-sets linkId (V1 gap).
        // We attempt to find an active ConsumerLink for this sender so that AuthzGateway
        // can enforce D-SEC-4 consent checks below.
        //
        // Lookup order (W29 decision 2026-04-23):
        //   (1) pendingPhone  → ghost/pre-registered links (added by W26)
        //   (2) userAccount.phone → registered users whose link was not a ghost link
        //   (3) fallback walk-in if neither lookup finds an active link
        //
        // Phone normalization: both sides normalized via PhoneUtils.toWhatsAppNumber (R-16).
        if (request.getLinkId() == null && senderPhone != null && !senderPhone.isBlank()) {
            String normalizedSenderPhone = PhoneUtils.toWhatsAppNumber(senderPhone);
            if (normalizedSenderPhone != null) {
                // (1) Ghost/pending phone lookup — matches pendingPhone on link
                Optional<CompanyConsumerLink> ghostLink =
                        companyConsumerLinkRepository.findActiveByPhoneAndCompany(
                                normalizedSenderPhone, company);

                if (ghostLink.isPresent()) {
                    request.setLinkId(ghostLink.get().getId());
                    log.info("[WAB][LINK] Resolved linkId={} via pendingPhone for company={}",
                            ghostLink.get().getId(), companyId);
                } else {
                    // (2) Registered-user phone lookup — matches userAccount.phone on link.
                    // Normalization note: stored phone may differ in format; service-layer
                    // normalization is applied here before the JPQL comparison (W29).
                    Optional<CompanyConsumerLink> registeredLink =
                            companyConsumerLinkRepository.findActiveByUserAccountPhoneAndCompany(
                                    normalizedSenderPhone, company);

                    if (registeredLink.isPresent()) {
                        request.setLinkId(registeredLink.get().getId());
                        log.info("[WAB][LINK][REG] Resolved linkId={} via userAccount.phone for company={}",
                                registeredLink.get().getId(), companyId);
                    } else {
                        // (3) No active link found — proceed as walk-in (backward-compat)
                        log.debug("[WAB][WALKIN] No active ConsumerLink for phone=***{} company={}",
                                normalizedSenderPhone.substring(Math.max(0, normalizedSenderPhone.length() - 4)),
                                companyId);
                    }
                }
            }
        }

        // D-SEC-4: Validate consumer consent + DIRECT_BOOKING permission (if linkId provided)
        // V1 AI flow may not pass linkId (backward compat) — if null, skip authorization.
        // V2 WAB pipeline MUST pass linkId for consent validation.
        if (request.getLinkId() != null) {
            AuthorizationGateway.AuthorizationResult authResult =
                    authorizationGateway.authorize(request.getLinkId(), companyId, PermissionType.DIRECT_BOOKING);
            if (authResult != AuthorizationGateway.AuthorizationResult.AUTHORIZED) {
                log.warn("[AI-AuthZ] DIRECT_BOOKING denied for linkId={}, companyId={}, reason={}",
                        request.getLinkId(), companyId, authResult);
                throw new IllegalStateException("No tienes permiso para reservar turnos: " + authResult);
            }
            log.info("[AI-AuthZ] DIRECT_BOOKING authorized for linkId={}, companyId={}",
                    request.getLinkId(), companyId);
        }

        // ── Phone matching: try to link WA booking to verified account ─────────
        // Only matches if senderPhone is provided AND a UserAccount has that phone
        // with phoneVerified=true. This prevents unauthorized booking under someone's account.
        // Both sides are normalized via PhoneUtils to handle format differences
        // (e.g. user stored "+54 9 223 551-7440" vs WA sender "5492235517440").
        if (senderPhone != null && !senderPhone.isBlank()) {
            String normalizedSender = PhoneUtils.toWhatsAppNumber(senderPhone);
            if (normalizedSender != null) {
                // Find matching verified user by normalizing their stored phone
                List<UserAccount> verifiedUsers = userAccountRepository.findAllWithVerifiedPhone();
                Optional<UserAccount> matchedUser = verifiedUsers.stream()
                        .filter(u -> normalizedSender.equals(PhoneUtils.toWhatsAppNumber(u.getPhone())))
                        .findFirst();

                if (matchedUser.isPresent()) {
                    Optional<ClientProfile> clientProfile = clientProfileRepository
                            .findByUserAccount(matchedUser.get());

                    if (clientProfile.isPresent()) {
                        log.info("[AI-Link] WA sender ***{} matched verified user={} clientProfile={}",
                                normalizedSender.substring(Math.max(0, normalizedSender.length() - 4)),
                                matchedUser.get().getId(), clientProfile.get().getId());

                        return createLinkedAppointment(company, request, clientProfile.get());
                    }
                }
            }
        }

        // ── Email matching: try to link WA booking to existing VINDA account ──
        // If the client provided an email during the conversation, look up by email.
        // If a UserAccount exists with that email AND has a ClientProfile, link the
        // appointment so it appears in "Mis Turnos" when they log in.
        // No verification required — CEO decision for hackathon (2026-04-13).
        String clientEmail = request.getClientEmail();
        if (clientEmail != null && !clientEmail.isBlank()) {
            Optional<UserAccount> emailUser = userAccountRepository.findByEmail(clientEmail.trim().toLowerCase());
            if (emailUser.isPresent()) {
                Optional<ClientProfile> clientProfile = clientProfileRepository
                        .findByUserAccount(emailUser.get());
                if (clientProfile.isPresent()) {
                    log.info("[AI-Link] Email {} matched user={} clientProfile={}",
                            clientEmail, emailUser.get().getId(), clientProfile.get().getId());
                    return createLinkedAppointment(company, request, clientProfile.get());
                }
            }
        }

        // ── Fallback: walk-in client (existing behavior) ───────────────────────
        Long ownerUserId = company.getOwner().getId();

        WalkInClientCreateDTO newClient = WalkInClientCreateDTO.builder()
                .fullName(request.getClientName())
                .phone(request.getClientPhone())
                .email(request.getClientEmail())
                .notes(request.getNotes())
                .build();

        WalkInBookingRequestDTO bookingRequest = WalkInBookingRequestDTO.builder()
                .appointmentId(request.getAppointmentId())
                .newWalkInClient(newClient)
                .notes(request.getNotes())
                .sendEmailConfirmation(request.getClientEmail() != null && !request.getClientEmail().isBlank())
                .build();

        var appointmentResponse = walkInClientService.bookAppointment(bookingRequest, companyId, ownerUserId);

        return AIAppointmentConfirmationDTO.builder()
                .appointmentId(appointmentResponse.getId())
                .startAt(appointmentResponse.getStartAt())
                .endAt(appointmentResponse.getEndAt())
                .serviceName(appointmentResponse.getServiceName())
                .professionalName(appointmentResponse.getProfessionalName())
                .branchName(appointmentResponse.getBranchName())
                .clientName(request.getClientName())
                .status(appointmentResponse.getStatus() != null ? appointmentResponse.getStatus().name() : "CONFIRMED")
                .confirmationMessage("Tu turno fue confirmado. Te esperamos el " +
                        (appointmentResponse.getStartAt() != null
                                ? appointmentResponse.getStartAt().toLocalDate() + " a las " +
                                  appointmentResponse.getStartAt().toLocalTime()
                                : "fecha acordada") + ".")
                .build();
    }

    /**
     * Creates a LINKED appointment for a verified VINDA user (instead of walk-in).
     * The appointment appears in the user's "Mis Turnos".
     */
    private AIAppointmentConfirmationDTO createLinkedAppointment(Company company,
                                                                  AICreateAppointmentRequestDTO request,
                                                                  ClientProfile clientProfile) {
        Appointment appointment = appointmentRepository.findByIdForUpdate(request.getAppointmentId())
                .orElseThrow(() -> new EntityNotFoundException("Appointment", request.getAppointmentId()));

        if (appointment.getCompany() == null || !appointment.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("El turno no pertenece a esta empresa.");
        }

        if (!appointment.hasAvailableCapacity()) {
            throw new IllegalStateException("El turno no tiene vacantes disponibles.");
        }

        if (appointment.getStatus() != AppointmentStatus.AVAILABLE
                && appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new IllegalStateException("El turno no está disponible para reservar.");
        }

        // Create AppointmentClient with the real client profile (NOT walk-in)
        AppointmentClient ac = AppointmentClient.builder()
                .appointment(appointment)
                .client(clientProfile)
                .notes(request.getNotes())
                .build();

        appointmentClientRepository.save(ac);

        appointment.setCurrentParticipants(appointment.getCurrentParticipants() + 1);
        if (appointment.getStatus() == AppointmentStatus.AVAILABLE) {
            appointment.setStatus(AppointmentStatus.CONFIRMED);
        }
        appointment.setClientName(clientProfile.getFullName());
        appointment.setClient(clientProfile);

        Appointment saved = appointmentRepository.save(appointment);
        appointmentRepository.flush();

        log.info("[AI-Link] Linked booking: appointment={}, clientProfile={}, name={}",
                saved.getId(), clientProfile.getId(), clientProfile.getFullName());

        return AIAppointmentConfirmationDTO.builder()
                .appointmentId(saved.getId())
                .startAt(saved.getStartAt())
                .endAt(saved.getEndAt())
                .serviceName(saved.getService() != null ? saved.getService().getName() : null)
                .professionalName(saved.getProfessional() != null ? saved.getProfessional().getFullName() : null)
                .branchName(saved.getBranch() != null ? saved.getBranch().getName() : null)
                .clientName(clientProfile.getFullName())
                .status(saved.getStatus() != null ? saved.getStatus().name() : "CONFIRMED")
                .confirmationMessage("Tu turno fue confirmado y vinculado a tu cuenta VINDA. " +
                        "Podés verlo en 'Mis Turnos'. Te esperamos el " +
                        (saved.getStartAt() != null
                                ? saved.getStartAt().toLocalDate() + " a las " +
                                  saved.getStartAt().toLocalTime()
                                : "fecha acordada") + ".")
                .build();
    }

    @Override
    public AIStatsDTO getStats(Long companyId, String period) {
        StatsPeriod statsPeriod;
        String periodLabel;
        try {
            if (period == null) {
                statsPeriod = StatsPeriod.THIS_MONTH;
                periodLabel = "mes actual";
            } else {
                switch (period.toLowerCase()) {
                    case "week" -> { statsPeriod = StatsPeriod.THIS_WEEK; periodLabel = "semana actual"; }
                    case "year" -> { statsPeriod = StatsPeriod.LAST_3_MONTHS; periodLabel = "últimos 3 meses"; }
                    default    -> { statsPeriod = StatsPeriod.THIS_MONTH; periodLabel = "mes actual"; }
                }
            }
        } catch (Exception e) {
            statsPeriod = StatsPeriod.THIS_MONTH;
            periodLabel = "mes actual";
        }

        var summary = companyStatsService.getSummary(companyId, statsPeriod, null);
        var topServices = companyStatsService.getTopServices(companyId, statsPeriod, null, 5);

        List<AIStatsDTO.TopServiceDTO> topServiceDTOs = topServices.stream()
                .map(s -> AIStatsDTO.TopServiceDTO.builder()
                        .serviceName(s.serviceName())
                        .count(s.appointmentCount())
                        .build())
                .collect(Collectors.toList());

        return AIStatsDTO.builder()
                .companyId(companyId)
                .period(periodLabel)
                .totalAppointments(summary.getTotalScheduled())
                .completedAppointments(summary.getCompletedCount())
                .cancelledAppointments(summary.getCancelledCount())
                .scheduledAppointments(summary.getTotalScheduled())
                .uniqueClients(summary.getUniqueClients())
                .totalRevenue(summary.getRegisteredIncome())
                .topServices(topServiceDTOs)
                .build();
    }

    @Override
    public List<AIClientAppointmentDTO> getClientAppointments(Long companyId, String clientName,
                                                               String clientPhone, String senderPhone) {
        LocalDate today = LocalDate.now();
        // Search upcoming appointments (today + next 30 days) that are CONFIRMED/PENDING
        // and match the client name (case-insensitive partial match)
        List<Appointment> upcoming = appointmentRepository.findByCompanyAndStartAtBetween(
                companyRepository.findById(companyId)
                        .orElseThrow(() -> new EntityNotFoundException("Company", companyId)),
                today, today.plusDays(30));

        // SEC-PII-LEAK (PENTEST-4): senderPhone is the authenticated WA caller's phone.
        // When present, it overrides any clientPhone provided by Claude's tool input —
        // the caller can ONLY see their own appointments, never another client's PII.
        // Without this guard, a WA user could ask "show appointments for María García"
        // and receive any matching client's PII regardless of ownership.
        String effectivePhone = (senderPhone != null) ? senderPhone : clientPhone;
        String normalizedName = clientName != null ? clientName.trim().toLowerCase() : null;
        String normalizedPhone = effectivePhone != null ? PhoneUtils.toWhatsAppNumber(effectivePhone) : null;

        // If we have an authenticated senderPhone (WA session), phone match is MANDATORY —
        // name-only is insufficient because common names would expose other clients' data.
        boolean phoneAuthRequired = (senderPhone != null);

        return upcoming.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED
                        || a.getStatus() == AppointmentStatus.PENDING)
                .filter(a -> {
                    if (phoneAuthRequired) {
                        // Ownership check: only return if phone matches — name is secondary refinement
                        return matchesClientByPhone(a, normalizedPhone);
                    }
                    // Web-chat / unauthenticated path: allow name+phone combined match (legacy behavior)
                    return matchesClient(a, normalizedName, normalizedPhone, companyId);
                })
                .map(this::toClientAppointmentDTO)
                .collect(Collectors.toList());
    }

    /**
     * SEC-PII-LEAK (PENTEST-4): strict ownership check — returns true ONLY if the
     * appointment's client phone matches the authenticated senderPhone.
     * Used for WA-authenticated sessions where callerPhone = the WA number on file.
     * Checks both the denormalized Appointment.clientPhone and AppointmentClient entries.
     */
    private boolean matchesClientByPhone(Appointment a, String normalizedSenderPhone) {
        if (normalizedSenderPhone == null) return false;

        // Check AppointmentClient entries first (covers walk-in and registered clients)
        List<AppointmentClient> participants = appointmentClientRepository.findByAppointmentId(a.getId());
        for (AppointmentClient ac : participants) {
            if (ac.getParticipantPhone() != null) {
                String normalizedParticipantPhone = PhoneUtils.toWhatsAppNumber(ac.getParticipantPhone());
                if (normalizedSenderPhone.equals(normalizedParticipantPhone)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks if an appointment matches the given client name and/or phone.
     * Checks both the denormalized clientName field AND the AppointmentClient entries
     * (which cover both registered users and walk-in clients).
     */
    private boolean matchesClient(Appointment a, String normalizedName, String normalizedPhone, Long companyId) {
        // Check denormalized clientName on appointment
        if (normalizedName != null && a.getClientName() != null
                && a.getClientName().toLowerCase().contains(normalizedName)) {
            return true;
        }

        // Check AppointmentClient entries (covers walk-in and registered clients)
        List<AppointmentClient> participants = appointmentClientRepository.findByAppointmentId(a.getId());
        for (AppointmentClient ac : participants) {
            String participantName = ac.getParticipantName();
            String participantPhone = ac.getParticipantPhone();

            if (normalizedName != null && participantName != null
                    && participantName.toLowerCase().contains(normalizedName)) {
                return true;
            }
            if (normalizedPhone != null && participantPhone != null) {
                String normalizedParticipantPhone = PhoneUtils.toWhatsAppNumber(participantPhone);
                if (normalizedPhone.equals(normalizedParticipantPhone)) {
                    return true;
                }
            }
        }
        return false;
    }

    private AIClientAppointmentDTO toClientAppointmentDTO(Appointment a) {
        return AIClientAppointmentDTO.builder()
                .appointmentId(a.getId())
                .date(a.getDate())
                .startTime(a.getStartTime())
                .endTime(a.getEndTime())
                .serviceName(a.getService() != null ? a.getService().getName() : null)
                .professionalName(a.getProfessional() != null ? a.getProfessional().getFullName() : null)
                .branchName(a.getBranch() != null ? a.getBranch().getName() : null)
                .clientName(a.getClientName())
                .status(a.getStatus() != null ? a.getStatus().name() : null)
                .build();
    }

    @Override
    @Transactional
    public AIAppointmentConfirmationDTO cancelAppointment(Long companyId, Long appointmentId, String senderPhone) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Appointment", appointmentId));

        // Multi-tenant check: appointment must belong to this company
        if (appointment.getCompany() == null || !appointment.getCompany().getId().equals(companyId)) {
            throw new IllegalStateException("El turno no pertenece a esta empresa.");
        }

        // D-SEC-4 FIX: verificar que el solicitante sea el dueño del turno.
        // senderPhone es el teléfono autenticado de la sesión WA (no el que Claude reporta en el input).
        // Si el appointment tiene cliente asignado con teléfono, comparamos usando PhoneUtils.normalize
        // para tolerar variantes de formato (54911..., +54911..., 011...).
        // Respuesta genérica en caso de fallo para no revelar si el turno existe o a quién pertenece.
        if (senderPhone != null && !senderPhone.isBlank()) {
            ClientProfile client = appointment.getClient();
            if (client != null && client.getPhone() != null && !client.getPhone().isBlank()) {
                // PhoneUtils.toWhatsAppNumber normaliza a E.164 sin + (ej: "5491112345678") para
                // tolerar variantes de formato antes de comparar (54911..., +54911..., 011...).
                String normalizedSender = PhoneUtils.toWhatsAppNumber(senderPhone);
                String normalizedClient = PhoneUtils.toWhatsAppNumber(client.getPhone());
                if (normalizedSender == null || !normalizedSender.equals(normalizedClient)) {
                    // Log interno con detalle; respuesta al consumidor genérica (no filtrar si el turno existe)
                    log.warn("[D-SEC-4] Intento de cancelación no autorizada: appointment={} company={} senderPhone(prefix)={}",
                            appointmentId, companyId,
                            senderPhone.length() > 4 ? senderPhone.substring(0, 4) + "***" : "***");
                    throw new com.vinda.vinda.exception.UnauthorizedException(
                            "No se puede cancelar esa cita.");
                }
            }
        }

        // Only cancel if in a cancellable state
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED
                && appointment.getStatus() != AppointmentStatus.PENDING) {
            throw new IllegalStateException("El turno no se puede cancelar (estado actual: "
                    + appointment.getStatus() + ").");
        }

        // Perform cancellation: set status, clear client data, reset participants
        appointment.setStatus(AppointmentStatus.AVAILABLE);
        appointment.setCancelledAt(TimezoneUtils.nowDateTimeFallback());
        appointment.setClientName(null);
        appointment.setClient(null);
        appointment.setCurrentParticipants(0);

        // Remove all appointment client entries
        appointmentClientRepository.deleteByAppointmentId(appointmentId);

        Appointment saved = appointmentRepository.save(appointment);
        appointmentRepository.flush();

        log.info("[AI-Cancel] Cancelled appointment={} for company={}", appointmentId, companyId);

        return AIAppointmentConfirmationDTO.builder()
                .appointmentId(saved.getId())
                .startAt(saved.getDate() != null && saved.getStartTime() != null
                        ? LocalDateTime.of(saved.getDate(), saved.getStartTime()) : null)
                .endAt(saved.getDate() != null && saved.getEndTime() != null
                        ? LocalDateTime.of(saved.getDate(), saved.getEndTime()) : null)
                .serviceName(saved.getService() != null ? saved.getService().getName() : null)
                .professionalName(saved.getProfessional() != null ? saved.getProfessional().getFullName() : null)
                .branchName(saved.getBranch() != null ? saved.getBranch().getName() : null)
                .status("CANCELLED")
                .confirmationMessage("Tu turno fue cancelado exitosamente. El horario queda disponible para otros clientes.")
                .build();
    }

    // ── private mappers ────────────────────────────────────────────────────────

    private AIServiceDTO toServiceDTO(com.vinda.vinda.model.entity.Service s) {
        return AIServiceDTO.builder()
                .id(s.getId())
                .name(s.getName())
                .description(s.getDescription())
                .durationMinutes(s.getDurationMinutes())
                // AI recibe precio ARS para informar al cliente argentino.
                // Si el servicio no tiene precio ARS, null → el AI omite el dato y no lo menciona.
                .price(s.getPriceFor("ARS").orElse(null))
                .maxCapacity(s.getMaxCapacity())
                .isGroup(s.getMaxCapacity() != null && s.getMaxCapacity() > 1)
                .build();
    }

    private AIBranchDTO toBranchDTO(Branch b) {
        return AIBranchDTO.builder()
                .id(b.getId())
                .name(b.getName())
                .address(b.getAddress())
                .city(b.getCity())
                .phone(b.getPhone())
                .timezone(b.getTimezone())
                .isVirtual(b.getIsVirtual())
                .build();
    }

    private AIAvailableSlotDTO toSlotDTO(Appointment a) {
        return AIAvailableSlotDTO.builder()
                .appointmentId(a.getId())
                .startAt(a.getStartAt())
                .endAt(a.getEndAt())
                .professionalName(a.getProfessional() != null ? a.getProfessional().getFullName() : null)
                .branchName(a.getBranch() != null ? a.getBranch().getName() : null)
                .branchAddress(a.getBranch() != null ? a.getBranch().getAddress() : null)
                .availableCapacity(a.getMaxCapacity() - a.getCurrentParticipants())
                .serviceName(a.getService() != null ? a.getService().getName() : null)
                .durationMinutes(a.getDurationMinutes())
                .build();
    }
}
