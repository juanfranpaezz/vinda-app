package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Batch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.BatchType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Repository para la entidad Batch.
 * 
 * OPTIMIZACIÓN NIVEL 2: Repository para lotes centralizados.
 * 
 * @author Staff Engineer
 * @since 2026-01-09
 */
@Repository
public interface BatchRepository extends JpaRepository<Batch, String> {

    // ===== BÚSQUEDAS BÁSICAS =====

    /**
     * Buscar lotes por tipo.
     */
    List<Batch> findByBatchType(BatchType batchType);

    /**
     * Buscar lotes por empresa.
     */
    List<Batch> findByCompany(Company company);

    /**
     * Buscar lotes por profesional.
     */
    List<Batch> findByProfessional(ProfessionalProfile professional);

    /**
     * Buscar lotes creados por usuario.
     */
    List<Batch> findByCreatedBy(UserAccount user);

    // ===== BÚSQUEDAS COMPUESTAS =====

    /**
     * Buscar lotes por tipo y empresa.
     */
    List<Batch> findByBatchTypeAndCompany(BatchType batchType, Company company);

    /**
     * Buscar lotes por tipo y profesional.
     */
    List<Batch> findByBatchTypeAndProfessional(BatchType batchType, ProfessionalProfile professional);

    /**
     * Buscar lotes creados en rango de fechas.
     */
    @Query("SELECT b FROM Batch b WHERE b.createdAt BETWEEN :startDate AND :endDate ORDER BY b.createdAt DESC")
    List<Batch> findByCreatedAtBetween(
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    /**
     * Buscar lotes vacíos (sin entidades).
     */
    @Query("SELECT b FROM Batch b WHERE b.entityCount = 0 OR b.entityCount IS NULL")
    List<Batch> findEmptyBatches();

    /**
     * Buscar lotes grandes (> N entidades).
     */
    @Query("SELECT b FROM Batch b WHERE b.entityCount >= :minCount ORDER BY b.entityCount DESC")
    List<Batch> findLargeBatches(@Param("minCount") Integer minCount);

    // ===== ESTADÍSTICAS =====

    /**
     * Contar lotes por tipo.
     */
    Long countByBatchType(BatchType batchType);

    /**
     * Contar lotes por empresa.
     */
    Long countByCompany(Company company);

    /**
     * Suma total de entidades en lotes de un tipo.
     */
    @Query("SELECT COALESCE(SUM(b.entityCount), 0) FROM Batch b WHERE b.batchType = :batchType")
    Long sumEntitiesByType(@Param("batchType") BatchType batchType);

    /**
     * Obtener estadísticas de lotes por tipo.
     */
    @Query("SELECT b.batchType, COUNT(b), SUM(b.entityCount) " +
           "FROM Batch b " +
           "GROUP BY b.batchType")
    List<Object[]> getBatchStatistics();

    // ===== VALIDACIONES =====

    /**
     * Verificar si existe lote con ese ID.
     */
    boolean existsById(String id);

    /**
     * Verificar si existe lote con ese nombre y tipo.
     */
    boolean existsByNameAndBatchType(String name, BatchType batchType);

    // ===== BÚSQUEDAS POR SALA (V1.0) =====

    /**
     * Buscar batches de appointments de una sala específica.
     * Retorna DISTINCT batches que tienen appointments en esa sala.
     * 
     * @param roomId ID de la sala
     * @return Lista de batches con appointments en esa sala
     */
    @Query("SELECT DISTINCT b FROM Batch b " +
           "JOIN Appointment a ON a.batch = b " +
           "WHERE a.room.id = :roomId " +
           "AND b.batchType = 'APPOINTMENTS' " +
           "AND b.isActive = true " +
           "ORDER BY b.createdAt DESC")
    List<Batch> findByRoomIdAndTypeAppointments(@Param("roomId") Long roomId);
}

