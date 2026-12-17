package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.FriendInviteToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface FriendInviteTokenRepository extends JpaRepository<FriendInviteToken, Long> {

    Optional<FriendInviteToken> findByToken(String token);

    long countByCreator_IdAndCreatedAtAfter(Long creatorId, LocalDateTime after);
}
