package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CoordinationGhostBlock;
import com.vinda.vinda.model.entity.CoordinationSession;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CoordinationGhostBlockRepository extends JpaRepository<CoordinationGhostBlock, Long> {

    List<CoordinationGhostBlock> findBySessionAndUserAccount(CoordinationSession session, UserAccount user);

    List<CoordinationGhostBlock> findBySession(CoordinationSession session);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM CoordinationGhostBlock g WHERE g.session = :session")
    void deleteBySession(@Param("session") CoordinationSession session);
}
