package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.company.CompanyFAQDTO;
import com.vinda.vinda.model.dto.company.CompanySocialLinksDTO;
import com.vinda.vinda.model.dto.company.CompanyUpdateResponseDTO;
import com.vinda.vinda.model.dto.company.CreateCompanyUpdateRequestDTO;
import com.vinda.vinda.model.dto.company.UpdateCompanyProfileRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyFAQ;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para el muro público de empresa.
 * Gestiona novedades (CRUD + publicación) y actualización del perfil público.
 */
public interface CompanyWallService {

    /** Crea una novedad en borrador para la empresa del owner. */
    CompanyUpdateResponseDTO createUpdate(Company company, UserAccount owner, CreateCompanyUpdateRequestDTO request);

    /** Edita una novedad existente (solo si es del owner y no está publicada). */
    CompanyUpdateResponseDTO editUpdate(Company company, Long updateId, CreateCompanyUpdateRequestDTO request);

    /**
     * Publica una novedad y notifica a los usuarios que tienen la empresa en favoritos.
     * Si ya estaba publicada, solo actualiza el contenido visible.
     */
    CompanyUpdateResponseDTO publishUpdate(Company company, Long updateId);

    /** Elimina una novedad (borrador o publicada). */
    void deleteUpdate(Company company, Long updateId);

    /** Lista todas las novedades (borradores + publicadas) para el owner. */
    List<CompanyUpdateResponseDTO> listAllUpdatesForOwner(Company company);

    /** Actualiza los campos de perfil público de la empresa. */
    void updateCompanyProfile(Company company, UpdateCompanyProfileRequestDTO request);

    // ── FAQ operations ──────────────────────────────────────────────────────

    /** Returns all FAQs for a company ordered by displayOrder. */
    List<CompanyFAQDTO> listFAQs(Company company);

    /** Creates a new custom FAQ for the company. */
    CompanyFAQDTO createFAQ(Company company, CompanyFAQDTO request);

    /** Updates an existing FAQ. Validates it belongs to the company. */
    CompanyFAQDTO updateFAQ(Company company, Long faqId, CompanyFAQDTO request);

    /** Deletes a FAQ. Validates it belongs to the company. */
    void deleteFAQ(Company company, Long faqId);

    // ── Social links ──────────────────────────────────────────────────────

    /** Updates the social links JSON for the company. */
    void updateSocialLinks(Company company, CompanySocialLinksDTO socialLinks);
}
