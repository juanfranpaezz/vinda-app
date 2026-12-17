package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.StrikePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repositorio para la entidad StrikePolicy.
 * 
 * Queries principales:
 * - Obtener política de una empresa
 * - Verificar si empresa tiene política configurada
 * 
 * Relación 1:1 con Company - cada empresa tiene una única política.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Repository
public interface StrikePolicyRepository extends JpaRepository<StrikePolicy, Long> {

    /**
     * Encuentra la política de strikes de una empresa.
     * Query crítico - se ejecuta al cancelar turno o crear reserva.
     * 
     * @param company Empresa
     * @return Política de strikes o empty
     */
    Optional<StrikePolicy> findByCompany(Company company);

    /**
     * Encuentra política por ID de empresa.
     */
    Optional<StrikePolicy> findByCompanyId(Long companyId);

    /**
     * Verifica si una empresa tiene política configurada.
     * Útil para validar antes de aplicar strikes.
     */
    boolean existsByCompany(Company company);

    /**
     * Verifica si existe política por ID de empresa.
     */
    boolean existsByCompanyId(Long companyId);

    /**
     * Elimina la política de una empresa.
     * Cascade delete ya maneja esto al eliminar empresa.
     */
    void deleteByCompany(Company company);
}

