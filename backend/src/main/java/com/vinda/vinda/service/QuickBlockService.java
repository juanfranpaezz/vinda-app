package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.absence.QuickBlockRequestDTO;
import com.vinda.vinda.model.dto.absence.QuickBlockResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.util.List;

public interface QuickBlockService {

    /**
     * Crea un bloqueo rápido de agenda para el profesional.
     * Se aprueba inmediatamente (sin flujo de owner).
     * Valida que no haya turnos CONFIRMED en ese horario.
     */
    QuickBlockResponseDTO createBlock(ProfessionalProfile professional, Company company, QuickBlockRequestDTO dto);

    /**
     * Lista los bloqueos rápidos del profesional en la empresa.
     */
    List<QuickBlockResponseDTO> listBlocks(ProfessionalProfile professional, Company company);

    /**
     * Cancela (elimina) un bloqueo rápido del profesional.
     */
    void cancelBlock(Long blockId, ProfessionalProfile professional, Company company);
}
