package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.company.FeedUpdateDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyUpdate;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.FavoriteEntityType;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.CompanyUpdateRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.repository.UserFavoriteRepository;
import com.vinda.vinda.service.ClientFeedService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Feed de novedades de empresas favoritas del cliente (Fase 7B).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientFeedServiceImpl implements ClientFeedService {

    // WAVE-B4 fix CAT09-P-012 (audit 2026-04-25): defensive cap for feed size.
    // Most clients will have <20 favorites; this caps the worst case (heavy gym + many promo posts).
    private static final int FEED_DEFAULT_CAP = 50;

    private final UserFavoriteRepository userFavoriteRepository;
    private final UserAccountRepository userAccountRepository;
    private final CompanyUpdateRepository companyUpdateRepository;
    private final CompanyRepository companyRepository;

    @Override
    @Transactional(readOnly = true)
    public List<FeedUpdateDTO> getUpdatesFeed(Long userAccountId) {
        UserAccount user = userAccountRepository.findById(userAccountId).orElse(null);
        if (user == null) return List.of();

        List<Long> companyIds = userFavoriteRepository.findByUserAccountOrderByCreatedAtDesc(user)
                .stream()
                .filter(f -> f.getEntityType() == FavoriteEntityType.COMPANY)
                .map(f -> f.getEntityId())
                .distinct()
                .toList();

        if (companyIds.isEmpty()) {
            log.debug("User {} has no COMPANY favorites", userAccountId);
            return List.of();
        }

        // WAVE-B4 fix CAT09-P-012 (audit 2026-04-25): batch resolve all company names in 1 query
        // (was: N findById calls inside a stream).
        Map<Long, String> companyNames = companyRepository.findAllById(companyIds).stream()
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()))
                .collect(Collectors.toMap(Company::getId, Company::getName));

        if (companyNames.isEmpty()) {
            return List.of();
        }

        // WAVE-B4 fix CAT09-P-012: batch fetch all updates across favorited companies in 1 query
        // (was: N per-company queries). Cap at FEED_DEFAULT_CAP to prevent OOM with heavy update history.
        var pageable = PageRequest.of(0, FEED_DEFAULT_CAP);
        List<CompanyUpdate> updates = companyUpdateRepository
                .findByCompanyIdInAndIsPublishedTrueOrderByPublishedAtDesc(companyNames.keySet(), pageable)
                .getContent();

        List<FeedUpdateDTO> all = new ArrayList<>();
        for (CompanyUpdate u : updates) {
            if (u.getPublishedAt() == null) continue;
            // company.id resolved via the FK on CompanyUpdate; lazy-load is OK with default_batch_fetch_size=20 (P-007).
            Long cid = u.getCompany() != null ? u.getCompany().getId() : null;
            if (cid == null) continue;
            String companyName = companyNames.get(cid);
            if (companyName == null) continue;

            all.add(FeedUpdateDTO.builder()
                    .id(u.getId())
                    .companyId(cid)
                    .companyName(companyName)
                    .title(u.getTitle())
                    .content(u.getContent())
                    .imageUrl(u.getImageUrl())
                    .postedByName(u.getPostedBy() != null ? u.getPostedBy().getFullName() : null)
                    .publishedAt(u.getPublishedAt())
                    .ctaLabel(u.getCtaLabel())
                    .ctaType(u.getCtaType())
                    .ctaUrl(u.getCtaUrl())
                    .build());
        }

        // Already ordered by query (publishedAt DESC) — no client-side re-sort needed.
        log.info("Feed for user {}: {} updates from {} companies (cap={})",
                userAccountId, all.size(), companyNames.size(), FEED_DEFAULT_CAP);
        return all;
    }
}
