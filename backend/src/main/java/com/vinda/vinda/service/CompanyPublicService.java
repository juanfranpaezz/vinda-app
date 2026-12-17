package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.company.CompanyPublicDTO;
import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Servicio para endpoints públicos de empresas.
 * Permite a clientes (no autenticados o autenticados) ver empresas disponibles.
 */
public interface CompanyPublicService {

    /**
     * Obtener todas las empresas activas con sus sucursales y salas (paginado).
     * P-1 SEC: Pagination added to prevent full data dump in a single call.
     *
     * @param search   Término de búsqueda opcional (nombre de empresa)
     * @param location Filtro por ubicación opcional (ciudad, dirección)
     * @param page     Número de página (0-based)
     * @param size     Elementos por página (max 50)
     * @return Página de empresas públicas
     */
    Page<CompanyPublicDTO> getAllPublicCompanies(String search, String location, int page, int size);
    
    /**
     * Obtener información pública de una empresa específica.
     * 
     * @param companyId ID de la empresa
     * @return Información pública de la empresa
     */
    CompanyPublicDTO getPublicCompanyById(Long companyId);
}

