package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserFavorite;
import com.vinda.vinda.model.enums.FavoriteEntityType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserFavoriteRepository extends JpaRepository<UserFavorite, Long> {

    List<UserFavorite> findByUserAccountOrderByCreatedAtDesc(UserAccount userAccount);

    Optional<UserFavorite> findByUserAccountAndEntityTypeAndEntityId(
            UserAccount userAccount, FavoriteEntityType entityType, Long entityId);

    boolean existsByUserAccountAndEntityTypeAndEntityId(
            UserAccount userAccount, FavoriteEntityType entityType, Long entityId);

    void deleteByUserAccountAndEntityTypeAndEntityId(
            UserAccount userAccount, FavoriteEntityType entityType, Long entityId);

    /** Todos los favoritos de un tipo+id específico (para notificar a seguidores). */
    List<UserFavorite> findByEntityTypeAndEntityId(FavoriteEntityType entityType, Long entityId);

    /** Cuenta cuántos usuarios tienen un tipo+id en favoritos (seguidores). */
    long countByEntityTypeAndEntityId(FavoriteEntityType entityType, Long entityId);
}

