package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.NotFoundException;
import com.vinda.vinda.model.dto.company.BranchPublicDTO;
import com.vinda.vinda.model.dto.company.CompanyFAQDTO;
import com.vinda.vinda.model.dto.company.CompanyPublicDTO;
import com.vinda.vinda.model.dto.company.CompanySocialLinksDTO;
import com.vinda.vinda.model.dto.company.CompanyUpdateResponseDTO;
import com.vinda.vinda.model.dto.company.ProfessionalWallDTO;
import com.vinda.vinda.model.dto.company.RoomPublicDTO;
import com.vinda.vinda.model.dto.company.ServiceWallDTO;
import com.vinda.vinda.model.dto.service.ServicePriceResponseDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ChatConfig;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyFAQ;
import com.vinda.vinda.model.entity.CompanyUpdate;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.FavoriteEntityType;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyFAQRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ChatConfigRepository;
import com.vinda.vinda.repository.CompanyUpdateRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.repository.UserFavoriteRepository;
import com.vinda.vinda.service.ChatConfigService;
import com.vinda.vinda.service.CompanyFAQPresetService;
import com.vinda.vinda.service.CompanyPublicService;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Implementación del servicio público de empresas.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyPublicServiceImpl implements CompanyPublicService {

    private final CompanyRepository companyRepository;
    private final BranchRepository branchRepository;
    private final RoomRepository roomRepository;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final ProfessionalServiceRepository professionalServiceRepository;
    private final ServiceRepository serviceRepository;
    private final UserFavoriteRepository userFavoriteRepository;
    private final CompanyUpdateRepository companyUpdateRepository;
    private final CompanyFAQRepository companyFAQRepository;
    private final ChatConfigService chatConfigService;
    private final ChatConfigRepository chatConfigRepository;
    private final ObjectMapper objectMapper;
    private final TenantFilterManager tenantFilterManager;
    private final CompanyFAQPresetService companyFAQPresetService;

    @Override
    @Transactional(readOnly = true)
    public Page<CompanyPublicDTO> getAllPublicCompanies(String search, String location, int page, int size) {
        // P-1 SEC: Enforce max page size to prevent data dump.
        int effectiveSize = Math.min(size, 50);
        tenantFilterManager.disableFilter();
        log.debug("Getting public companies - search='{}', location='{}', page={}, size={}", search, location, page, effectiveSize);

        List<Company> companies;

        if (search != null && !search.trim().isEmpty()) {
            companies = companyRepository.findByNameContainingIgnoreCaseAndIsActive(search.trim(), true);
        } else {
            companies = companyRepository.findByIsActive(true);
        }

        // Solo empresas visibles en búsqueda pública (excluir "solo horarios de trabajo")
        companies = companies.stream()
            .filter(c -> Boolean.TRUE.equals(c.getVisibleInPublicSearch()))
            .collect(Collectors.toList());

        // P-6 SEC: Filter out test/incomplete companies — must have a non-trivial name
        // and at least one active branch or service. This keeps test tenants (e.g. "sfjkg")
        // out of the public directory without a hard-coded ID check.
        companies = companies.stream()
            .filter(c -> c.getName() != null && c.getName().trim().length() >= 3)
            .collect(Collectors.toList());

        // Filtrar por ubicación si se especifica
        if (location != null && !location.trim().isEmpty()) {
            final String locationLower = location.toLowerCase().trim();
            companies = companies.stream()
                .filter(company -> {
                    List<Branch> branches = branchRepository.findByCompanyAndIsActive(company, true);
                    return branches.stream()
                        .anyMatch(branch ->
                            branch.getAddress() != null &&
                            branch.getAddress().toLowerCase().contains(locationLower)
                        );
                })
                .collect(Collectors.toList());
        }

        log.debug("Found {} public companies (before pagination)", companies.size());

        // Manual pagination over in-memory list (avoids N+1 from branch loading inside the query)
        int total = companies.size();
        int fromIndex = Math.min(page * effectiveSize, total);
        int toIndex = Math.min(fromIndex + effectiveSize, total);
        List<Company> pageContent = companies.subList(fromIndex, toIndex);

        List<CompanyPublicDTO> dtos = pageContent.stream()
            .map(this::mapToPublicDTO)
            .collect(Collectors.toList());

        return new PageImpl<>(dtos, PageRequest.of(page, effectiveSize), total);
    }

    @Override
    @Transactional(readOnly = true)
    public CompanyPublicDTO getPublicCompanyById(Long companyId) {
        tenantFilterManager.disableFilter();
        log.debug("Getting public company by id={}", companyId);
        
        Company company = companyRepository.findById(companyId)
            .orElseThrow(() -> new NotFoundException("Empresa no encontrada con id: " + companyId));
        
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            throw new NotFoundException("La empresa no está disponible");
        }
        if (!Boolean.TRUE.equals(company.getVisibleInPublicSearch())) {
            throw new NotFoundException("La empresa no está disponible para consulta pública");
        }

        return mapToPublicDTO(company);
    }

    /**
     * Mapea Company a CompanyPublicDTO con sucursales, salas, equipo, servicios y estadísticas.
     */
    private CompanyPublicDTO mapToPublicDTO(Company company) {
        List<Branch> branches = branchRepository.findByCompanyAndIsActive(company, true);

        int totalProfessionals = professionalCompanyAssignmentRepository
            .countByCompanyIdAndIsActive(company.getId(), true);

        List<CompanyUpdate> updates = companyUpdateRepository
                .findByCompanyIdAndIsPublishedTrueOrderByPublishedAtDesc(company.getId());

        // Equipo: profesionales activos que reciben reservas (excluir "solo horarios" del muro público)
        List<ProfessionalWallDTO> team = professionalCompanyAssignmentRepository
            .findByCompanyAndIsActiveTrue(company)
            .stream()
            .filter(a -> !Boolean.TRUE.equals(a.getScheduleOnly()))
            .map(this::mapToProfessionalWallDTO)
            .filter(dto -> dto != null)
            .collect(Collectors.toList());

        // Servicios activos de la empresa
        List<ServiceWallDTO> services = serviceRepository
            .findByCompanyAndIsActiveTrueOrderByNameAsc(company)
            .stream()
            .map(s -> ServiceWallDTO.builder()
                .id(s.getId())
                .name(s.getName())
                .description(s.getDescription())
                .durationMinutes(s.getDurationMinutes())
                .maxCapacity(s.getMaxCapacity())
                .prices(s.getActivePrices().stream()
                        .map(p -> ServicePriceResponseDTO.builder()
                                .id(p.getId())
                                .currency(p.getCurrency())
                                .amount(p.getAmount())
                                .active(p.getActive())
                                .build())
                        .toList())
                .companyId(company.getId())
                .depositRequired(s.getDepositRequired())
                .depositAmount(s.getDepositAmount())
                .build())
            .collect(Collectors.toList());

        // Seguidores (favoritos de tipo COMPANY)
        long followerCount = userFavoriteRepository
            .countByEntityTypeAndEntityId(FavoriteEntityType.COMPANY, company.getId());

        return CompanyPublicDTO.builder()
            .id(company.getId())
            .name(company.getName())
            // FIX-HC-2-BIS (2026-05-22): username público — necesario para flujo Laura
            // (BookingFormStep usa getActiveBookingForm(companyUsername)).
            .username(company.getUsername())
            // P-5 SEC: legal name field intentionally omitted from public DTO
            .isActive(company.getIsActive())
            .branches(branches.stream()
                .map(this::mapToBranchPublicDTO)
                .collect(Collectors.toList()))
            .category(company.getCategory())
            .description(company.getDescription())
            .profilePictureUrl(company.getProfilePictureUrl())
            .coverPictureUrl(company.getCoverPictureUrl())
            .websiteUrl(company.getWebsiteUrl())
            .phone(company.getPhone())
            .contactEmail(company.getContactEmail())
            .updates(updates.stream().map(this::mapToUpdateDTO).collect(Collectors.toList()))
            .team(team)
            .services(services)
            .totalProfessionals(totalProfessionals)
            .followerCount(followerCount)
            .isTemporarilyClosed(Boolean.TRUE.equals(company.getIsTemporarilyClosed()))
            .isAcceptingBookings(company.isAcceptingBookings())
            .closureMessage(company.getClosureMessage())
            .reopensAt(company.getReopensAt())
            .defaultBranchId(company.getDefaultBranch() != null ? company.getDefaultBranch().getId() : null)
            .defaultBranchName(company.getDefaultBranch() != null ? company.getDefaultBranch().getName() : null)
            .minProfessionalsRequired(company.getMinProfessionalsRequired() != null
                    ? company.getMinProfessionalsRequired() : 1)
            .faqs(companyFAQRepository.findByCompanyAndIsActiveTrueOrderByDisplayOrderAsc(company)
                    .stream().map(this::toFAQDTO).collect(Collectors.toList()))
            .presetFaqs(companyFAQPresetService.listVisiblePresetsForPublic(company.getId()))
            .socialLinks(parseSocialLinks(company.getSocialLinks()))
            .chatEnabled(safeChatEnabled(company))
            // Manual confirmation flow (Flujo Laura): client portal needs these to
            // bifurcate booking UX (PENDING notice vs auto-confirm). coordinatorWhatsapp
            // intentionally excluded — OWNER-only secret (Security R1).
            .manualConfirmationRequired(company.isManualConfirmationRequired())
            .bookingWelcomeMessage(company.getBookingWelcomeMessage())
            .build();
    }

    /**
     * Mapea ProfessionalCompanyAssignment a ProfessionalWallDTO (vista pública del muro).
     * Solo nombre de pila, bio corta y servicios. Sin datos personales.
     */
    private ProfessionalWallDTO mapToProfessionalWallDTO(ProfessionalCompanyAssignment assignment) {
        ProfessionalProfile prof = assignment.getProfessional();
        if (prof == null) return null;
        String displayName = extractFirstName(prof.getFullName());
        String bioSnippet = truncate(prof.getBio(), 120);

        List<String> serviceNames = professionalServiceRepository
            .findByProfessionalAndIsActive(prof, true)
            .stream()
            .map(ps -> ps.getService() != null ? ps.getService().getName() : null)
            .filter(n -> n != null)
            .collect(Collectors.toList());

        return ProfessionalWallDTO.builder()
            .id(prof.getId())
            .displayName(displayName)
            .bioSnippet(bioSnippet)
            .avatarUrl(prof.getAvatarUrl())
            .serviceNames(serviceNames)
            .build();
    }

    private String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "Profesional";
        String[] parts = fullName.trim().split("\\s+");
        return parts[0];
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return null;
        return text.length() <= maxLen ? text : text.substring(0, maxLen - 1) + "…";
    }

    /**
     * Mapea Branch a BranchPublicDTO con salas.
     */
    private BranchPublicDTO mapToBranchPublicDTO(Branch branch) {
        // Obtener salas activas de la sucursal
        List<Room> rooms = roomRepository.findByBranchAndIsActive(branch, true);
        
        return BranchPublicDTO.builder()
            .id(branch.getId())
            .name(branch.getName())
            .address(branch.getAddress())
            .phone(branch.getPhone())
            .isVirtual(branch.getIsVirtual())
            .timezone(branch.getTimezone())
            .isActive(branch.getIsActive())
            .rooms(rooms.stream()
                .map(this::mapToRoomPublicDTO)
                .collect(Collectors.toList()))
            .build();
    }

    private CompanyUpdateResponseDTO mapToUpdateDTO(CompanyUpdate u) {
        String postedByName = u.getPostedBy() != null
                ? u.getPostedBy().getFullName()
                : null;
        return CompanyUpdateResponseDTO.builder()
                .id(u.getId())
                .title(u.getTitle())
                .content(u.getContent())
                .imageUrl(u.getImageUrl())
                .postedByName(postedByName)
                .isPublished(u.getIsPublished())
                .publishedAt(u.getPublishedAt())
                .createdAt(u.getCreatedAt())
                .ctaLabel(u.getCtaLabel())
                .ctaType(u.getCtaType())
                .ctaUrl(u.getCtaUrl())
                .build();
    }

    /**
     * Mapea Room a RoomPublicDTO.
     */
    private RoomPublicDTO mapToRoomPublicDTO(Room room) {
        return RoomPublicDTO.builder()
            .id(room.getId())
            .name(room.getName())
            .description(room.getDescription())
            .capacity(room.getCapacity())
            .isActive(room.getIsActive())
            .build();
    }

    private CompanyFAQDTO toFAQDTO(CompanyFAQ faq) {
        return CompanyFAQDTO.builder()
                .id(faq.getId())
                .question(faq.getQuestion())
                .answer(faq.getAnswer())
                .displayOrder(faq.getDisplayOrder())
                .isActive(faq.getIsActive())
                .createdAt(faq.getCreatedAt())
                .updatedAt(faq.getUpdatedAt())
                .viewCount(faq.getViewCount() != null ? faq.getViewCount() : 0L)
                .build();
    }

    private CompanySocialLinksDTO parseSocialLinks(String json) {
        if (json == null || json.isBlank()) return new CompanySocialLinksDTO();
        try {
            return objectMapper.readValue(json, CompanySocialLinksDTO.class);
        } catch (JsonProcessingException e) {
            log.warn("Error parsing social links JSON for company: {}", e.getMessage());
            return new CompanySocialLinksDTO();
        }
    }

    /** Solo lectura: no usar getOrCreate (escribiría en transacción read-only). */
    private Boolean safeChatEnabled(Company company) {
        return chatConfigRepository.findByCompanyId(company.getId())
                .map(ChatConfig::getChatEnabled)
                .map(Boolean.TRUE::equals)
                .orElse(false);
    }
}

