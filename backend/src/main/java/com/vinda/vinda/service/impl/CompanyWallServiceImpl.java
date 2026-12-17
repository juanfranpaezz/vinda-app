package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.NotFoundException;
import com.vinda.vinda.model.dto.company.CompanyFAQDTO;
import com.vinda.vinda.model.dto.company.CompanySocialLinksDTO;
import com.vinda.vinda.model.dto.company.CompanyUpdateResponseDTO;
import com.vinda.vinda.model.dto.company.CreateCompanyUpdateRequestDTO;
import com.vinda.vinda.model.dto.company.UpdateCompanyProfileRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyFAQ;
import com.vinda.vinda.model.entity.CompanyUpdate;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserFavorite;
import com.vinda.vinda.model.enums.FavoriteEntityType;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.CompanyFAQRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.CompanyUpdateRepository;
import com.vinda.vinda.repository.UserFavoriteRepository;
import com.vinda.vinda.service.CompanyFAQPresetService;
import com.vinda.vinda.service.CompanyWallService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.utils.LLMInputSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyWallServiceImpl implements CompanyWallService {

    private final CompanyUpdateRepository companyUpdateRepository;
    private final CompanyRepository companyRepository;
    private final UserFavoriteRepository userFavoriteRepository;
    private final RealTimeNotificationService notificationService;
    private final CompanyFAQRepository faqRepository;
    private final CompanyFAQPresetService companyFAQPresetService;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public CompanyUpdateResponseDTO createUpdate(Company company, UserAccount owner,
                                                  CreateCompanyUpdateRequestDTO request) {
        CompanyUpdate update = CompanyUpdate.builder()
                .company(company)
                .title(InputSanitizer.sanitize(request.getTitle().trim()))
                .content(InputSanitizer.sanitize(request.getContent().trim()))
                .imageUrl(request.getImageUrl())
                .ctaLabel(request.getCtaLabel() != null ? request.getCtaLabel().trim() : null)
                .ctaType(request.getCtaType())
                .ctaUrl(request.getCtaUrl() != null ? request.getCtaUrl().trim() : null)
                .postedBy(owner)
                .isPublished(false)
                .build();

        CompanyUpdate saved = companyUpdateRepository.save(update);
        log.info("CompanyUpdate {} created (draft) for company {}", saved.getId(), company.getId());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public CompanyUpdateResponseDTO editUpdate(Company company, Long updateId,
                                               CreateCompanyUpdateRequestDTO request) {
        CompanyUpdate update = findAndValidate(company, updateId);

        update.setTitle(InputSanitizer.sanitize(request.getTitle().trim()));
        update.setContent(InputSanitizer.sanitize(request.getContent().trim()));
        update.setImageUrl(request.getImageUrl());
        update.setCtaLabel(request.getCtaLabel() != null ? request.getCtaLabel().trim() : null);
        update.setCtaType(request.getCtaType());
        update.setCtaUrl(request.getCtaUrl() != null ? request.getCtaUrl().trim() : null);

        return toDTO(companyUpdateRepository.save(update));
    }

    @Override
    @Transactional
    public CompanyUpdateResponseDTO publishUpdate(Company company, Long updateId) {
        CompanyUpdate update = findAndValidate(company, updateId);

        boolean wasAlreadyPublished = Boolean.TRUE.equals(update.getIsPublished());
        update.setIsPublished(true);
        if (!wasAlreadyPublished) {
            update.setPublishedAt(TimezoneUtils.nowDateTimeFallback());
        }

        CompanyUpdate saved = companyUpdateRepository.save(update);
        log.info("CompanyUpdate {} published for company {}", saved.getId(), company.getId());

        // Notificar a favoritos de forma asíncrona solo en la primera publicación
        if (!wasAlreadyPublished) {
            notifyFavorites(company, saved);
        }

        return toDTO(saved);
    }

    @Override
    @Transactional
    public void deleteUpdate(Company company, Long updateId) {
        CompanyUpdate update = findAndValidate(company, updateId);
        companyUpdateRepository.delete(update);
        log.info("CompanyUpdate {} deleted for company {}", updateId, company.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyUpdateResponseDTO> listAllUpdatesForOwner(Company company) {
        return companyUpdateRepository.findByCompanyIdOrderByCreatedAtDesc(company.getId())
                .stream().map(this::toDTO).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void updateCompanyProfile(Company company, UpdateCompanyProfileRequestDTO request) {
        // HTML/XSS sanitize first, then LLM injection sanitize (order critical: HTML before LLM,
        // otherwise &lt;system&gt; bypasses LLM filter). Description reaches Anthropic via buildSystemPrompt().
        // PENTEST-1 / CWE-1338.
        if (request.getDescription() != null)       company.setDescription(LLMInputSanitizer.sanitizeForPrompt(InputSanitizer.sanitize(request.getDescription())));
        if (request.getProfilePictureUrl() != null) company.setProfilePictureUrl(request.getProfilePictureUrl());
        if (request.getCoverPictureUrl() != null)   company.setCoverPictureUrl(request.getCoverPictureUrl());
        if (request.getWebsiteUrl() != null)        company.setWebsiteUrl(request.getWebsiteUrl());
        // 2026-05-14 fix auditoría GAP-2 MEDIA: defensa en profundidad consistente con descripción línea 133.
        if (request.getPhone() != null)             company.setPhone(LLMInputSanitizer.sanitizeForPrompt(request.getPhone()));
        if (request.getContactEmail() != null)      company.setContactEmail(LLMInputSanitizer.sanitizeForPrompt(request.getContactEmail()));
        companyRepository.save(company);
        log.info("Company {} public profile updated", company.getId());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private CompanyUpdate findAndValidate(Company company, Long updateId) {
        CompanyUpdate update = companyUpdateRepository.findById(updateId)
                .orElseThrow(() -> new NotFoundException("Novedad no encontrada: " + updateId));
        if (!update.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("La novedad no pertenece a esta empresa");
        }
        return update;
    }

    /**
     * Notifica async a todos los usuarios que tienen la empresa en favoritos.
     * Al ser @Async no bloquea el request del owner.
     */
    @Async
    public void notifyFavorites(Company company, CompanyUpdate update) {
        try {
            List<UserFavorite> favorites = userFavoriteRepository
                    .findByEntityTypeAndEntityId(FavoriteEntityType.COMPANY, company.getId());

            if (favorites.isEmpty()) {
                log.debug("No favorites to notify for company {}", company.getId());
                return;
            }

            Map<String, Object> data = new HashMap<>();
            data.put("companyId", company.getId());
            data.put("companyName", company.getName());
            data.put("updateId", update.getId());
            data.put("updateTitle", update.getTitle());

            int count = 0;
            for (UserFavorite fav : favorites) {
                try {
                    notificationService.createAndSendNotification(
                            fav.getUserAccount(), NotificationType.COMPANY_UPDATE, data);
                    count++;
                } catch (Exception e) {
                    log.warn("Failed to notify user {} for company update {}",
                            fav.getUserAccount().getId(), update.getId(), e);
                }
            }
            log.info("Notified {} users for company {} update {}", count, company.getId(), update.getId());
        } catch (Exception e) {
            log.error("Error in notifyFavorites for company {}, update {}",
                    company.getId(), update.getId(), e);
        }
    }

    // ── FAQ operations ──────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<CompanyFAQDTO> listFAQs(Company company) {
        return faqRepository.findByCompanyOrderByDisplayOrderAsc(company)
                .stream().map(this::toFAQDTO).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public CompanyFAQDTO createFAQ(Company company, CompanyFAQDTO request) {
        long customCount = faqRepository.countByCompany(company);
        if (customCount >= CompanyFAQPresetService.MAX_CUSTOM_FAQS_PER_COMPANY) {
            throw new IllegalStateException("Máximo " + CompanyFAQPresetService.MAX_CUSTOM_FAQS_PER_COMPANY + " preguntas propias por empresa");
        }
        int nextOrder = faqRepository.findByCompanyOrderByDisplayOrderAsc(company).size();
        CompanyFAQ faq = CompanyFAQ.builder()
                .company(company)
                .question(InputSanitizer.sanitize(request.getQuestion().trim()))
                .answer(InputSanitizer.sanitize(request.getAnswer().trim()))
                .displayOrder(request.getDisplayOrder() != null ? request.getDisplayOrder() : nextOrder)
                .isActive(request.getIsActive() != null ? request.getIsActive() : Boolean.TRUE)
                .viewCount(0L)
                .build();
        return toFAQDTO(faqRepository.save(faq));
    }

    @Override
    @Transactional
    public CompanyFAQDTO updateFAQ(Company company, Long faqId, CompanyFAQDTO request) {
        CompanyFAQ faq = faqRepository.findById(faqId)
                .orElseThrow(() -> new NotFoundException("FAQ not found: " + faqId));
        if (!faq.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("Esta FAQ no pertenece a tu empresa");
        }
        faq.setQuestion(InputSanitizer.sanitize(request.getQuestion().trim()));
        faq.setAnswer(InputSanitizer.sanitize(request.getAnswer().trim()));
        if (request.getDisplayOrder() != null) faq.setDisplayOrder(request.getDisplayOrder());
        if (request.getIsActive() != null) faq.setIsActive(request.getIsActive());
        return toFAQDTO(faqRepository.save(faq));
    }

    @Override
    @Transactional
    public void deleteFAQ(Company company, Long faqId) {
        CompanyFAQ faq = faqRepository.findById(faqId)
                .orElseThrow(() -> new NotFoundException("FAQ not found: " + faqId));
        if (!faq.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("Esta FAQ no pertenece a tu empresa");
        }
        faqRepository.delete(faq);
    }

    @Override
    @Transactional
    public void updateSocialLinks(Company company, CompanySocialLinksDTO socialLinks) {
        try {
            company.setSocialLinks(objectMapper.writeValueAsString(socialLinks));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Error al serializar social links");
        }
        companyRepository.save(company);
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

    private CompanyUpdateResponseDTO toDTO(CompanyUpdate u) {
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
}
