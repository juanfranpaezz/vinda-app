package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.owner.OwnerClientDetailDTO;
import com.vinda.vinda.model.dto.owner.OwnerClientListItemDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientCreditPackage;
import com.vinda.vinda.model.entity.ClientMembership;
import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.MembershipStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.model.dto.owner.OwnerClientNotesSummaryDTO;
import com.vinda.vinda.repository.ClientBlockRepository;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.repository.ClientMembershipRepository;
import com.vinda.vinda.repository.ClientStrikeRepository;
import com.vinda.vinda.service.ClientNoteService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Owner: lista y detalle de clientes que han reservado en la empresa.
 *
 * GET /api/owner/companies/{companyId}/clients           — list (MIS-002 step 1)
 * GET /api/owner/companies/{companyId}/clients/{clientId}/detail — detail (MIS-002 step 2)
 */
@RestController
@RequestMapping("/api/owner/companies/{companyId}/clients")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class OwnerClientsController {

    private final AppointmentRepository appointmentRepository;
    private final ClientMembershipRepository clientMembershipRepository;
    private final ClientCreditPackageRepository clientCreditPackageRepository;
    private final ClientStrikeRepository clientStrikeRepository;
    private final ClientBlockRepository clientBlockRepository;
    private final ClientNoteService clientNoteService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    // WAVE-B4 fix CAT09-P-008 (audit 2026-04-25): defensive cap on the unbounded list response.
    // Full Pageable contract migration deferred (would break existing frontend consumers; out of scope).
    // Cap of 1000 covers >99% of expected SMB clinic sizes; rows beyond cap are dropped server-side
    // with a WARN log so we know to schedule the contract migration.
    private static final int MAX_OWNER_CLIENT_LIST = 1000;

    /**
     * Returns a list of unique clients who have booked at least one appointment
     * at this company, with basic CRM stats (total appointments, last visit date).
     * WAVE-B4 fix CAT09-P-008: capped at MAX_OWNER_CLIENT_LIST to prevent OOM on large tenants.
     */
    @GetMapping
    public ResponseEntity<List<OwnerClientListItemDTO>> getClients(
            @PathVariable Long companyId) {

        resolveAndValidate(companyId);

        List<Object[]> rows = appointmentRepository.findClientSummariesByCompanyPaged(
                companyId,
                PageRequest.of(0, MAX_OWNER_CLIENT_LIST));

        if (rows.size() == MAX_OWNER_CLIENT_LIST) {
            // R-04 + observability: surface tenants approaching the cap so we can prioritize the
            // proper Pageable migration in the next wave.
            org.slf4j.LoggerFactory.getLogger(OwnerClientsController.class)
                    .warn("[OwnerClients] companyId={} hit list cap {} — schedule pagination migration",
                            companyId, MAX_OWNER_CLIENT_LIST);
        }

        List<OwnerClientListItemDTO> clients = rows.stream()
                .map(row -> OwnerClientListItemDTO.builder()
                        .clientId(((Number) row[0]).longValue())
                        .fullName((String) row[1])
                        .email((String) row[2])
                        .phone((String) row[3])
                        .totalAppointments(((Number) row[4]).longValue())
                        .lastVisitDate(row[5] != null ? (LocalDate) row[5] : null)
                        .firstVisitAt(row[6] != null ? (LocalDateTime) row[6] : null)
                        .build())
                .collect(Collectors.toList());

        return ResponseEntity.ok(clients);
    }

    /**
     * Returns comprehensive CRM detail for a single client in this company.
     * Includes appointment history (last 50), active memberships, credit packages,
     * strike count, and block status.
     *
     * Privacy: if the client has no VINDA account (visitedOnly), email and phone are NOT returned.
     */
    @GetMapping("/{clientId}/detail")
    public ResponseEntity<OwnerClientDetailDTO> getClientDetail(
            @PathVariable Long companyId,
            @PathVariable Long clientId) {

        resolveAndValidate(companyId);

        // ── 1. Fetch appointment history ─────────────────────────────────────
        // clientId here is a ClientProfile.id (matches the existing list query pattern)
        List<Appointment> historyPage = appointmentRepository
                .findClientHistoryByCompany(companyId, clientId, PageRequest.of(0, 50))
                .getContent();

        if (historyPage.isEmpty()) {
            // No appointments found for this client in this company — access violation or wrong ID
            throw new AccessDeniedException("Cliente no encontrado en esta empresa");
        }

        // ── 2. Gather status counts ──────────────────────────────────────────
        List<Object[]> statusCounts = appointmentRepository
                .countAppointmentsByStatusForClient(companyId, clientId);

        long total = 0, completed = 0, cancelled = 0, noShows = 0;
        for (Object[] row : statusCounts) {
            AppointmentStatus status = (AppointmentStatus) row[0];
            long count = ((Number) row[1]).longValue();
            total += count;
            if (status == AppointmentStatus.COMPLETED) completed = count;
            else if (status == AppointmentStatus.CANCELLED) cancelled = count;
            else if (status == AppointmentStatus.NO_SHOW) noShows = count;
        }

        // ── 3. Resolve client identity from first appointment ────────────────
        Appointment firstAppointment = historyPage.get(0);
        var clientProfile = firstAppointment.getClient(); // ClientProfile (deprecated field but still populated)

        String fullName = clientProfile != null ? clientProfile.getFullName() : firstAppointment.getClientName();
        LocalDate lastVisitDate = historyPage.stream()
                .map(Appointment::getDate)
                .max(LocalDate::compareTo)
                .orElse(null);
        LocalDate registeredAt = historyPage.stream()
                .map(a -> a.getCreatedAt() != null ? a.getCreatedAt().toLocalDate() : null)
                .filter(d -> d != null)
                .min(LocalDate::compareTo)
                .orElse(null);

        // ── 4. Privacy: determine if visited-only ────────────────────────────
        // A client is "visited-only" if they have no VINDA UserAccount.
        // ClientProfile.userAccount is always present for registered users.
        // If clientProfile is null, it's definitely visited-only.
        boolean visitedOnly = (clientProfile == null) || (clientProfile.getUserAccount() == null);
        String email = visitedOnly ? null : clientProfile.getUserAccount().getEmail();
        String phone = visitedOnly ? null : clientProfile.getPhone();

        // ── 5. Strikes & block ───────────────────────────────────────────────
        int strikeCount = 0;
        boolean isBlocked = false;

        if (clientProfile != null) {
            Optional<ClientStrike> strikeOpt = clientStrikeRepository
                    .findByClientIdAndCompanyId(clientId, companyId);
            strikeCount = strikeOpt.map(ClientStrike::getStrikeCount).orElse(0);

            isBlocked = clientBlockRepository.isClientBlocked(clientId, companyId);
        }

        // ── 6. Active memberships ────────────────────────────────────────────
        List<OwnerClientDetailDTO.ActiveMembershipDTO> memberships = new ArrayList<>();
        if (clientProfile != null) {
            Long userAccountId = clientProfile.getUserAccount() != null
                    ? clientProfile.getUserAccount().getId() : null;
            if (userAccountId != null) {
                List<ClientMembership> activeMemberships = clientMembershipRepository
                        .findByCompanyIdAndClientIdAndStatus(companyId, userAccountId, MembershipStatus.ACTIVE);
                memberships = activeMemberships.stream()
                        .map(m -> OwnerClientDetailDTO.ActiveMembershipDTO.builder()
                                .membershipId(m.getId())
                                .planName(m.getPlan() != null ? m.getPlan().getName() : "—")
                                .status(m.getStatus().name())
                                .startDate(m.getStartDate())
                                .endDate(m.getEndDate())
                                .build())
                        .collect(Collectors.toList());
            }
        }

        // ── 7. Credit packages ───────────────────────────────────────────────
        List<OwnerClientDetailDTO.CreditPackageSummaryDTO> creditPkgs = new ArrayList<>();
        if (clientProfile != null) {
            Long userAccountId = clientProfile.getUserAccount() != null
                    ? clientProfile.getUserAccount().getId() : null;
            if (userAccountId != null) {
                List<ClientCreditPackage> pkgs = clientCreditPackageRepository
                        .findByClientIdAndCompanyIdAndIsActive(userAccountId, companyId, true);
                creditPkgs = pkgs.stream()
                        .map(p -> OwnerClientDetailDTO.CreditPackageSummaryDTO.builder()
                                .packageId(p.getId())
                                .packageName(p.getCreditPackage() != null
                                        ? p.getCreditPackage().getName() : "—")
                                .totalCredits(p.getTotalCredits())
                                .usedCredits(p.getUsedCredits())
                                .remainingCredits(p.getRemainingCredits())
                                .expirationDate(p.getExpirationDate())
                                .isActive(Boolean.TRUE.equals(p.getIsActive()))
                                .build())
                        .collect(Collectors.toList());
            }
        }

        // ── 8. Map appointment history ───────────────────────────────────────
        List<OwnerClientDetailDTO.AppointmentHistoryItemDTO> history = historyPage.stream()
                .map(a -> OwnerClientDetailDTO.AppointmentHistoryItemDTO.builder()
                        .appointmentId(a.getId())
                        .date(a.getDate())
                        .startTime(a.getStartTime() != null ? a.getStartTime().toString() : null)
                        .endTime(a.getEndTime() != null ? a.getEndTime().toString() : null)
                        .serviceName(a.getService() != null ? a.getService().getName() : "—")
                        .professionalName(a.getProfessional() != null
                                && a.getProfessional().getFullName() != null
                                ? a.getProfessional().getFullName() : "—")
                        .status(a.getStatus().name())
                        .branchName(a.getBranch() != null ? a.getBranch().getName() : "—")
                        .build())
                .collect(Collectors.toList());

        // ── 9. Build response ────────────────────────────────────────────────
        OwnerClientDetailDTO dto = OwnerClientDetailDTO.builder()
                .clientId(clientId)
                .fullName(fullName != null ? fullName : "Sin nombre")
                .email(email)
                .phone(phone)
                .visitedOnly(visitedOnly)
                .registeredAt(registeredAt)
                .totalAppointments(total)
                .completedAppointments(completed)
                .cancelledAppointments(cancelled)
                .noShowCount(noShows)
                .lastVisitDate(lastVisitDate)
                .strikeCount(strikeCount)
                .isBlocked(isBlocked)
                .appointments(history)
                .activeMemberships(memberships)
                .creditPackages(creditPkgs)
                .build();

        return ResponseEntity.ok(dto);
    }

    /**
     * F2-2: Notas de profesionales sobre un cliente.
     * Si ownerCanReadNotes=true: devuelve contenido. Si false: solo conteo.
     */
    @GetMapping("/{clientId}/notes")
    public ResponseEntity<OwnerClientNotesSummaryDTO> getClientNotes(
            @PathVariable Long companyId,
            @PathVariable Long clientId) {
        resolveAndValidate(companyId);
        return ResponseEntity.ok(clientNoteService.getOwnerClientNotes(clientId, companyId));
    }

    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new IllegalStateException("Usuario no autenticado");
        }
        UserAccount owner = userAccountService.findById(userId);
        List<Company> companies = userCompanyContextService.getCompaniesByRole(owner, UserRole.OWNER);
        // Also check SUPERVISOR role
        if (companies.isEmpty()) {
            companies = userCompanyContextService.getCompaniesByRole(owner, UserRole.SUPERVISOR);
        }
        return companies.stream()
                .filter(c -> c.getId().equals(companyId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("No tenés permiso para ver clientes de esta empresa"));
    }
}
