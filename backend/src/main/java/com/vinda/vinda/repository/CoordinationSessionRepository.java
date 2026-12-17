package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CoordinationSession;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.CoordinationSessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CoordinationSessionRepository extends JpaRepository<CoordinationSession, Long> {

    List<CoordinationSession> findByCreatorAndStatusOrderByCreatedAtDesc(
            UserAccount creator, CoordinationSessionStatus status);

    @Query("SELECT DISTINCT s FROM CoordinationSession s LEFT JOIN CoordinationParticipant p ON p.session.id = s.id "
            + "WHERE s.creator.id = :uid OR p.user.id = :uid ORDER BY s.createdAt DESC")
    List<CoordinationSession> findAllInvolvingUser(@Param("uid") Long userId);

    @Query("SELECT DISTINCT s FROM CoordinationSession s LEFT JOIN CoordinationParticipant p ON p.session.id = s.id "
            + "WHERE (s.creator.id = :uid OR p.user.id = :uid) AND s.status = :st ORDER BY s.createdAt DESC")
    List<CoordinationSession> findAllInvolvingUserAndStatus(
            @Param("uid") Long userId,
            @Param("st") CoordinationSessionStatus status);
}
