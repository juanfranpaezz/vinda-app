package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.membership.ClientMembershipRequestDTO;
import com.vinda.vinda.model.dto.membership.ClientMembershipResponseDTO;
import com.vinda.vinda.model.dto.membership.MembershipPlanRequestDTO;
import com.vinda.vinda.model.dto.membership.MembershipPlanResponseDTO;
import com.vinda.vinda.model.dto.membership.MembershipVerifyResponseDTO;
import com.vinda.vinda.model.entity.ClientMembership;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.MembershipPlan;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.MembershipStatus;
import com.vinda.vinda.repository.ClientMembershipRepository;
import com.vinda.vinda.repository.MembershipPlanRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Lógica del sistema de membresías con QR de check-in.
 *
 * Responsabilidades:
 * - CRUD de planes de membresía (owner)
 * - Activación de membresías para clientes (owner)
 * - Suspensión / baja de membresías (owner)
 * - Verificación de QR en check-in (owner)
 * - Vista de membresías propias (cliente)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MembershipService {

    private final MembershipPlanRepository planRepository;
    private final ClientMembershipRepository membershipRepository;
    private final UserAccountRepository userAccountRepository;

    // ==================== PLANES (OWNER) ====================

    @Transactional(readOnly = true)
    public List<MembershipPlanResponseDTO> getPlansByCompany(Long companyId) {
        return planRepository.findByCompanyIdOrderByNameAsc(companyId)
                .stream().map(this::toPlanDTO).toList();
    }

    @Transactional
    public MembershipPlanResponseDTO createPlan(Company company, MembershipPlanRequestDTO request) {
        MembershipPlan plan = MembershipPlan.builder()
                .company(company)
                .name(request.getName())
                .description(request.getDescription())
                .durationDays(request.getDurationDays())
                .price(request.getPrice())
                .active(request.getActive() != null ? request.getActive() : true)
                .build();
        MembershipPlan saved = planRepository.save(plan);
        log.info("Membership plan created: '{}' for company {}", saved.getName(), company.getId());
        return toPlanDTO(saved);
    }

    @Transactional
    public MembershipPlanResponseDTO updatePlan(Long planId, Long companyId, MembershipPlanRequestDTO request) {
        MembershipPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new EntityNotFoundException("MembershipPlan", planId));
        if (!plan.getCompany().getId().equals(companyId)) {
            throw new IllegalStateException("El plan no pertenece a esta empresa");
        }
        plan.setName(request.getName());
        plan.setDescription(request.getDescription());
        plan.setDurationDays(request.getDurationDays());
        plan.setPrice(request.getPrice());
        if (request.getActive() != null) plan.setActive(request.getActive());
        return toPlanDTO(planRepository.save(plan));
    }

    @Transactional
    public void deletePlan(Long planId, Long companyId) {
        MembershipPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new EntityNotFoundException("MembershipPlan", planId));
        if (!plan.getCompany().getId().equals(companyId)) {
            throw new IllegalStateException("El plan no pertenece a esta empresa");
        }
        plan.setActive(false);
        planRepository.save(plan);
        log.info("Membership plan {} deactivated for company {}", planId, companyId);
    }

    // ==================== MEMBRESÍAS (OWNER) ====================

    @Transactional(readOnly = true)
    public List<ClientMembershipResponseDTO> getMembershipsByCompany(Long companyId) {
        return membershipRepository.findAllByCompanyId(companyId)
                .stream().map(m -> toMembershipDTO(m, true)).toList();
    }

    /**
     * Activa una membresía para un cliente.
     * El QR se genera aquí (UUID estático).
     */
    @Transactional
    public ClientMembershipResponseDTO activateMembership(Company company, ClientMembershipRequestDTO request) {
        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new EntityNotFoundException("MembershipPlan", request.getPlanId()));
        if (!plan.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("El plan no pertenece a esta empresa");
        }
        if (!Boolean.TRUE.equals(plan.getActive())) {
            throw new IllegalStateException("El plan no está activo");
        }

        UserAccount client = userAccountRepository.findById(request.getClientId())
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", request.getClientId()));

        LocalDate startDate = request.getStartDate() != null ? request.getStartDate() : LocalDate.now();
        LocalDate endDate = startDate.plusDays(plan.getDurationDays());

        String qrCode = UUID.randomUUID().toString().replace("-", "");

        ClientMembership membership = ClientMembership.builder()
                .company(company)
                .client(client)
                .plan(plan)
                .status(MembershipStatus.ACTIVE)
                .startDate(startDate)
                .endDate(endDate)
                .qrCode(qrCode)
                .notes(request.getNotes())
                .build();

        ClientMembership saved = membershipRepository.save(membership);
        log.info("Membership activated for client {} in company {}, plan '{}', ends {}",
                client.getId(), company.getId(), plan.getName(), endDate);
        return toMembershipDTO(saved, true);
    }

    @Transactional
    public ClientMembershipResponseDTO suspendMembership(Long membershipId, Long companyId) {
        ClientMembership membership = findAndValidate(membershipId, companyId);
        membership.setStatus(MembershipStatus.SUSPENDED);
        log.info("Membership {} suspended for company {}", membershipId, companyId);
        return toMembershipDTO(membershipRepository.save(membership), true);
    }

    @Transactional
    public ClientMembershipResponseDTO reactivateMembership(Long membershipId, Long companyId) {
        ClientMembership membership = findAndValidate(membershipId, companyId);
        membership.setStatus(MembershipStatus.ACTIVE);
        log.info("Membership {} reactivated for company {}", membershipId, companyId);
        return toMembershipDTO(membershipRepository.save(membership), true);
    }

    /**
     * Verifica un QR code de membresía.
     * Solo el owner de la empresa puede verificar.
     */
    @Transactional(readOnly = true)
    public MembershipVerifyResponseDTO verifyQr(String qrCode, Long companyId) {
        ClientMembership membership = membershipRepository.findByQrCode(qrCode)
                .orElseThrow(() -> new EntityNotFoundException("ClientMembership", 0L));

        // Multi-tenant: verificar que la membresía pertenece a esta empresa
        if (!membership.getCompany().getId().equals(companyId)) {
            throw new IllegalStateException("El QR no corresponde a ningún cliente de esta empresa");
        }

        LocalDate today = LocalDate.now();
        boolean expired = membership.getEndDate().isBefore(today);
        boolean suspended = MembershipStatus.SUSPENDED.equals(membership.getStatus());
        boolean valid = MembershipStatus.ACTIVE.equals(membership.getStatus()) && !expired;

        // Auto-expirar si pasó la fecha
        String effectiveStatus = membership.getStatus().name();
        if (expired && MembershipStatus.ACTIVE.equals(membership.getStatus())) {
            effectiveStatus = MembershipStatus.EXPIRED.name();
        }

        String statusMessage;
        if (valid) {
            statusMessage = "Membresía activa — válida hasta " + membership.getEndDate();
        } else if (suspended) {
            statusMessage = "Membresía suspendida";
        } else {
            statusMessage = "Membresía vencida el " + membership.getEndDate();
        }

        String clientName = membership.getClient() != null ? membership.getClient().getFullName() : null;
        String clientEmail = membership.getClient() != null ? membership.getClient().getEmail() : null;
        String planName = membership.getPlan() != null ? membership.getPlan().getName() : null;
        String planDescription = membership.getPlan() != null ? membership.getPlan().getDescription() : null;

        return MembershipVerifyResponseDTO.builder()
                .membershipId(membership.getId())
                .clientName(clientName)
                .clientEmail(clientEmail)
                .planName(planName)
                .planDescription(planDescription)
                .status(effectiveStatus)
                .startDate(membership.getStartDate())
                .endDate(membership.getEndDate())
                .valid(valid)
                .statusMessage(statusMessage)
                .build();
    }

    // ==================== MEMBRESÍAS (CLIENTE) ====================

    @Transactional(readOnly = true)
    public List<ClientMembershipResponseDTO> getMyMemberships(Long clientId) {
        return membershipRepository.findAllByClientId(clientId)
                .stream().map(m -> toMembershipDTO(m, true)).toList();
    }

    @Transactional(readOnly = true)
    public ClientMembershipResponseDTO getMyMembership(Long membershipId, Long clientId) {
        ClientMembership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new EntityNotFoundException("ClientMembership", membershipId));
        if (!membership.getClient().getId().equals(clientId)) {
            throw new IllegalStateException("La membresía no pertenece a este cliente");
        }
        return toMembershipDTO(membership, true);
    }

    // ==================== PRIVATE HELPERS ====================

    private ClientMembership findAndValidate(Long membershipId, Long companyId) {
        ClientMembership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new EntityNotFoundException("ClientMembership", membershipId));
        if (!membership.getCompany().getId().equals(companyId)) {
            throw new IllegalStateException("La membresía no pertenece a esta empresa");
        }
        return membership;
    }

    private MembershipPlanResponseDTO toPlanDTO(MembershipPlan p) {
        return MembershipPlanResponseDTO.builder()
                .id(p.getId())
                .companyId(p.getCompany() != null ? p.getCompany().getId() : null)
                .name(p.getName())
                .description(p.getDescription())
                .durationDays(p.getDurationDays())
                .price(p.getPrice())
                .active(p.getActive())
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .build();
    }

    private ClientMembershipResponseDTO toMembershipDTO(ClientMembership m, boolean includeQr) {
        String clientName = m.getClient() != null ? m.getClient().getFullName() : null;
        String clientEmail = m.getClient() != null ? m.getClient().getEmail() : null;
        String companyName = m.getCompany() != null ? m.getCompany().getName() : null;
        String planName = m.getPlan() != null ? m.getPlan().getName() : null;
        String planDescription = m.getPlan() != null ? m.getPlan().getDescription() : null;
        Integer planDurationDays = m.getPlan() != null ? m.getPlan().getDurationDays() : null;

        return ClientMembershipResponseDTO.builder()
                .id(m.getId())
                .companyId(m.getCompany() != null ? m.getCompany().getId() : null)
                .companyName(companyName)
                .clientId(m.getClient() != null ? m.getClient().getId() : null)
                .clientName(clientName)
                .clientEmail(clientEmail)
                .planId(m.getPlan() != null ? m.getPlan().getId() : null)
                .planName(planName)
                .planDescription(planDescription)
                .planDurationDays(planDurationDays)
                .status(m.getStatus() != null ? m.getStatus().name() : null)
                .startDate(m.getStartDate())
                .endDate(m.getEndDate())
                .qrCode(includeQr ? m.getQrCode() : null)
                .notes(m.getNotes())
                .createdAt(m.getCreatedAt())
                .build();
    }
}
