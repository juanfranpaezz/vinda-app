package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.RecurringBooking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para series de turnos recurrentes 1:1 (V1.0 — GAP #9).
 *
 * <p>R-04: TODOS los métodos de búsqueda filtran por {@link Company} para mantener
 * multi-tenant. Si se necesita una query cross-tenant (admin), agregar método
 * EXPLÍCITAMENTE marcado y comentado.</p>
 */
@Repository
public interface RecurringBookingRepository extends JpaRepository<RecurringBooking, Long> {

    /**
     * Busca una serie por ID restringida a la empresa (multi-tenant safety).
     * Previene data leakage entre empresas — controllers DEBEN usar esto en vez de
     * findById(id) cuando hay contexto de company conocido.
     */
    @Query("SELECT rb FROM RecurringBooking rb " +
           "WHERE rb.id = :id AND rb.company = :company")
    Optional<RecurringBooking> findByIdAndCompany(@Param("id") Long id,
                                                  @Param("company") Company company);

    /**
     * Listado de series activas de un cliente en una empresa.
     * Útil para mostrar al cliente "Mis series activas" en su perfil.
     * @SQLRestriction is_active=true se aplica automático por la entidad.
     */
    List<RecurringBooking> findByCompanyAndClientOrderByCreatedAtDesc(
            Company company, ClientProfile client);

    /**
     * Listado de series activas de un profesional — útil para el panel del profesional
     * "Pacientes recurrentes".
     */
    List<RecurringBooking> findByCompanyAndProfessionalOrderByCreatedAtDesc(
            Company company, ProfessionalProfile professional);
}
