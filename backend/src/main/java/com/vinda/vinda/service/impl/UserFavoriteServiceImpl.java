package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.favorite.UserFavoriteDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserFavorite;
import com.vinda.vinda.model.enums.FavoriteEntityType;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.repository.UserFavoriteRepository;
import com.vinda.vinda.service.UserFavoriteService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserFavoriteServiceImpl implements UserFavoriteService {

    private final UserFavoriteRepository userFavoriteRepository;
    private final UserAccountRepository userAccountRepository;

    @Override
    @Transactional(readOnly = true)
    public List<UserFavoriteDTO> getFavorites(Long userAccountId) {
        UserAccount user = findUserAccount(userAccountId);
        return userFavoriteRepository.findByUserAccountOrderByCreatedAtDesc(user)
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public UserFavoriteDTO addFavorite(Long userAccountId, FavoriteEntityType entityType, Long entityId) {
        UserAccount user = findUserAccount(userAccountId);

        // Idempotente: si ya existe, retorna el existente
        Optional<UserFavorite> existing = userFavoriteRepository
                .findByUserAccountAndEntityTypeAndEntityId(user, entityType, entityId);
        if (existing.isPresent()) {
            log.debug("Favorite already exists for user {} - {}:{}", userAccountId, entityType, entityId);
            return toDTO(existing.get());
        }

        UserFavorite favorite = UserFavorite.builder()
                .userAccount(user)
                .entityType(entityType)
                .entityId(entityId)
                .build();

        UserFavorite saved = userFavoriteRepository.save(favorite);
        log.info("Favorite added: user={} type={} entityId={}", userAccountId, entityType, entityId);
        return toDTO(saved);
    }

    @Override
    @Transactional
    public void removeFavorite(Long userAccountId, FavoriteEntityType entityType, Long entityId) {
        UserAccount user = findUserAccount(userAccountId);
        userFavoriteRepository.deleteByUserAccountAndEntityTypeAndEntityId(user, entityType, entityId);
        log.info("Favorite removed: user={} type={} entityId={}", userAccountId, entityType, entityId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isFavorite(Long userAccountId, FavoriteEntityType entityType, Long entityId) {
        UserAccount user = findUserAccount(userAccountId);
        return userFavoriteRepository.existsByUserAccountAndEntityTypeAndEntityId(user, entityType, entityId);
    }

    private UserAccount findUserAccount(Long id) {
        return userAccountRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount not found: " + id));
    }

    private UserFavoriteDTO toDTO(UserFavorite favorite) {
        return UserFavoriteDTO.builder()
                .id(favorite.getId())
                .entityType(favorite.getEntityType())
                .entityId(favorite.getEntityId())
                .createdAt(favorite.getCreatedAt())
                .build();
    }
}

