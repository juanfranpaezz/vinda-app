package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.StrikeEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StrikeEventRepository extends JpaRepository<StrikeEvent, Long> {

    List<StrikeEvent> findByClientStrikeOrderByCreatedAtDesc(ClientStrike clientStrike);

    @Query("SELECT e FROM StrikeEvent e WHERE e.clientStrike = :clientStrike AND e.active = true ORDER BY e.createdAt DESC")
    List<StrikeEvent> findActiveByClientStrike(ClientStrike clientStrike);

    long countByClientStrikeAndActiveTrue(ClientStrike clientStrike);
}
