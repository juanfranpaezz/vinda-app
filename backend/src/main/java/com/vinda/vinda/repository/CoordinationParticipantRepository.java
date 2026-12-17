package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CoordinationParticipant;
import com.vinda.vinda.model.entity.CoordinationSession;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.CoordinationParticipantStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CoordinationParticipantRepository extends JpaRepository<CoordinationParticipant, Long> {

    List<CoordinationParticipant> findBySession(CoordinationSession session);

    Optional<CoordinationParticipant> findBySessionAndUser(CoordinationSession session, UserAccount user);

    long countBySessionAndStatus(CoordinationSession session, CoordinationParticipantStatus status);
}
