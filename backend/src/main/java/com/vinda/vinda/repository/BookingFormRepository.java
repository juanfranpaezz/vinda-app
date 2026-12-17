package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.BookingForm;
import com.vinda.vinda.model.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para BookingForm (LF-8 2026-04-28).
 *
 * Multi-tenant: todos los métodos de listado reciben Company como parámetro (R-04).
 * No hay findAll() sin filtro de empresa.
 */
@Repository
public interface BookingFormRepository extends JpaRepository<BookingForm, Long> {

    /**
     * Lista todos los formularios de una empresa, ordenados por nombre.
     * R-04: filtra por company siempre.
     */
    List<BookingForm> findByCompanyOrderByNameAsc(Company company);

    /**
     * Retorna el formulario activo de una empresa (V1: max 1 activo por empresa).
     * Usado en el flujo de booking del cliente para saber si debe mostrar el formulario.
     */
    Optional<BookingForm> findByCompanyAndIsEnabledTrue(Company company);

    /**
     * Verifica si ya hay un formulario activo en la empresa (para enforcing el límite V1).
     * Multi-tenant: company_id en la query (R-04).
     */
    @Query("SELECT COUNT(f) > 0 FROM BookingForm f WHERE f.company = :company AND f.isEnabled = true AND f.id <> :excludeId")
    boolean existsAnotherActiveForm(@Param("company") Company company, @Param("excludeId") Long excludeId);

    /**
     * Busca un formulario específico de una empresa (ownership check).
     * Usado en el controller para verificar que el form pertenece a la empresa del owner.
     * Multi-tenant: AND company = :company garantiza que no se accede a forms de otra empresa (R-04).
     */
    Optional<BookingForm> findByIdAndCompany(Long id, Company company);
}
