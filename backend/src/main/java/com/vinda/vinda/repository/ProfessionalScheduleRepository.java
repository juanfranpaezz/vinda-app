package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalSchedule;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.ScheduleSet;
import com.vinda.vinda.model.enums.Weekday;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalTime;
import java.util.List;

/**
 * Repositorio para ProfessionalSchedule.
 * Incluye @EntityGraph para evitar N+1 queries al cargar relaciones.
 */
@Repository
public interface ProfessionalScheduleRepository extends JpaRepository<ProfessionalSchedule, Long> {
    
    /**
     * Busca horarios de un profesional con relaciones cargadas.
     * Evita N+1 queries al cargar company, branch, room.
     */
    @EntityGraph(attributePaths = {"professional", "company", "branch", "room"})
    List<ProfessionalSchedule> findByProfessional(ProfessionalProfile professional);
    
    /**
     * Busca horarios activos de un profesional con relaciones cargadas.
     */
    @EntityGraph(attributePaths = {"professional", "company", "branch", "room"})
    List<ProfessionalSchedule> findByProfessionalAndIsActive(
        ProfessionalProfile professional, 
        Boolean isActive
    );
    
    /**
     * Busca horarios de un profesional para un día específico.
     */
    @EntityGraph(attributePaths = {"professional", "company", "branch", "room"})
    List<ProfessionalSchedule> findByProfessionalAndWeekdayAndIsActive(
        ProfessionalProfile professional, 
        com.vinda.vinda.model.enums.Weekday weekday, 
        Boolean isActive
    );
    
    /**
     * Busca horarios de un profesional en una empresa específica.
     */
    @EntityGraph(attributePaths = {"professional", "company", "branch", "room"})
    List<ProfessionalSchedule> findByProfessionalAndCompanyAndIsActive(
        ProfessionalProfile professional,
        Company company,
        Boolean isActive
    );
    
    /**
     * Busca horarios de un profesional en una sala específica.
     * Usado para obtener horarios de tipo ROOM_ASSIGNMENT.
     */
    @EntityGraph(attributePaths = {"professional", "company", "branch", "room"})
    List<ProfessionalSchedule> findByProfessionalAndRoomAndIsActive(
        ProfessionalProfile professional,
        Room room,
        Boolean isActive
    );

    /**
     * Busca horarios sincronizados desde un assignment específico.
     * Usado para remover horarios cuando se cancela un assignment.
     */
    List<ProfessionalSchedule> findByRoomAssignmentId(Long roomAssignmentId);

    /**
     * Busca todos los bloques de un Schedule Set.
     */
    List<ProfessionalSchedule> findByScheduleSet(ScheduleSet scheduleSet);

    /**
     * Busca bloques por batch ID.
     * NIVEL 2: Actualizado para normalización 3FN (batch es FK ahora)
     */
    @Query("SELECT ps FROM ProfessionalSchedule ps WHERE ps.batch.id = :batchId")
    List<ProfessionalSchedule> findByBatchId(@Param("batchId") String batchId);
    
    /**
     * Verifica si ya existe un professional_schedule con las mismas características.
     * Usado para evitar duplicados al generar appointments.
     */
    boolean existsByProfessionalAndCompanyAndWeekdayAndRoomAndStartTimeAndEndTime(
        ProfessionalProfile professional,
        Company company,
        Weekday weekday,
        Room room,
        LocalTime startTime,
        LocalTime endTime
    );

    /**
     * Verifica si existe al menos un bloque de horario activo para la empresa dada.
     * Usado por el onboarding status check (MIS-001).
     *
     * @param companyId ID de la empresa
     * @return true si existe al menos un schedule
     */
    boolean existsByCompany_Id(Long companyId);

    // HOTFIX-NEW-01 (2026-04-25): Bypass @SQLRestriction("is_active = true") to allow
    // cascade reactivation of soft-deleted blocks when activateScheduleSet runs.
    // Without this, the JPA-derived findByScheduleSet hides inactive blocks and the
    // cascade misses them, leaving the ScheduleSet active but its blocks orphan-inactive.
    // Use ONLY in admin-recovery / cascade-activate flows.
    @Query(value = "SELECT * FROM professional_schedules WHERE schedule_set_id = :scheduleSetId",
           nativeQuery = true)
    List<ProfessionalSchedule> findByScheduleSetIdIncludingInactive(
            @Param("scheduleSetId") Long scheduleSetId);

    /**
     * Batch-count de bloques de horario activos por lista de ProfessionalProfile IDs
     * en una empresa específica.
     *
     * Reemplaza N queries individuales (una por profesional) por una sola query GROUP BY.
     * Usado por TeamServiceImpl.getTeam() para poblar scheduleCount en TeamMemberDTO.
     *
     * "Bloque activo" = ProfessionalSchedule.isActive = true Y company = la empresa.
     * No aplica @SQLRestriction en ProfessionalSchedule (sin soft-delete en esta entidad).
     *
     * R-04 compliant: filtra por ps.company.id = :companyId.
     *
     * Retorna List<Object[]> donde cada fila es [professionalId (Long), count (Long)].
     * Profesionales sin horarios NO aparecen — el service usa getOrDefault(0).
     *
     * @param professionalIds lista de IDs de ProfessionalProfile
     * @param companyId ID de la empresa (tenant boundary)
     * @return pares [professionalId, count] para los que tienen horarios activos
     */
    @Query("SELECT ps.professional.id, COUNT(ps) FROM ProfessionalSchedule ps " +
           "WHERE ps.professional.id IN :professionalIds " +
           "AND ps.company.id = :companyId " +
           "AND ps.isActive = true " +
           "GROUP BY ps.professional.id")
    List<Object[]> countActiveByProfessionalIdsAndCompany(
            @Param("professionalIds") List<Long> professionalIds,
            @Param("companyId") Long companyId);
}

