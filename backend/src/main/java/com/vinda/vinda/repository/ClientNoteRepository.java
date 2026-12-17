package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientNote;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.NoteType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface ClientNoteRepository extends JpaRepository<ClientNote, Long> {

    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.professional = :professional AND n.client = :client " +
           "ORDER BY n.createdAt DESC")
    List<ClientNote> findByProfessionalAndClient(
            @Param("professional") ProfessionalProfile professional,
            @Param("client") ClientProfile client);

    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.professional = :professional AND n.client = :client " +
           "ORDER BY n.createdAt DESC")
    List<ClientNote> findLatestByProfessionalAndClient(
            @Param("professional") ProfessionalProfile professional,
            @Param("client") ClientProfile client,
            Pageable pageable);

    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.professional = :professional AND n.client.id = :clientId " +
           "ORDER BY n.createdAt DESC")
    List<ClientNote> findLatestByProfessionalAndClientId(
            @Param("professional") ProfessionalProfile professional,
            @Param("clientId") Long clientId,
            Pageable pageable);

    Optional<ClientNote> findByIdAndProfessional(Long id, ProfessionalProfile professional);

    // ── F2-2: Company-filtered queries (multi-tenant security fix) ────────

    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.professional = :professional AND n.client = :client AND n.company = :company " +
           "AND n.isArchived = false " +
           "ORDER BY n.createdAt DESC")
    List<ClientNote> findByProfessionalAndClientAndCompany(
            @Param("professional") ProfessionalProfile professional,
            @Param("client") ClientProfile client,
            @Param("company") Company company);

    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.id = :id AND n.professional = :professional AND n.company = :company")
    Optional<ClientNote> findByIdAndProfessionalAndCompany(
            @Param("id") Long id,
            @Param("professional") ProfessionalProfile professional,
            @Param("company") Company company);

    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.professional = :professional AND n.client = :client AND n.company = :company " +
           "AND n.noteType = :noteType AND n.isArchived = false " +
           "ORDER BY n.createdAt DESC")
    List<ClientNote> findByProfessionalAndClientAndCompanyAndNoteType(
            @Param("professional") ProfessionalProfile professional,
            @Param("client") ClientProfile client,
            @Param("company") Company company,
            @Param("noteType") NoteType noteType);

    /** Owner view: all notes for a client at a company, across all professionals. */
    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.client.id = :clientId AND n.company.id = :companyId " +
           "AND n.isArchived = false " +
           "ORDER BY n.createdAt DESC")
    List<ClientNote> findByClientIdAndCompanyId(
            @Param("clientId") Long clientId,
            @Param("companyId") Long companyId);

    /**
     * C03-03 (2026-04-25): cross-company export — Art. 14 right of access requires the user to see
     * ALL notes about them across every company. No company filter (export endpoint authenticates
     * via JWT and resolves the user from token, not from a tenant context).
     */
    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.client = :client " +
           "ORDER BY n.createdAt DESC")
    List<ClientNote> findAllByClient(@Param("client") ClientProfile client);

    /**
     * N-23: Batch query — fetches the latest note per client for a set of clientIds.
     * Uses a subquery to select only the most recent note per client.
     * Used in BriefingServiceImpl to avoid N queries in a loop.
     */
    @Query("SELECT n FROM ClientNote n " +
           "WHERE n.professional = :professional " +
           "AND n.client.id IN :clientIds " +
           "AND n.createdAt = (" +
           "  SELECT MAX(n2.createdAt) FROM ClientNote n2 " +
           "  WHERE n2.professional = :professional AND n2.client.id = n.client.id" +
           ")")
    List<ClientNote> findLatestPerClientByProfessionalAndClientIds(
            @Param("professional") ProfessionalProfile professional,
            @Param("clientIds") Set<Long> clientIds);
}
